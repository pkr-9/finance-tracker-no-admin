"""Emit one atomic, replay-safe load; never connect to or reset a database."""
from decimal import Decimal
from .transform import canonical, mapped


def literal(value):
    if value is None:
        return 'NULL'
    if isinstance(value, bool):
        return 'true' if value else 'false'
    if isinstance(value, int):
        return str(value)
    if '\0' in str(value):
        raise ValueError('NUL cannot appear in SQL values')
    return "'" + str(value).replace("'", "''") + "'"


def insert(table, **values):
    return 'INSERT INTO ' + table + '(' + ','.join(values) + ') VALUES (' + ','.join(literal(v) for v in values.values()) + ');'


def compile_sql(plan, package):
    if not plan['ready']:
        raise ValueError('Resolve every quarantined exception before loading')
    lines = ['BEGIN;', "SET LOCAL standard_conforming_strings=on;", "SET LOCAL lock_timeout='5s';",
             "SET LOCAL statement_timeout='120s';", 'SELECT pg_advisory_xact_lock(20261220);',
             'DO $migration$ BEGIN',
             "IF current_setting('app.legacy_rehearsal',true) IS DISTINCT FROM 'approved-synthetic' THEN RAISE EXCEPTION 'Synthetic migration approval missing'; END IF;",
             "IF current_timestamp<" + literal(plan['cutoverAt']) + "::timestamptz THEN RAISE EXCEPTION 'Cutover instant has not arrived'; END IF;",
             "IF EXISTS(SELECT 1 FROM legacy_migration_runs WHERE package_digest=" + literal(package) + ") THEN RETURN; END IF;",
             "IF EXISTS(SELECT 1 FROM identity_users) OR EXISTS(SELECT 1 FROM workspaces) OR EXISTS(SELECT 1 FROM legacy_migration_runs) THEN RAISE EXCEPTION 'Migration requires an empty target; no merge or reset is supported'; END IF;",
             "IF EXISTS(SELECT 1 FROM users) OR EXISTS(SELECT 1 FROM transactions) OR EXISTS(SELECT 1 FROM budgets) OR EXISTS(SELECT 1 FROM recurring_expenses) THEN RAISE EXCEPTION 'Destination contains legacy data; preserve it as a separate source'; END IF;",
             "IF (SELECT max(version::numeric) FROM flyway_schema_history WHERE success)<>21 THEN RAISE EXCEPTION 'Unexpected target schema'; END IF;",
             insert('legacy_migration_runs', package_digest=package, source_digest=plan['sourceDigest'])]
    users = {u['id']: u for u in plan['users']}
    stamp = plan['cutoverAt']
    def event(user, event_id, kind, amount, effective, title, notes=None, category=None):
        w, a, uid = user['workspace'], user['account'], user['id']
        revision = mapped('revision', event_id)
        lines.append(insert('financial_events', id=event_id, workspace_id=w, kind=kind, creator_user_id=uid,
                            source='MIGRATED', command_id=mapped('command', event_id), operation_group_id=event_id,
                            created_at=stamp, updated_at=stamp))
        lines.append(insert('event_revisions', id=revision, workspace_id=w, event_id=event_id, revision_no=1,
                            effective_date=effective, title=title, notes=notes, amount=amount, kind=kind,
                            reason='Preserved legacy activity; reconstructed account requires statement reconciliation', actor_user_id=uid, recorded_at=stamp))
        lines.append('UPDATE financial_events SET current_revision_id=' + literal(revision) + ' WHERE id=' + literal(event_id) + ';')
        signed = format(-Decimal(amount) if kind == 'EXPENSE' else Decimal(amount), '.2f')
        lines.append(insert('account_postings', id=mapped('posting', event_id), workspace_id=w, account_id=a,
                            event_id=event_id, revision_id=revision, signed_amount=signed, effective_date=effective))
        if category:
            lines.append(insert('report_effects', id=mapped('effect', event_id), workspace_id=w, account_id=a,
                                event_id=event_id, revision_id=revision, category_id=category,
                                effect_type='INCOME' if kind == 'INCOME' else 'CONSUMPTION', signed_amount=amount, effective_date=effective))
    for user in plan['users']:
        uid, w, a = user['id'], user['workspace'], user['account']
        lines.append(insert('identity_users', id=uid, normalized_email=user['email'], normalized_username=user['username'],
                            display_name=user['username'], password_hash=user['password'], email_verified_at=user['verifiedAt'],
                            adult_attested_at=user['adultAt'], status='ACTIVE', created_at=stamp))
        lines.append(insert('policy_acceptances', user_id=uid, terms_version=user['termsVersion'], privacy_version=user['privacyVersion'], accepted_at=user['acceptedAt']))
        lines.append(insert('workspaces', id=w, kind='PERSONAL', owner_user_id=uid, name='Personal legacy history',
                            timezone='Asia/Kolkata', label_actor_id=uid, created_at=stamp, updated_at=stamp, last_member_activity_at=stamp))
        lines.append(insert('memberships', workspace_id=w, user_id=uid, role='OWNER', joined_at=stamp))
        lines.append(insert('participants', id=mapped('participant', uid), workspace_id=w, user_id=uid, kind='ADULT', created_at=stamp, updated_at=stamp))
        lines.append(insert('accounts', id=a, workspace_id=w, name='Unassigned legacy account', normalized_name='unassigned legacy account',
                            type='CASH', opening_date=user['openingDate'], created_by=uid, label_actor_id=uid,
                            legacy_reconstructed=True, created_at=stamp, updated_at=stamp))
        opening = mapped('opening', uid)
        event(user, opening, 'OPENING', '0.00', user['openingDate'], 'Reconstructed legacy activity',
              'Zero reference for imported activity, not a historical bank balance. Reconcile against a statement.')
        lines.append('UPDATE accounts SET opening_event_id=' + literal(opening) + ' WHERE id=' + literal(a) + ';')
    for c in plan['categories']:
        lines.append(insert('categories', id=c['id'], workspace_id=users[c['userId']]['workspace'], name=c['name'],
                            normalized_name=c['normalized'], applicable_type=c['type'], label_actor_id=c['userId'], created_at=stamp, updated_at=stamp))
    for t in plan['transactions']:
        event(users[t['userId']], t['id'], t['type'], t['amount'], t['date'], t['title'], t['notes'], t['category'])
    for b in plan['budgets']:
        spent = sum((Decimal(t['amount']) for t in plan['transactions'] if t['userId'] == b['userId'] and t['type'] == 'EXPENSE'
                     and t['category'] == b['category'] and t['date'][:7] == b['month'][:7]), Decimal(0))
        lines.append(insert('monthly_budgets', id=b['id'], workspace_id=users[b['userId']]['workspace'], category_id=b['category'],
                            month_start=b['month'], limit_amount=b['amount'], last_spent=format(spent, '.2f'), alerts_enabled=False,
                            created_by=b['userId'], created_at=stamp, updated_at=stamp))
    for r in plan['rules']:
        user = users[r['userId']]
        template = {'type': 'EXPENSE', 'accountId': user['account'], 'categoryId': r['category'], 'amount': r['amount'], 'title': r['title'], 'notes': None}
        lines.append(insert('recurring_rules', id=r['id'], workspace_id=user['workspace'], owner_user_id=user['id'], name=r['title'],
                            state='PAUSED', paused_day=r['start'], label_actor_id=user['id'], created_at=stamp, updated_at=stamp))
        lines.append(insert('recurring_revisions', rule_id=r['id'], workspace_id=user['workspace'], rule_version=1, valid_from=r['start'],
                            frequency=r['frequency'], repeat_interval=1, start_date=r['start'], day_of_month=r['day'], timezone='Asia/Kolkata',
                            template_kind='BASIC', template=canonical(template), direction='EXPENSE', expected_amount=r['amount'],
                            account_id=user['account'], category_id=r['category'], title=r['title'], reason='Review preview before resuming migrated plan',
                            actor_user_id=user['id'], created_at=stamp))
    for m in plan['mappings']:
        lines.append(insert('legacy_migration_mappings', package_digest=package, user_id=m['userId'], source_table=m['table'], source_id=m['sourceId'], target_id=m['targetId']))
    for user in plan['users']:
        w, uid = user['workspace'], user['id']
        count = sum(t['userId'] == uid for t in plan['transactions']) + 1
        lines.append('UPDATE usage_counters SET active_event_count=' + str(count) + ',account_count=1 WHERE workspace_id=' + literal(w) + ';')
        for month, control in plan['controls'][uid].items():
            predicate = ' workspace_id=' + literal(w) + " AND to_char(effective_date,'YYYY-MM')=" + literal(month)
            for kind, amount in [('INCOME', control['income']), ('CONSUMPTION', control['expense'])]:
                lines.append('IF (SELECT coalesce(sum(signed_amount),0) FROM report_effects WHERE' + predicate + ' AND effect_type=' + literal(kind) + ')<>' + literal(amount) + '::numeric THEN RAISE EXCEPTION \'Financial control mismatch\'; END IF;')
        lines.append('IF (SELECT count(*) FROM financial_events WHERE workspace_id=' + literal(w) + ')<>' + str(count) + ' THEN RAISE EXCEPTION \'Event count mismatch\'; END IF;')
    lines += ['END $migration$;', 'SET CONSTRAINTS ALL IMMEDIATE;', 'COMMIT;']
    # A source title may contain a dollar-quote delimiter, even inside a SQL
    # literal. Choose a delimiter absent from the entire body, never a fixed one.
    tag = '$migration$'
    body = '\n'.join(lines[6:-3])
    while tag in body:
        tag = tag[:-1] + '_safe$'
    lines[5] = 'DO ' + tag + ' BEGIN'
    lines[-3] = 'END ' + tag + ';'
    return '\n'.join(lines) + '\n'

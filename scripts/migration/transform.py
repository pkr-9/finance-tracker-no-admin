"""Strict original-four-table conversion with deterministic IDs and quarantine."""
import calendar
from collections import Counter, defaultdict
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal
import hashlib
import json
import re
import uuid

TABLES = ('users', 'transactions', 'budgets', 'recurring_expenses')
FIELDS = {'users': {'id', 'username', 'email', 'password'},
          'transactions': {'id', 'user_id', 'title', 'amount', 'type', 'category', 'date', 'notes'},
          'budgets': {'id', 'user_id', 'category', 'limit_amount', 'month'},
          'recurring_expenses': {'id', 'user_id', 'title', 'amount', 'frequency', 'day_of_period', 'category'}}
NAMESPACE = uuid.UUID('dc756e64-f991-4dd4-b8a7-490943227f91')


def canonical(value):
    return json.dumps(value, sort_keys=True, ensure_ascii=True, separators=(',', ':'))


def digest(value):
    return hashlib.sha256(canonical(value).encode()).hexdigest()


def identifier(value):
    if not isinstance(value, str) or str(uuid.UUID(value)) != value:
        raise ValueError('INVALID_UUID')
    return value


def mapped(kind, *parts):
    return str(uuid.uuid5(NAMESPACE, canonical([kind, *parts])))


def text(value, maximum, optional=False, preserve=False):
    if optional and value is None:
        return None
    if not isinstance(value, str) or (not optional and not value.strip()) or len(value.encode('utf-16-le')) // 2 > maximum or any((ord(c) < 32 and not (optional and c in '\r\n\t')) or 127 <= ord(c) < 160 for c in value):
        raise ValueError('INVALID_TEXT')
    return value if preserve else value.strip()


def day(value):
    if not isinstance(value, str) or not re.fullmatch(r'\d{4}-\d{2}-\d{2}', value):
        raise ValueError('INVALID_DATE')
    try:
        return date.fromisoformat(value)
    except ValueError:
        raise ValueError('INVALID_DATE') from None


def instant(value, cutoff):
    try:
        result = datetime.fromisoformat(value.replace('Z', '+00:00'))
        if result.tzinfo is None or result > cutoff:
            raise ValueError()
        return result.isoformat()
    except (ValueError, TypeError, AttributeError):
        raise ValueError('ELIGIBILITY_EVIDENCE_REQUIRED') from None


def money(value, zero=False):
    if not isinstance(value, str) or not re.fullmatch(r'(?:0|[1-9]\d{0,8})(?:\.\d{1,2})?', value):
        raise ValueError('INVALID_MONEY_NO_ROUNDING')
    result = Decimal(value)
    if result < 0 or (not zero and result == 0) or result > Decimal('999999999.99'):
        raise ValueError('INVALID_MONEY_NO_ROUNDING')
    return format(result, '.2f')


def preview(frequency, anchor, month_day, count=6):
    result = []
    current = anchor
    while len(result) < count:
        if frequency == 'MONTHLY':
            due = current.replace(day=min(month_day, calendar.monthrange(current.year, current.month)[1]))
            if due >= anchor:
                result.append(due.isoformat())
            current = (current.replace(day=28) + timedelta(days=4)).replace(day=1)
        else:
            result.append(current.isoformat())
            current += timedelta(days=7)
    return result


def transform(source, decisions):
    if not isinstance(source, dict) or set(source) != {'format', *TABLES} or source['format'] != 1:
        raise ValueError('Unsupported original four-table export')
    if decisions.get('format') != 1:
        raise ValueError('Unsupported decision format')
    cutoff = datetime.fromisoformat(decisions['cutoverAt'].replace('Z', '+00:00'))
    if cutoff.tzinfo is None or cutoff.date().year >= 9998:
        raise ValueError('Explicit cutover timestamp required')
    cutover = cutoff.astimezone(timezone(timedelta(hours=5, minutes=30))).date()
    for table in TABLES:
        if not isinstance(source[table], list) or len(source[table]) > (100 if table == 'users' else 100000):
            raise ValueError('Source exceeds bounded migration limits')
        if any(not isinstance(row, dict) for row in source[table]):
            raise ValueError('Invalid source row')
    normalized_source = {'format': 1, **{t: sorted(source[t], key=lambda r: str(r.get('id'))) for t in TABLES}}
    result = {'format': 1, 'sourceDigest': digest(normalized_source), 'decisionDigest': digest(decisions),
              'cutoverAt': cutoff.isoformat(), 'users': [], 'transactions': [], 'budgets': [], 'rules': [],
              'categories': [], 'exceptions': [], 'mappings': [], 'controls': {}}
    issues = result['exceptions']
    def reject(table, row, code):
        # No names, notes, email addresses, password hashes or raw amounts in exceptions.
        try:
            source_id = identifier(row.get('id'))
        except (ValueError, TypeError, AttributeError):
            source_id = 'invalid-or-missing-id'
        issues.append({'table': table, 'sourceId': source_id, 'code': code})
    duplicates = {t: Counter(str(r.get('id')) for r in source[t]) for t in TABLES}
    users = {}
    emails, names = Counter(), Counter()
    for row in source['users']:
        for field, counts in [('email', emails), ('username', names)]:
            if isinstance(row.get(field), str):
                counts[row[field].strip().lower()] += 1
    for row in normalized_source['users']:
        try:
            if set(row) != FIELDS['users']:
                raise ValueError('UNEXPECTED_SOURCE_FIELDS')
            uid = identifier(row['id'])
            if duplicates['users'][uid] != 1:
                raise ValueError('DUPLICATE_SOURCE_ID')
            email, username = text(row['email'], 254).lower(), text(row['username'], 64).lower()
            if emails[email] > 1 or names[username] > 1:
                raise ValueError('NORMALIZED_IDENTITY_COLLISION')
            if not re.fullmatch(r'[^\s@]+@[^\s@]+\.[^\s@]+', email) or not re.fullmatch(r'[a-z0-9][a-z0-9_.-]{2,63}', username):
                raise ValueError('INVALID_IDENTITY')
            password = row['password']
            if not isinstance(password, str) or not re.fullmatch(r'(?:\{bcrypt})?\$2[aby]\$(?:0[4-9]|1[0-6])\$[./A-Za-z0-9]{53}', password):
                raise ValueError('UNSUPPORTED_PASSWORD_HASH')
            proof = decisions.get('users', {}).get(uid, {})
            user = {'id': uid, 'email': email, 'username': username, 'password': password,
                    'adultAt': instant(proof.get('adultAttestedAt'), cutoff),
                    'verifiedAt': instant(proof.get('emailVerifiedAt'), cutoff),
                    'acceptedAt': instant(proof.get('policyAcceptedAt'), cutoff),
                    'termsVersion': text(proof.get('termsVersion'), 64),
                    'privacyVersion': text(proof.get('privacyVersion'), 64),
                    'workspace': mapped('workspace', uid), 'account': mapped('account', uid)}
            users[uid] = user
            result['users'].append(user)
            result['mappings'].append({'table': 'users', 'sourceId': uid, 'targetId': uid, 'userId': uid})
        except (ValueError, KeyError) as error:
            reject('users', row, str(error).strip("'"))
    categories = {}
    def category(uid, direction, raw):
        original = text(raw, 255)
        key = canonical([uid, direction, original])
        if key not in decisions.get('categories', {}):
            raise ValueError('REVIEWED_CATEGORY_MAPPING_REQUIRED')
        name = text(decisions.get('categories', {}).get(key), 100)
        normalized = name.lower()
        if normalized == 'uncategorized':
            raise ValueError('USE_EXPLICIT_LEGACY_CATEGORY')
        identity = (uid, direction, normalized)
        if identity not in categories:
            categories[identity] = {'id': mapped('category', *identity), 'userId': uid, 'name': name,
                                    'normalized': normalized, 'type': direction}
        cid = categories[identity]['id']
        mapping = {'table': 'categories', 'sourceId': digest([uid, direction, original]), 'targetId': cid, 'userId': uid}
        if mapping not in result['mappings']:
            result['mappings'].append(mapping)
        return cid
    budget_keys = set()
    for table in TABLES[1:]:
        for row in normalized_source[table]:
            try:
                if set(row) != FIELDS[table]:
                    raise ValueError('UNEXPECTED_SOURCE_FIELDS')
                rid, uid = identifier(row['id']), identifier(row['user_id'])
                if duplicates[table][rid] != 1:
                    raise ValueError('DUPLICATE_SOURCE_ID')
                if uid not in users:
                    raise ValueError('OWNER_MISSING_OR_QUARANTINED')
                target = {'id': rid, 'userId': uid}
                if table == 'transactions':
                    direction = row['type']
                    if direction not in ('INCOME', 'EXPENSE'):
                        raise ValueError('UNKNOWN_TRANSACTION_TYPE')
                    date_value = day(row['date'])
                    if date_value > cutover:
                        raise ValueError('FUTURE_ACTUAL_TRANSACTION')
                    target.update(type=direction, date=date_value.isoformat(), amount=money(row['amount']),
                                  title=text(row['title'], 200, preserve=True), notes=text(row.get('notes'), 2000, True, preserve=True),
                                  category=category(uid, direction, row['category']))
                    result['transactions'].append(target)
                elif table == 'budgets':
                    month = day(row['month']).replace(day=1).isoformat()
                    cid = category(uid, 'EXPENSE', row['category'])
                    key = (uid, cid, month)
                    if key in budget_keys:
                        raise ValueError('NORMALIZED_BUDGET_COLLISION')
                    budget_keys.add(key)
                    target.update(month=month, amount=money(row['limit_amount'], True), category=cid)
                    result['budgets'].append(target)
                else:
                    frequency, anchor_day = row['frequency'], row['day_of_period']
                    if type(anchor_day) is not int or frequency not in ('MONTHLY', 'WEEKLY') or not 1 <= anchor_day <= (31 if frequency == 'MONTHLY' else 7):
                        raise ValueError('AMBIGUOUS_RECURRENCE')
                    anchor = cutover if frequency == 'MONTHLY' else cutover + timedelta(days=(anchor_day - cutover.isoweekday()) % 7)
                    target.update(frequency=frequency, start=anchor.isoformat(), day=anchor_day if frequency == 'MONTHLY' else None,
                                  amount=money(row['amount']), title=text(row['title'], 100, preserve=True),
                                  category=category(uid, 'EXPENSE', row['category']), state='PAUSED',
                                  preview=preview(frequency, anchor, anchor_day))
                    result['rules'].append(target)
                result['mappings'].append({'table': table, 'sourceId': rid, 'targetId': rid, 'userId': uid})
            except (ValueError, KeyError) as error:
                reject(table, row, str(error).strip("'"))
    result['categories'] = sorted(categories.values(), key=lambda c: c['id'])
    for uid, user in users.items():
        txs = [t for t in result['transactions'] if t['userId'] == uid]
        cats = [c for c in result['categories'] if c['userId'] == uid]
        rules = [r for r in result['rules'] if r['userId'] == uid]
        if len(txs) + 1 > 10000 or len(cats) + 2 > 200 or len(rules) > 100:
            reject('users', user, 'TARGET_CAPACITY_EXCEEDED')
        user['openingDate'] = min([t['date'] for t in txs], default=cutover.isoformat())
        totals = defaultdict(lambda: {'count': 0, 'income': Decimal('0'), 'expense': Decimal('0')})
        for t in txs:
            total = totals[t['date'][:7]]
            total['count'] += 1
            total['income' if t['type'] == 'INCOME' else 'expense'] += Decimal(t['amount'])
        result['controls'][uid] = {month: {k: format(v, '.2f') if isinstance(v, Decimal) else v for k, v in total.items()} for month, total in sorted(totals.items())}
    result['counts'] = {'source': {t: len(source[t]) for t in TABLES},
                        'accepted': {'users': len(result['users']), 'transactions': len(result['transactions']),
                                     'budgets': len(result['budgets']), 'recurring_expenses': len(result['rules'])}}
    result['ready'] = not issues
    return result

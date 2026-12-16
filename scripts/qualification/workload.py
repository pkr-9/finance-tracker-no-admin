"""Workload phases for isolated synthetic M21 test projects."""
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from decimal import Decimal
import random
import threading
import time
import hashlib
import json
from uuid import UUID, uuid4

from ops.common import atomic_json
from .capacity import maximum_csv, percentiles
from .journeys import exported, summary
from .local import require

PERIOD = '?from=2024-02-01&to=2024-02-29'
PHASES = {'pilot': (3, 45, 2), 'mixed': (20, 1800, 5), 'burst': (20, 60, 1), 'soak': (20, 7200, 7)}


def personal(actor):
    areas = actor.get('/workspaces')['items']
    area = '/workspaces/' + next(w['id'] for w in areas if w['kind'] == 'PERSONAL')
    accounts = actor.get(area + '/accounts')
    bank = next(a['id'] for a in accounts if a['name'] == 'Bank 1')
    expense = {'title': 'Groceries', 'accountId': bank, 'date': '2024-02-10',
               'categoryId': actor.categories(area)['EXPENSE'], 'type': 'EXPENSE', 'amount': '1.00'}
    return area, accounts, expense


def reconcile_limit(actor, outsider):
    area, accounts, expense = personal(actor)
    require(len(accounts) == 20, 'Account cap fixture mismatch')
    denied = actor.post(area + '/accounts', {'type': 'BANK', 'name': 'Bank 21', 'openingBalance': '0.00',
                                             'openingDate': '2024-01-01'}, expected=[409])
    require(denied['code'] == 'ACCOUNT_LIMIT', 'Expected account capacity rejection')
    path = area + '/transactions'
    require(actor.post(path, expense, expected=[409])['code'] == 'EVENT_LIMIT', 'Expected event limit')
    match = actor.get(path + PERIOD + '&q=Review%20entry')['items']
    require(len(match) == 1 and match[0]['amount'] in ('100.00', '120.00'), 'Search mismatch')
    item = path + '/' + match[0]['id']
    outsider.get(item + '/history', expected=[404])
    outsider.request('PATCH', item, {'amount': '250', 'reason': 'Forbidden change'}, etag='"1"', expected=[404])
    patch = {'amount': '120.00', 'reason': 'Correct receipt'}
    if match[0]['amount'] == '100.00':
        summary(actor, area, '0.00', '998000.00')
        detail, headers = actor.request('GET', item)
        updated, _ = actor.request('PATCH', item, patch, etag=headers['ETag'])
        require(updated['version'] == detail['version'] + 1 and updated['amount'] == '120.00',
                'Correction mismatch')
    # PATCH uses optimistic concurrency. An uncertain retry must reread after 412.
    denied, _ = actor.request('PATCH', item, patch, etag='"1"', expected=[412])
    require(denied['code'] == 'STALE_VERSION' and actor.get(item)['amount'] == '120.00',
            'Stale correction retry was not recoverable')
    history = actor.get(item + '/history')['items']
    require([entry['amount'] for entry in history] == ['120.00', '100.00'], 'Revision history mismatch')
    actor.position(area, expense['accountId'], '-49920.00')
    summary(actor, area, '0.00', '998020.00')
    rows = exported(actor, outsider, area, 'TRANSACTIONS', '0.00', '998020.00')
    require(len(rows) == len({r['event_id'] for r in rows}) == 9980, 'Large-area export mismatch')
    return {'events': 10000, 'accounts': 20, 'revisions': len(history), 'consumption': '998020.00',
            'exportRows': len(rows), 'account21': 409, 'event10001': 409, 'staleEdit': 412}


def exercise(run, phase):
    if phase == 'recover':
        return replay_uncertain_split(run)
    if phase == 'limits':
        first, second = [run.identity(f'scale{n}') for n in (8, 9)]
        return {'areas': [reconcile_limit(first, second), reconcile_limit(second, first)]}
    return benchmark(run, phase)


def replay_uncertain_split(run):
    """Resolve one lost response in the initial single-thread-per-user rehearsal.

    Only repeat an already recorded command with an identical digest, on the
    original candidate. The original failing sample is deliberately preserved.
    """
    source = json.loads((run.directory / 'm21-mixed-samples.json').read_text(encoding='utf-8'))
    require(source['candidate'] == run.artifact(), 'Different candidate')
    samples = source['samples']
    errors = [item for item in samples if item[3]]
    require(len(errors) == 1 and errors[0][1] == 'split' and '503 DATABASE_UNAVAILABLE' in errors[0][3],
            'Expected one uncertain split')
    n = errors[0][0]
    require(isinstance(n, int) and 1 <= n <= 7, 'Unexpected actor')
    attempts = [item for item in samples if item[0] == n and item[1] == 'split']
    ordinal = attempts.index(errors[0]) + 1
    actor, _, _, house, shared, _ = prepare(run, n)
    path = house + '/household/expenses'
    digest = hashlib.sha256(('POST\n/api/v1' + path + '\nIf-Match:null\n' + json.dumps(shared)).encode()).hexdigest()
    # Strict UUID conversion before inserting any fixture values into this local query.
    scope = (f"c.actor_user_id='{UUID(actor.user)}' and c.workspace_id='{UUID(house.split('/')[-1])}' "
             "and c.operation='HOUSE_EXPENSE_CREATE'")
    receipts = run.controls(
        'select c.command_id,c.resource_id,c.request_digest from command_receipts c '
        'join financial_events e on e.command_id=c.command_id and e.id=c.resource_id '
        f'where {scope} order by c.completed_at,c.command_id').splitlines()
    require(len(receipts) == len(attempts), 'Cannot match ordered receipts to all actor attempts')
    key, event, recorded = receipts[ordinal - 1].split('|')
    require(recorded == digest, 'Refusing to send mismatched replay')
    def controls():
        return run.controls("select count(*),sum(amount) from event_revisions where title='Family groceries'")
    before = controls()
    count = sum(row[1] == 'split' for row in samples)
    require(before == f'{count}|{count * 10}.00', 'Unexpected expense baseline')
    saved = actor.post(path, shared, key=str(UUID(key)))
    require(saved['id'] == event and controls() == before, 'Replayed command changed the ledger')
    total = actor.get(house + '/reports/summary' + PERIOD)['consumption']['amount']
    require(Decimal(total) == 1200 + 10 * count, 'Unreconciled household report')
    balances = actor.get(house + '/household/balances')['participants']
    require(sum(Decimal(b['amount']) for b in balances) == 0, 'Shared obligations do not reconcile')
    return {'actorNumber': n, 'ordinal': ordinal, 'matchedReceipts': len(receipts), 'expenseCount': count,
            'consumption': total, 'sameResource': True, 'originalErrors': len(errors)}



def action(n, step):
    # Rotate the writers within each group. The two capped areas always read.
    if n <= 7:
        slot = (n + step) % 7
        return ('split', 'receipt', 'save')[slot] if slot < 3 else 'read'
    if n <= 9:
        return 'read'
    slot = (n + step) % 11
    return 'save' if slot < 4 else 'settings' if slot == 4 else 'read'


def prepare(run, n, actor=None):
    actor = actor or run.identity('scale' + str(n))
    actor.interactive = True
    area, accounts, expense = personal(actor)
    bank = next(a for a in accounts if a['id'] == expense['accountId'])
    household = '/workspaces/' + run.data['household']['workspace']
    shared = None
    if n <= 7:
        adults = actor.get(household + '/members')['adults']
        require(len(adults) == 10, 'Expected ten adults')
        payer = next(a['participantId'] for a in adults if a['userId'] == actor.user)
        shared = {'title': 'Family groceries', 'date': '2024-02-14', 'amount': '10.00',
                  'payers': [{'participantId': payer, 'amount': '10.00'}],
                  'categoryId': actor.categories(household)['EXPENSE'],
                  'split': {'method': 'EQUAL', 'shares': [{'participantId': a['participantId']} for a in adults]}}
        actor.post(household + '/household/split-preview', shared)
    return actor, area, expense, household, shared, bank['position']


def freelance_area(actor, n):
    """One invoice per participating freelancer, including earlier phase receipts."""
    areas = actor.get('/workspaces')['items']
    saved = next((a for a in areas if a['kind'] == 'FREELANCE'), None)
    if saved:
        area = '/workspaces/' + saved['id']
        bank = actor.get(area + '/accounts')[0]['id']
        invoice = actor.run.data['scaleInvoices'][str(n)]
    else:
        area = actor.area('FREELANCE')
        bank = actor.account(area, 'Client receipts')
        client = actor.post(area + '/clients', {'name': 'Studio'})['id']
        invoice = actor.post(area + '/invoices', {'clientId': client, 'issuedDate': '2024-02-01',
            'dueDate': '2024-02-29', 'total': '100000', 'reference': 'Sample-01', 'draft': False})['id']
        actor.run.data.setdefault('scaleInvoices', {})[str(n)] = invoice
        actor.run.save()
    before = actor.get(area + '/invoices/' + invoice)['invoice']
    return area, bank, invoice, before


def perform(state, kind, step, key=None, allocation=None):
    actor, area, body, household, shared, _ = state
    if kind == 'read':
        route = ('/accounts', '/reports/summary' + PERIOD, '/transactions' + PERIOD + '&limit=25',
                 '/transactions' + PERIOD + '&q=Groceries&limit=25')[step % 4]
        actor.get(area + route)
    elif kind == 'save':
        result = actor.post(area + '/transactions', body, key=key)
        require(result['amount'] == '1.00', 'Amount mismatch')
    elif kind == 'split':
        result = actor.post(household + '/household/expenses', shared, key=key)
        require(result['amount'] == '10.00', 'Split amount mismatch')
    elif kind == 'receipt':
        business, bank, invoice, _ = allocation
        actor.post(business + '/receipts', {
            'newReceipt': {'accountId': bank, 'title': 'Partial payment', 'date': '2024-02-15', 'cashAmount': '9'},
            'invoiceAllocations': [{'invoiceId': invoice, 'cashAmount': '9', 'withholdingAmount': '1',
                                    'withholdingDate': '2024-02-15'}]}, key=key)
    else:
        actor.get('/notification-preferences')


def alerts(states):
    # Opt in through the public API. The real scheduled job and local SMTP
    # provider perform delivery after the budget thresholds have been crossed.
    from datetime import timedelta
    scheduled = (datetime.now(timezone.utc) + timedelta(minutes=4)).strftime('%H:%M')
    for n in (11, 12, 13):
        actor, area, body, *_ = states[n]
        _, headers = actor.request('GET', '/notification-preferences')
        actor.request('PATCH', '/notification-preferences',
                      {'emailDigest': True, 'timezone': 'UTC', 'digestLocalTime': scheduled},
                      etag=headers['ETag'])
        actor.post(area + '/budgets', {'categoryId': body['categoryId'], 'month': '2024-02', 'limit': '2.00'})


def snapshot(records):
    output = {}
    for kind in ('read', 'save', 'split', 'receipt', 'settings'):
        times = [ms for _, op, ms, _ in records if op == kind]
        if times:
            output[kind] = percentiles(times)
    return {'actions': len(records), 'latencyMs': output, 'errors': sum(bool(e) for _, _, _, e in records)}


def continuous_phase(run, phase):
    """Reuse only a fully measured and reconciled phase from these same images."""
    path = run.directory / f'm21-{phase}.json'
    if not path.exists():
        return False
    report = json.loads(path.read_text(encoding='utf-8'))
    samples = json.loads((run.directory / f'm21-{phase}-samples.json').read_text(encoding='utf-8'))
    users, duration, _ = PHASES[phase]
    result = report['controls']
    require(report['candidate'] == samples['candidate'] == run.artifact()
            and report['phase'] == samples['phase'] == phase
            and result['users'] == users and result['reconciled'] is True
            and result['errors'] == 0 and result.get('continuous') is True
            and result['elapsedSeconds'] >= duration and samples['elapsedSeconds'] >= duration
            and result['actions'] == len(samples['samples'])
            and {row[0] for row in samples['samples']} == set(range(1, users + 1))
            and not any(row[3] for row in samples['samples']),
            'Phase is incomplete or failed. Preserve the evidence and investigate before continuing.')
    return True


def benchmark(run, phase):
    users, duration, think = PHASES[phase]
    partial = run.directory / f'm21-{phase}-samples.json'
    require(not partial.exists(), 'Keep the previous measurements and use a fresh run')
    states = {}
    payments = {}
    sessions = getattr(run, 'active_sessions', {})
    for n in range(1, users + 1):
        states[n] = prepare(run, n, sessions.get(n))
        if n <= 7:
            payments[n] = freelance_area(states[n][0], n)
        if n % 5 == 0:
            print('Prepared', n, 'active sessions', flush=True)
    run.active_sessions = {n: state[0] for n, state in states.items()}
    if phase == 'mixed':
        importers = (run.identity('owner'), run.identity('member'), None)
        alerts(states)
    owner, _, _, house, *_ = states[1]
    def spent():
        return Decimal(owner.get(house + '/reports/summary' + PERIOD)['consumption']['amount'])
    baseline = spent()
    for state in states.values():
        perform(state, 'read', 0)
    run.statuses.clear()
    start = time.monotonic()
    started_at = time.time()
    completed = {n: started_at for n in states}
    longest_gap = {n: 0 for n in states}
    deadline = start + duration
    records = []
    uncertain = []
    stop = threading.Event()
    lock = threading.Lock()

    def worker(n):
        rng = random.Random(n)
        step = 0
        if phase != 'burst':
            stop.wait(rng.random() * think)
        while not stop.is_set() and time.monotonic() < deadline:
            kind = action(n, step)
            begin = time.monotonic()
            error = ''
            key = str(uuid4()) if kind in ('save', 'split', 'receipt') else None
            try:
                perform(states[n], kind, step, key, payments.get(n))
            except Exception as exc:
                error = str(exc)[:160] if isinstance(exc, RuntimeError) else type(exc).__name__
            with lock:
                now = time.time()
                longest_gap[n] = max(longest_gap[n], now - completed[n])
                completed[n] = now
                records.append((n, kind, (time.monotonic() - begin) * 1000, error))
                if error and key:
                    uncertain.append((n, kind, step, key))
            step += 1
            remaining = deadline - time.monotonic()
            if remaining > 0:
                stop.wait(min(remaining, think * rng.uniform(.8, 1.2)))

    def save():
        with lock:
            data = records.copy()
            pending = uncertain.copy()
        atomic_json(partial, {'candidate': run.artifact(), 'phase': phase, 'elapsedSeconds': time.monotonic() - start,
                              'endedAtEpoch': time.time(), 'samples': data, 'uncertainCommands': pending})
        print(phase, int(time.monotonic() - start), 'seconds', snapshot(data), flush=True)

    print('Starting', phase, 'for', duration, 'seconds', flush=True)
    with ThreadPoolExecutor(max_workers=users + 1) as pool:
        futures = [pool.submit(worker, n) for n in states]
        csv_job = pool.submit(maximum_csv, *importers) if phase == 'mixed' else None
        try:
            while time.monotonic() < deadline:
                stop.wait(min(60, max(0, deadline - time.monotonic())))
                save()
                for f in futures + ([csv_job] if csv_job else []):
                    if f.done():
                        f.result()
                if len(records) >= 20 and sum(bool(r[3]) for r in records) > len(records) * .05:
                    raise RuntimeError('More than 5% workload failures. See preserved samples.')
        finally:
            stop.set()
            for f in futures:
                f.result()
            save()
    elapsed = time.monotonic() - start
    end = time.time()
    max_gap = max(max(longest_gap[n], end - completed[n]) for n in states)
    result = snapshot(records)
    result.update(users=users, elapsedSeconds=round(elapsed, 2), statuses=dict(run.statuses),
                  maxActorGapSeconds=round(max_gap, 3),
                  continuous=(elapsed >= duration and abs(end - started_at - elapsed) < 5
                              and max_gap < 60 and all(t > started_at for t in completed.values())),
                  requestsPerSecond=round(sum(run.statuses.values()) / elapsed, 3))
    # Never lose the CSV timings or status counts if later reconciliation fails.
    report = run.directory / f'm21-{phase}-measured.json'
    def measured():
        atomic_json(report, {'candidate': run.artifact(), 'phase': phase, 'controls': result})
    measured()
    if csv_job:
        private, controls = csv_job.result()
        run.data['maximum_csv'] = private
        run.save()
        result['maximumCsv'] = controls
        result['acceptedDigests'] = int(run.controls("select count(*) from notification_digests where state='ACCEPTED'"))
        measured()
        require(result['acceptedDigests'] >= 3 and controls['under60Seconds'], 'Digest or preview gate failed')
    # Recovery is a separate action after the measurement window. Keep the
    # original failed requests, latencies and error count in the verdict.
    for n, kind, step, key in uncertain:
        perform(states[n], kind, step, key, payments.get(n))
    result['replayedCommands'] = len(uncertain)
    measured()
    for n, (actor, area, expense, _, _, opening) in states.items():
        writes = sum(who == n and kind == 'save' for who, kind, _, _ in records)
        actor.position(area, expense['accountId'], format(Decimal(opening) - writes, '.2f'))
        if n in payments:
            business, bank, invoice, before = payments[n]
            after = actor.get(business + '/invoices/' + invoice)['invoice']
            count = sum(who == n and kind == 'receipt' for who, kind, _, _ in records)
            for field, delta in (('cashAllocated', 9), ('withholdingAllocated', 1), ('outstanding', -10)):
                require(Decimal(after[field]) == Decimal(before[field]) + count * delta, 'Payment mismatch ' + field)
            actor.position(business, bank, after['cashAllocated'])
    split_count = sum(kind == 'split' for _, kind, _, _ in records)
    require(spent() == baseline + 10 * split_count, 'Shared consumption mismatch')
    balances = owner.get(house + '/household/balances')['participants']
    require(sum(Decimal(b['amount']) for b in balances) == 0, 'Obligations must sum to zero')
    result['reconciled'] = True
    return result

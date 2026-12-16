"""Cross-check financial effects through the same HTTPS endpoints the app uses."""
import csv
from decimal import Decimal
import io
import uuid

from .local import require

FEBRUARY = {'from': '2024-02-01', 'to': '2024-02-29'}


def summary(actor, area, income, consumption):
    report = actor.get(area + '/reports/summary?from=2024-02-01&to=2024-02-29')
    for measure, amount in [('income', income), ('consumption', consumption)]:
        require(report[measure]['amount'] == amount, 'Report mismatch for ' + measure)


def exported(actor, outsider, area, kind, income, consumption):
    task = actor.post(area + '/exports', {'kind': kind, 'filters': FEBRUARY})
    path = '/exports/' + task['id']
    actor.wait(path, ['READY'])
    outsider.get(path, expected=[404])
    outsider.get(path + '/download', expected=[404])
    body, headers = actor.request('GET', path + '/download')
    require('no-store' in headers['Cache-Control'] and 'attachment' in headers['Content-Disposition'],
            'Export delivery headers missing')
    rows = list(csv.DictReader(io.StringIO(body.decode('utf-8-sig'))))
    require(rows, 'Missing exported transactions')
    for field, expected in [('income', income), ('consumption', consumption)]:
        require(sum(Decimal(r[field]) for r in rows) == Decimal(expected), 'CSV mismatch for ' + field)
    return rows


def personal(owner, member, third):
    area = owner.area('PERSONAL')
    bank = owner.account(area, 'Salary bank', '5000.00')
    cash = owner.account(area, 'Wallet', kind='CASH')
    card = owner.account(area, 'Card', kind='CREDIT_CARD')
    categories = owner.categories(area)
    path = area + '/transactions'
    expense = {'type': 'EXPENSE', 'accountId': bank, 'date': '2024-02-09',
               'categoryId': categories['EXPENSE'], 'title': 'Groceries', 'amount': '750.25'}
    member.get(area + '/accounts', expected=[404])
    member.post(path, expense, expected=[404])
    owner.post(path, {**expense, 'amount': '20000.00', 'type': 'INCOME',
                      'title': 'Salary', 'categoryId': categories['INCOME']})
    key = str(uuid.uuid4())
    entry = owner.post(path, expense, key=key)
    require(owner.post(path, expense, key=key)['id'] == entry['id'], 'Expense replay duplicated')
    owner.position(area, bank, '24249.75')
    summary(owner, area, '20000.00', '750.25')
    budget = owner.post(area + '/budgets', {'month': '2024-02', 'categoryId': categories['EXPENSE'],
                                            'limit': '1750.25'})
    require(budget['spent'] == '750.25', 'Late budget missed an existing expense')
    owner.post(area + '/transfers', {'fromAccountId': bank, 'toAccountId': cash,
                                     'date': '2024-02-11', 'amount': '2000.00'})
    owner.position(area, bank, '22249.75')
    owner.position(area, cash, '2000.00')
    summary(owner, area, '20000.00', '750.25')
    owner.post(path, {**expense, 'title': 'Card purchase', 'accountId': card, 'amount': '1000.00'})
    owner.position(area, card, '-1000.00')
    owner.post(area + '/transfers', {'fromAccountId': bank, 'toAccountId': card,
                                     'date': '2024-02-12', 'amount': '1000.00'})
    for invalid in ['0', '1e3', '1.001', 50]:
        owner.post(path, {**expense, 'amount': invalid}, expected=[400, 422])
    owner.post(path, {**expense, 'currency': 'USD'}, expected=[400, 422])
    owner.position(area, bank, '21249.75')
    owner.position(area, card, '0.00')
    summary(owner, area, '20000.00', '1750.25')
    budget = owner.get(area + '/budgets?month=2024-02')[0]
    require(budget['state'] == 'REACHED' and budget['remaining'] == '0.00', 'Budget mismatch')
    rows = exported(owner, third, area, 'TRANSACTIONS', '20000.00', '1750.25')
    require(len(rows) == 5 and len({r['event_id'] for r in rows}) == 5, 'Unexpected personal export')
    return {'workspace': area.split('/')[-1], 'account': bank}, {
        'bank': '21249.75', 'cash': '2000.00', 'card': '0.00', 'income': '20000.00',
        'consumption': '1750.25', 'budget': 'REACHED', 'exportRows': len(rows)}


def household(owner, member, third):
    area = owner.area('HOUSEHOLD')
    joint = owner.account(area, 'Joint funds', '2000.00')
    for invited in (member, third):
        invited.get(area + '/members', expected=[404])
        owner.post(area + '/invitations', {'email': invited.email})
        token = owner.run.token(invited.email, '/join-household')
        invited.post('/invitations/acceptance', {'token': token, 'acknowledgedSharedVisibility': True})
    adults = member.get(area + '/members')['adults']
    require(len(adults) == 3 and all('email' not in a for a in adults), 'Household roster mismatch')
    people = {a['userId']: a['participantId'] for a in adults}
    a, b, c = (people[actor.user] for actor in (owner, member, third))
    body = {'amount': '1200.00', 'title': 'Shared groceries', 'date': '2024-02-12',
            'categoryId': owner.categories(area)['EXPENSE'],
            'payers': [{'participantId': a, 'amount': '600'}, {'sharedAccountId': joint, 'amount': '600'}],
            'split': {'method': 'EQUAL', 'shares': [{'participantId': p} for p in (a, b, c)]}}
    root = area + '/household'
    member.post(root + '/split-preview', body)
    owner.position(area, joint, '2000.00')
    member.post(root + '/expenses', body)
    owner.position(area, joint, '1400.00')

    def balances(expected):
        actual = {p['participantId']: p['amount'] for p in third.get(root + '/balances')['participants']}
        require(actual == expected and sum(map(Decimal, actual.values())) == 0, 'Obligation mismatch')

    before = {a: '400.00', b: '-200.00', c: '-200.00'}
    balances(before)
    proposal = member.post(root + '/settlements', {'date': '2024-02-14', 'fromParticipantId': b,
                                                    'toParticipantId': a, 'amount': '200.00'})['settlement']
    balances(before)
    confirm = root + '/settlements/' + proposal['id'] + '/confirmation'
    third.post(confirm, etag='"1"', expected=[403])
    member.post(confirm, etag='"1"', expected=[403])
    key = str(uuid.uuid4())
    for _ in range(2):
        owner.post(confirm, etag='"1"', key=key)
    balances({a: '200.00', b: '0.00', c: '-200.00'})
    summary(member, area, '0.00', '1200.00')
    rows = exported(member, third, area, 'HOUSEHOLD', '0.00', '1200.00')
    require(len(rows) == 2 and len({r['event_id'] for r in rows}) == 2, 'Unexpected household export')
    return {'workspace': area.split('/')[-1]}, {'joint': '1400.00', 'consumption': '1200.00',
        'obligations': ['200.00', '0.00', '-200.00'], 'exportRows': len(rows)}


def freelance(owner, member, third):
    area = owner.area('FREELANCE')
    bank = owner.account(area, 'Business bank')
    client = owner.post(area + '/clients', {'name': 'Studio'})['id']
    invoices = area + '/invoices'
    invoice = owner.post(invoices, {'clientId': client, 'issuedDate': '2024-02-01', 'dueDate': '2024-02-29',
                                    'total': '10000', 'reference': 'QA-001', 'draft': False})['id']
    owner.position(area, bank, '0.00')
    member.get(invoices + '/' + invoice, expected=[404])
    payment = {'newReceipt': {'accountId': bank, 'title': 'Client payment', 'date': '2024-02-15',
                              'cashAmount': '9000'},
               'invoiceAllocations': [{'invoiceId': invoice, 'cashAmount': '9000',
                                       'withholdingAmount': '1000', 'withholdingDate': '2024-02-15'}]}
    key = str(uuid.uuid4())
    receipts = [owner.post(area + '/receipts', payment, key=key)['receipt'] for _ in range(2)]
    require(receipts[0]['eventId'] == receipts[1]['eventId'], 'Cash receipt replay duplicated')
    owner.position(area, bank, '9000.00')
    saved = owner.get(invoices + '/' + invoice)['invoice']
    require((saved['cashAllocated'], saved['withholdingAllocated'], saved['outstanding'], saved['status'])
            == ('9000.00', '1000.00', '0.00', 'PAID'), 'Invoice did not reconcile')
    summary(owner, area, '9000.00', '0.00')
    rows = exported(owner, third, area, 'TRANSACTIONS', '9000.00', '0.00')
    return {'workspace': area.split('/')[-1], 'invoice': invoice}, {
        'cash': '9000.00', 'withholding': '1000.00', 'outstanding': '0.00', 'exportRows': len(rows)}

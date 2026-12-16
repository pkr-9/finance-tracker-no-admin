"""Build the M21 review index. A match is never an authorization or test verdict."""
import argparse
import json
from pathlib import Path
import re
from urllib.parse import parse_qsl

ROOT = Path(__file__).resolve().parents[2]
INDEX = ROOT / 'docs/m21-coverage.md'
JAVA = 'finance-tracker-springboot/src/test/java/com/tracker/finance'
E2E = 'finance-tracker-react/e2e'
METHODS = {'get', 'post', 'put', 'patch', 'delete', 'head', 'options', 'trace'}
ADDITIONS = {
    'RECEIPT-LIST': ('M13', '/receipts'),
    'RECEIPT-GET': ('M13', '/receipts/{eventId}'),
    'BUSINESS-GET': ('M14', '/transactions/{id}/business-classification'),
    'BUSINESS-HISTORY': ('M14', '/business-history/{id}'),
}
# Inclusive FR range ends and corresponding integration and browser suites.
SUITES = [
    (3, 'IdentityIT', 'identity'),
    (4, 'WorkspaceIT', 'workspaces'),
    (5, 'IdentityIT WorkspaceIT', 'identity workspaces'),
    (7, 'LedgerIT', 'accounts'),
    (8, 'TransactionsIT', 'transactions'),
    (9, 'LedgerIT', 'accounts'),
    (12, 'TransactionsIT ReportsIT', 'transactions'),
    (17, 'ImportsIT CsvImportTest', 'imports'),
    (18, 'ExportsIT ExportCsvTest', 'exports'),
    (19, 'BudgetsIT', 'budgets'),
    (20, 'BudgetsIT M17IT', 'budgets notifications-support'),
    (21, 'ReportsIT', 'reports'),
    (22, 'ReportsIT RecurringIT', 'reports recurring freelance'),
    (24, 'RecurringIT', 'recurring'),
    (25, 'NotificationPreferencesIT M17IT', 'notifications-support'),
    (26, 'WorkspaceIT HouseholdIT', 'workspaces household'),
    (32, 'HouseholdIT HouseholdMathTest', 'household'),
    (33, 'ReportsIT BusinessMathTest', 'business'),
    (36, 'ReportsIT InvoiceAmountsTest', 'freelance'),
    (39, 'ReportsIT BusinessMathTest', 'business'),
    (40, 'ReportsIT ExportsIT', 'business exports'),
    (42, 'M17IT', 'notifications-support shell'),
    (43, 'M18IT ExportsIT', 'privacy exports'),
    (44, 'PlatformIT', 'shell'),
]
GATES = [
    ('07 08 11 12 13 14 16', 'Finish 28 fixtures across history, exports and concurrent edits'),
    ('04 05 12 16 18', 'Exercise every operation by role, membership state and resource ownership'),
    ('04', 'Verify credential lifecycle, revocation, cookies and limits on approved origins'),
    ('18 19', 'Prove encryption, key recovery, secret and log controls on the intended host'),
    ('03 17', 'Run five unassisted trials across all three segments'),
    ('03 17', 'Complete keyboard, screen reader, mobile and WCAG 2.2 AA review'),
    ('07 08', 'Measure Android p95 load, search and save under the full workload'),
    ('15', 'Repeat maximum preview under full mixed load with memory tracking'),
    ('19', 'Test external probes, alerts and uptime accounting'),
    ('18 19 20', 'Restore off host with independent keys, recent deletions and timed recovery'),
    ('02 15 19', 'Inject failures and reconcile jobs, retry and concurrent writes'),
    ('05 06 15', 'Run 100-user seed, 20 active users, burst, soak and limit checks'),
    ('19', 'Trigger failure alerts and record operator response including billing'),
    ('19 20', 'Rerun candidate regressions, audits and review every blocker'),
    ('19', 'Deploy and roll back each candidate independently with prior clients'),
    ('03 20', 'Measure delivered bytes, web vitals and route timing across core pages'),
    ('18 19', 'Verify retention deadlines and deletion suppression from an old backup'),
    ('19', 'Verify quotes, reserve, taxes, provider quotas and alerts within INR 4,000'),
]
FIXTURES = {
    'MONEY': (6, 'TransactionsIT ReportsIT'), 'SPLIT': (10, 'HouseholdIT HouseholdMathTest'),
    'INVOICE': (5, 'ReportsIT InvoiceAmountsTest'), 'TAX': (2, 'ReportsIT BusinessMathTest'),
    'TIME': (3, 'RecurringIT RecurrenceCalendarTest ReportsIT'), 'BUDGET': (2, 'BudgetsIT'),
}
PILOT = {'MONEY-01', 'MONEY-02', 'MONEY-03', 'MONEY-06', 'SPLIT-03', 'SPLIT-05', 'INVOICE-01'}


def check(ok, detail):
    if not ok:
        raise ValueError(detail)


def read(name):
    return (ROOT / name).read_text(encoding='utf-8')


def rows(document, pattern):
    result = {}
    for line in document.splitlines():
        cells = [cell.strip() for cell in line.split('|')[1:-1]]
        if cells and re.fullmatch(pattern, cells[0]):
            key = cells[0]
            check(key not in result and len(cells) > 1 and cells[1], 'Duplicate or empty row ' + key)
            result[key] = cells[1:]
    return result


def match_operations(planned, paths, api):
    by_id = {}
    seen = set()
    for path, item in paths.items():
        for verb, operation in item.items():
            if verb not in METHODS:
                continue
            key = operation.get('operationId')
            route = (verb, re.sub(r'\{[^/{}]+\}', '{}', path))
            check(key and key not in by_id and route not in seen, f'Duplicate or missing ID or route {verb} {path}')
            seen.add(route)
            parameters = item.get('parameters', []) + operation.get('parameters', [])
            query = {p['name']: p.get('required', False) for p in parameters if p.get('in') == 'query'}
            by_id[key] = (verb.upper(), path, query)
    expected = {entry['id'] for entry in planned}
    check(len(expected) == len(planned) == 144 and not expected.intersection(ADDITIONS), 'Plan inventory drift')
    delta = set(by_id) ^ (expected | ADDITIONS.keys())
    check(not delta, 'Review added or missing operations ' + str(sorted(delta)))
    roles = rows(api, '|'.join(map(re.escape, sorted(expected))))
    result = []
    for entry in planned:
        key, method, route = entry['id'], entry['method'], entry['path']
        design = roles.get(key, [])
        check(len(design) >= 2 and design[0] == f'{method} `{route.removeprefix("/api/v1")}`' and design[1],
              'Design method, path or role missing for ' + key)
        path, _, query = route.partition('?')
        actual_method, actual_path, required = by_id[key]
        check((actual_method, actual_path) == (method, path), 'OpenAPI method or path mismatch for ' + key)
        for parameter, _ in parse_qsl(query, keep_blank_values=True, strict_parsing=True):
            check(required.get(parameter) is True, f'{key} must require query {parameter}')
        result.append((key, entry['owner'], design[1], method, route))
    for key, (owner, suffix) in ADDITIONS.items():
        path = '/api/v1/workspaces/{w}' + suffix
        check(by_id[key][:2] == ('GET', path), 'Review additional read ' + key)
        result.append((key, owner, 'Owner', 'GET', path))
    return result


def tests(java, browser=''):
    links = [(name, f'{JAVA}/{name}.java') for name in java.split()]
    links.extend((name, f'{E2E}/{name}.spec.ts') for name in browser.split())
    for _, path in links:
        check((ROOT / path).is_file(), 'Missing suite ' + path)
    return ', '.join(f'[{name}](../{path})' for name, path in links)


def generate():
    product = rows(read('docs/product-requirements.md'), r'N?FR-\d+')
    chapter = read('docs/08-verification-and-migration.md')
    verification = rows(chapter, r'N?FR-\d+')
    ids = [f'{name}-{i:02}' for name, count in [('FR', 44), ('NFR', 18)] for i in range(1, count + 1)]
    check(set(ids) == set(product) == set(verification), 'Missing or extra functional or non-functional requirement')
    fixtures = rows(chapter, r'(?:MONEY|SPLIT|INVOICE|TAX|TIME|BUDGET)-\d+')
    expected = {f'{group}-{i:02}' for group, (n, _) in FIXTURES.items() for i in range(1, n + 1)}
    check(set(fixtures) == expected and PILOT <= expected, 'Financial case inventory drift')
    operations = match_operations(json.loads(read('contracts/planned-operations.json'))['operations'],
                                  json.loads(read('contracts/openapi.json'))['paths'],
                                  read('docs/03-api-contract.md'))
    lines = [
        '# M21 qualification index', '',
        'Generated with `python scripts/qualification/inventory.py --write`. Review changes before committing.', '',
        'Find the [requirements](product-requirements.md), [acceptance criteria](08-verification-and-migration.md) '
        'and [measured results](m21-verification.md). Links identify relevant suites and prior evidence. '
        'All release decisions remain open until the candidate passes the corresponding criteria.', '',
        '## Functional requirements', '',
        '| ID | Task | Design scope | Suites to inspect |', '| --- | --- | --- | --- |']
    for n, key in enumerate(ids[:44], 1):
        _, java, browser = next(row for row in SUITES if n <= row[0])
        lines.append(f'| {key} | {product[key][0]} | {verification[key][0]} | {tests(java, browser)} |')
    lines.extend(['', '## Non-functional requirements', '',
                  '| ID | Area | Previous evidence | Remaining acceptance work |', '| --- | --- | --- | --- |'])
    for key, (modules, work) in zip(ids[44:], GATES, strict=True):
        links = ', '.join(f'[M{m}](m{m}-verification.md)' for m in modules.split())
        lines.append(f'| {key} | {product[key][0]} | {links} | {work} |')
    lines.extend(['', '## Financial examples', '',
                  'The pilot column identifies selected actions in [the journeys](../scripts/qualification/journeys.py). '
                  'Every case still requires a complete cross-surface review.', '',
                  '| ID | Action | Related suites | Pilot |', '| --- | --- | --- | --- |'])
    for key, (action, *_) in fixtures.items():
        suites = FIXTURES[key.split('-')[0]][1]
        lines.append(f'| {key} | {action} | {tests(suites)} | {"Selected" if key in PILOT else "Pending"} |')
    lines.extend(['', '## Operation review queue', '',
                  'The [design inventory](../contracts/planned-operations.json) and [role rules](03-api-contract.md) '
                  'supply 144 operation IDs and routes matched to [OpenAPI](../contracts/openapi.json). '
                  'Four additional owner reads are listed separately. Each row needs runtime allow and deny evidence. '
                  'Use the owning module for request prerequisites. All routes share the `/api/v1` prefix.', ''])
    for heading, group in [('Planned operations', operations[:144]), ('Additional reads', operations[144:])]:
        lines.extend(['### ' + heading, '', '| ID | Module | Required access | Method and route |', '| --- | --- | --- | --- |'])
        for key, owner, role, method, path in group:
            lines.append(f'| {key} | [{owner}]({owner.lower()}-verification.md) | {role} | `{method} {path[7:]}` |')
        lines.append('')
    return '\n'.join(lines)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    if parser.parse_args().write:
        INDEX.write_text(generate(), encoding='utf-8', newline='\n')
    else:
        check(generate() == INDEX.read_text(encoding='utf-8'), 'M21 coverage index is stale')
    print('M21 index checked: 44 functional, 18 non-functional, 28 financial cases, 144 planned and 4 additional operations.')

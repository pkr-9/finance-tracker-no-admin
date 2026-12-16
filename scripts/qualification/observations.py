"""Summarize only approved operation IDs, caller classes and HTTP statuses."""
import argparse
from collections import defaultdict
import csv
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET

from .inventory import check, match_operations, read

SCOPES = {'OWNER', 'MEMBER', 'ANONYMOUS', 'SIGNED_IN', 'UNVERIFIED', 'FORMER',
          'NONMEMBER', 'INVALID_SCOPE', 'MISSING_USER', 'TEST_PRINCIPAL'}


def outcomes(stream, known):
    grouped = defaultdict(lambda: defaultdict(set))
    for row in csv.reader(stream):
        check(len(row) == 3 and row[0] in known and row[1] in SCOPES
              and re.fullmatch(r'[1-5][0-9]{2}', row[2]), 'Unexpected observation format or unknown operation')
        key, role, raw_status = row
        grouped[key][role].add(int(raw_status))
    return grouped


def review_access(key, expected, by_role):
    for role, codes in by_role.items():
        if not any(200 <= code < 300 for code in codes):
            continue
        check(role not in {'NONMEMBER', 'FORMER', 'INVALID_SCOPE', 'MISSING_USER'},
              f'Review successful {key} call by {role}')
        if role in {'ANONYMOUS', 'UNVERIFIED'}:
            check(expected.startswith('Public'), f'Review successful {key} call by {role}')


def verify_summary(target, count):
    summary = target / 'failsafe-reports/failsafe-summary.xml'
    check(summary.is_file(), 'Missing completed integration summary')
    suite = ET.parse(summary).getroot()
    check(suite.get('timeout') == 'false' and int(suite.findtext('completed')) == count > 0
          and all(suite.findtext(k) == '0' for k in ('errors', 'failures', 'skipped', 'flakes')),
          'Integration summary inconsistent or incomplete')


def render(target):
    counts = {}
    for kind in ('surefire', 'failsafe'):
        reports = list((target / (kind + '-reports')).glob('TEST-*.xml'))
        check(reports, 'Missing test results for ' + kind)
        counts[kind] = 0
        for report in reports:
            suite = ET.parse(report).getroot()
            check(all(int(suite.attrib[metric]) == 0 for metric in ('errors', 'failures', 'skipped')),
                  'Incomplete test suite ' + report.name)
            counts[kind] += int(suite.attrib['tests'])
    verify_summary(target, counts['failsafe'])
    operations = match_operations(json.loads(read('contracts/planned-operations.json'))['operations'],
                                  json.loads(read('contracts/openapi.json'))['paths'],
                                  read('docs/03-api-contract.md'))
    with (target / 'm21-observed.csv').open(encoding='utf-8') as stream:
        observed = outcomes(stream, {row[0] for row in operations})
    check(observed, 'No observed requests')
    successes = denials = 0
    table = []
    for key, module, expected, _, _ in operations:
        by_role = observed.get(key, {})
        review_access(key, expected, by_role)
        codes = {code for values in by_role.values() for code in values}
        successes += any(200 <= code < 300 for code in codes)
        denials += bool(codes & {401, 403, 404})
        labels = [role + ' ' + '/'.join(str(c) for c in sorted(values)) for role, values in sorted(by_role.items())]
        table.append(f'| {key} | {module} | {expected} | {", ".join(labels) or "No MVC sample"} |')
    return '\n'.join([
        '# M21 observed API outcomes', '',
        'Generated from a clean integration run with [the test observer](../finance-tracker-springboot/src/test/java/com/tracker/finance/OperationObserver.java). '
        'See the [qualification index](m21-coverage.md) for routes, role requirements and test references.', '',
        f'The run passed {counts["surefire"]} unit and architecture tests and {counts["failsafe"]} integration tests. '
        f'{len(observed)} of {len(operations)} operation IDs reached a controller. '
        f'{successes} returned at least one 2xx response. {denials} returned at least one 401, 403 or 404.', '',
        'No observed 2xx response was attributed to a former member, a nonmember, an invalid workspace '
        'or a missing user. Observed anonymous and unverified successes had public design access. '
        'See [separate HTTPS checks](m21-scale.md#browser-and-interruption-checks) including deletion preview.', '',
        'Caller classes describe membership immediately before the controller runs. SIGNED_IN identifies an authenticated '
        'caller on a route without a workspace variable. A 404 can also mean an absent resource. '
        'Servlet filter rejections and requests outside MVC are absent. Confirm ownership, recent authentication, '
        'resource state and intended denials in the individual tests before accepting a permission rule.', '',
        '| Operation | Module | Design access | Observed caller and status |', '| --- | --- | --- | --- |',
        *table, ''])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('target', type=Path)
    args = parser.parse_args()
    print(render(args.target), end='')

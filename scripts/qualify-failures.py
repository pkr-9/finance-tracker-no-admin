#!/usr/bin/env python3
"""Interrupt only an isolated M21 synthetic project and reconcile the resulting data."""
import argparse
from datetime import datetime, timezone
from decimal import Decimal
import hashlib
import json
import re
import time
from uuid import UUID, uuid4

from ops.backup import operation_lock
from ops.common import atomic_json, compose, load_context, run
from qualification.local import Rehearsal, Session, require


def check_population(test):
    owner = test.data['people']['owner']['name']
    require(re.fullmatch(r'qa_[0-9a-f]{10}_owner', owner), 'Expected a synthetic owner')
    for name in ('personal', 'household', 'freelance'):
        saved = json.loads((test.directory / f'm21-{name}.json').read_text(encoding='utf-8'))
        require(saved['candidate'] == test.artifact(), 'Complete the three local journeys first')
    prefix = owner.removesuffix('owner')
    count = test.controls(f"""select count(*),count(*) filter (
        where normalized_username ~ '^{prefix}(owner|member|third|scale[0-9]+)$'
        and normalized_email = normalized_username || '@example.invalid') from identity_users""")
    require(count in ('3|3', '100|100'), 'This drill requires an exclusively synthetic database')


def verified_container(test, service):
    require(service in ('mailpit', 's3mock', 'postgres', 'api'), 'Unsupported service')
    container = compose(test.directory, 'ps', '--status', 'running', '-q', service).decode().strip()
    require(re.fullmatch('[0-9a-f]{12,64}', container), 'Expected one running test container')
    labels = json.loads(run(['docker', 'inspect', '--format', '{{json .Config.Labels}}', container]))
    require(labels.get('com.docker.compose.project') == test.info['project']
            and labels.get('com.docker.compose.service') == service, 'Wrong container or project')
    if service == 'api':
        require(container == test.api_id, 'API changed during setup')
    return container


def wait_for(probe, seconds, failure):
    deadline = time.monotonic() + seconds
    while True:
        value = probe()
        if value:
            return value
        require(time.monotonic() < deadline, failure)
        time.sleep(2)


def preview(test):
    require(test.controls('select count(*) from identity_users') == '3', 'Run before scaling')
    path = '/account-deletion-preview'
    Session(test).get(path, expected=[401])
    for label in ('owner', 'member', 'third'):
        result = test.identity(label).get(path, expected=[200])
        expected = ('personal', 'household', 'freelance') if label == 'owner' else ('household',)
        areas = result['areas']
        require(len(areas) == len(expected) and {a['id'] for a in areas} ==
                {test.data[k]['workspace'] for k in expected}, 'Wrong area set in deletion preview')
        for area in areas:
            require(area['ownershipTransferRequired'] == (label == 'owner' and area['kind'] == 'HOUSEHOLD')
                    and not area['soleAdultClosure'], 'Wrong household deletion instructions')
        require([result[k] for k in ('privatePurgeDays', 'backupMaximumDays', 'receiptRetentionDays')]
                == [30, 35, 42], 'Retention terms changed')
    require(test.controls('select count(*) from privacy_deletions') == '0', 'Preview created a deletion')
    return {'anonymous': 401, 'ownerAreas': 3, 'memberAreas': [1, 1], 'deletionRequests': 0}


def storage(test):
    owner, other = test.identity('owner'), test.identity('third')
    area = '/workspaces/' + test.data['personal']['workspace']
    export = owner.post(area + '/exports', {'kind': 'TRANSACTIONS',
                        'filters': {'from': '2024-02-01', 'to': '2024-02-29'}})
    path = '/exports/' + export['id']
    owner.wait(path, ['READY'])
    download = path + '/download'
    original = owner.get(download)
    require(isinstance(original, bytes) and len(original) > 0, 'Missing export')
    container = verified_container(test, 's3mock')
    try:
        run(['docker', 'stop', '--time', '10', container])
        other.get(download, expected=[404])
        denied = owner.get(download, expected=[503])
        require(isinstance(denied, dict) and 'code' in denied, 'Storage failure must not return file data')
    finally:
        run(['docker', 'start', container])
    def recovered():
        data = owner.get(download, expected=[200, 503])
        if isinstance(data, bytes):
            require(hashlib.sha256(data).digest() == hashlib.sha256(original).digest(), 'Export bytes changed')
            return True
    wait_for(recovered, 120, 'Storage failed to recover')
    other.get(download, expected=[404])
    return {'unavailable': 503, 'outsiderDuringAndAfter': 404, 'identicalBytes': len(original)}


def mail(test):
    actor = test.identity('third')
    container = verified_container(test, 'mailpit')
    count = lambda: int(test.controls("select count(*) from jobs where type='IDENTITY_MAIL'"))
    before = count()
    def latest():
        return test.controls("""select j.state,j.attempts,coalesce(j.last_error_code,''),
            m.sent_at is not null,m.envelope is null from jobs j join identity_mail m
            on m.id=j.payload_reference where j.type='IDENTITY_MAIL' order by j.created_at desc limit 1""")
    try:
        run(['docker', 'pause', container])
        actor.post('/auth/password-recovery', {'email': actor.email}, expected=[202])
        require(count() == before + 1, 'Expected a single recovery job')
        wait_for(lambda: latest() == 'READY|1|HANDLER_UNAVAILABLE|f|f', 90,
                 'Expected a retry with a retained, unsent envelope')
    finally:
        run(['docker', 'unpause', container])
    wait_for(lambda: re.fullmatch(r'SUCCEEDED\|[2-9]\|[^|]*\|t\|t', latest()), 360,
             'Mail job did not recover and erase its envelope')
    require(count() == before + 1, 'Recovery duplicated the job')
    return {'accepted': 202, 'jobs': 1, 'attempts': int(latest().split('|')[1]),
            'sent': True, 'envelopeCleared': True}


def restart(test, service):
    owner = test.identity('owner')
    area = '/workspaces/' + test.data['personal']['workspace']
    path = area + '/transactions'
    account = test.data['personal']['account']
    initial = Decimal(owner.get(area + '/accounts/' + account)['position'])
    expense = {'type': 'EXPENSE', 'title': 'Interrupted ' + service, 'accountId': account,
               'categoryId': owner.categories(area)['EXPENSE'], 'date': '2024-03-02', 'amount': '3.21'}
    key = str(uuid4())
    container = verified_container(test, service)
    # The local providers share the API's network namespace. Reattach the
    # existing, verified containers after a process crash recreates it.
    providers = ([verified_container(test, name) for name in ('mailpit', 's3mock')]
                 if service == 'api' else [])
    saved = owner.post(path, expense, key=key, expected=[201])
    start = time.monotonic()
    if service == 'api':
        try:
            run(['docker', 'kill', '--signal', 'KILL', container])
        finally:
            run(['docker', 'start', container])
            run(['docker', 'restart', '--time', '10', *providers])
    else:
        run(['docker', 'restart', '--time', '10', container])
    def ready():
        value = Session(test).get('/service-info', expected=[200, 500, 502, 503, 504])
        return isinstance(value, dict) and value.get('environment') == 'local'
    wait_for(ready, 180, 'API failed to recover')
    elapsed = time.monotonic() - start
    require(owner.get('/profile')['id'] == owner.user, 'Restart did not preserve the original session')
    replay = owner.post(path, expense, key=key)
    require(replay['id'] == saved['id'], 'Command replay changed the event')
    owner.position(area, account, format(initial - Decimal('3.21'), '.2f'))
    event = UUID(saved['id'])
    count = test.controls(f"""select count(*) from command_receipts c join financial_events e
        on e.command_id=c.command_id and e.id=c.resource_id where c.command_id='{key}' and e.id='{event}'""")
    require(count == '1', 'Expected one durable command receipt and event')
    test.identity('member').get(path + '/' + str(event), expected=[404])
    return {'readySeconds': round(elapsed, 2), 'receipts': 1, 'identicalEvent': True,
            'positionDelta': '-3.21', 'outsider': 404, 'sessionPreserved': True}


def main(context, action):
    directory, _ = load_context(context)
    with operation_lock(directory, 'deploy.lock'):
        test = Rehearsal(directory, at_capacity=(directory / 'm21-seed.json').exists())
        check_population(test)
        output = directory / f'm21-failure-{action}.json'
        require(not output.exists(), 'Already measured on this project')
        if action == 'preview':
            result = preview(test)
        elif action == 'storage':
            result = storage(test)
        elif action == 'mail':
            result = mail(test)
        else:
            result = restart(test, action)
        require(test.container('api') == test.api_id, 'API changed during drill')
        atomic_json(output, {'candidate': test.artifact(), 'drill': action, 'controls': result,
                             'finishedAt': datetime.now(timezone.utc).isoformat()})
        print(action, result)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['preview', 'storage', 'mail', 'postgres', 'api'])
    parser.add_argument('--context', required=True)
    args = parser.parse_args()
    main(args.context, args.action)

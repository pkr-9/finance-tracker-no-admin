#!/usr/bin/env python3
"""Seed or exercise the M21 synthetic container workload, with no remote target option."""
import argparse
from datetime import datetime, timezone
import json
import re
import secrets
import subprocess
import sys
import time
from pathlib import Path

from ops.backup import operation_lock, restic
from ops.common import atomic_json, compose, load_context
from qualification.local import Rehearsal, Session, require


def seed(run):
    for name in ('personal', 'household', 'freelance'):
        evidence = json.loads((run.directory / f'm21-{name}.json').read_text(encoding='utf-8'))
        require(evidence['candidate'] == run.artifact() and name in run.data, 'Run all three financial journeys first')
    owner = run.data['people']['owner']
    require(re.fullmatch(r'qa_[0-9a-f]{10}_owner', owner['name']), 'Expected a synthetic owner')
    require(run.controls('select count(*) from identity_users') == '3', 'Unexpected population')
    sql = Path(__file__).with_name('qualification').joinpath('scale.sql').read_bytes()
    try:
        compose(run.directory, 'exec', '-T', '-e', 'PGPASSFILE=/run/secrets/migrator.pgpass',
                'postgres', 'psql', '-Xq', '-v', 'ON_ERROR_STOP=1', '-v', 'owner=' + owner['name'],
                '-U', 'finance_migrator', '-d', 'finance', data=b'SET ROLE finance_owner;\n' + sql)
    except RuntimeError as exc:
        # Diagnostic remains private. Never echo SQL or row values to the console.
        (run.directory / 'm21-seed-error.log').write_bytes(exc.diagnostic)
        raise RuntimeError('Scale seed failed. Inspect the private rehearsal log.') from None
    for i in range(1, 21):
        label = f'scale{i}'
        username = owner['name'].removesuffix('owner') + label
        run.data['people'][label] = {'name': username, 'email': username + '@example.invalid',
                                     'password': owner['password'], 'registered': True, 'verified': True}
    run.save()
    browser = Session(run)
    require(browser.get('/service-info')['registrationOpen'] is False, 'Service failed to close registration')
    denied = browser.post('/auth/register', {'username': 'extra_synthetic', 'displayName': 'Additional adult',
        'email': 'extra_synthetic@example.invalid', 'password': secrets.token_urlsafe(24) + '7!', 'adultAttested': True,
        'acceptedTermsVersion': run.service['termsVersion'], 'acceptedPrivacyVersion': run.service['privacyVersion']},
        expected=[503])
    require(denied.get('code') == 'REGISTRATION_CLOSED', 'Wrong registration rejection')
    require(run.controls('select count(*) from identity_users') == '100', 'Registration exceeded capacity')
    return {'users': 100, 'householdAdults': 10, 'largeAreas': 2, 'accountsPerLargeArea': 20,
            'activeEventsPerLargeArea': 10000, 'registration101': denied['code']}


def deletion_fixture(run):
    """Retire one unused synthetic identity after backup for the restore drill."""
    backup = json.loads((run.directory / 'last-backup.json').read_text(encoding='utf-8'))
    seed_report = json.loads((run.directory / 'm21-seed.json').read_text(encoding='utf-8'))
    require(backup['verified'] and re.fullmatch('[0-9a-f]{64}', backup['snapshotId']), 'Invalid backup')
    manifest = json.loads(restic(run.directory, 'dump', backup['snapshotId'], '/staging/backup.json'))
    require(seed_report['candidate'] == run.artifact() and manifest['controls']['identities'] == 100
            and manifest['apiImage'] == run.info['apiImage'],
            'Verify a scale backup from this candidate first')
    owner = run.data['people']['owner']
    require(re.fullmatch(r'qa_[0-9a-f]{10}_owner', owner['name']), 'Invalid seed identity')
    name = owner['name'].removesuffix('owner') + 'scale21'
    email = name + '@example.invalid'
    actor = Session(run)
    actor.post('/auth/login', {'identifier': email, 'password': owner['password']})
    require(actor.get('/profile')['email'] == email and actor.get('/workspaces')['items'] == [],
            'Only the unused synthetic adult may be retired')
    actor.post('/auth/reauthentication', {'password': owner['password']})
    token = secrets.token_urlsafe(32)
    actor.post('/account-deletion-requests', {'receiptToken': token, 'acknowledgedSharedRetention': True,
               'acknowledgedBackupRetention': True, 'acknowledgedSoleOwnerClosure': True}, expected=[202])
    actor.get('/profile', expected=[401])
    deadline = time.monotonic() + 480
    while time.monotonic() < deadline:
        status = actor.post('/account-deletion-status', {'receiptToken': token})
        if status['state'] == 'COMPLETED':
            require(run.controls('select count(*) from identity_users') == '99', 'Incorrect user count')
            return {'snapshotId': backup['snapshotId'], 'identitiesBefore': 100, 'identitiesAfter': 99,
                    'sessionRevoked': True, 'deletionCompleted': True}
        time.sleep(10)
    raise RuntimeError('Deletion did not finish within the local drill window')


def record(run, action):
    output = run.directory / ('m21-' + action + '.json')
    require(not output.exists(), 'Evidence already recorded for this phase')
    if action == 'seed':
        result = seed(run)
    elif action == 'deletion':
        result = deletion_fixture(run)
    else:
        from qualification.workload import exercise
        result = exercise(run, action)
    require(run.artifact() == run.data['candidate'], 'Candidate changed during measurement')
    atomic_json(output, {'candidate': run.artifact(), 'phase': action, 'controls': result,
                         'finishedAt': datetime.now(timezone.utc).isoformat()})
    print(action, result, flush=True)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['seed', 'limits', 'pilot', 'mixed', 'recover', 'burst', 'soak',
                                           'sustained', 'deletion'])
    parser.add_argument('--context', required=True)
    parser.add_argument('--through', choices=['mixed', 'burst', 'soak'],
                        help='Stop after this complete phase of the sustained workload')
    parser.add_argument('--collect-metrics', action='store_true',
                        help='Collect private monitoring reports after the timed phases finish')
    args = parser.parse_args()
    if (args.through or args.collect_metrics) and args.action != 'sustained':
        parser.error('--through and --collect-metrics require sustained')
    directory, _ = load_context(args.context)
    with operation_lock(directory, 'deploy.lock'):
        run = Rehearsal(directory, at_capacity=args.action != 'seed')
        phases = ('mixed', 'burst', 'soak') if args.action == 'sustained' else (args.action,)
        completed = []
        failure = None
        for phase in phases:
            from qualification.workload import continuous_phase
            if args.action == 'sustained' and continuous_phase(run, phase):
                print('Reusing verified phase', phase, flush=True)
            else:
                result = record(run, phase)
                completed.append(phase)
                if result.get('errors'):
                    failure = 'Workload errors recorded. Review private evidence.'
                elif not result.get('continuous', True):
                    failure = 'Interrupted workload. Preserve this attempt and repeat the phase.'
            if failure or phase == args.through:
                break
        # Preserve telemetry from a failed measurement without starting another phase.
        if args.collect_metrics:
            for phase in completed:
                subprocess.run([sys.executable, str(Path(__file__).with_name('qualify-metrics.py')),
                                phase, '--context', str(directory)], check=True)
            print('Monitoring reports collected.', flush=True)
        if failure:
            raise RuntimeError(failure)


if __name__ == '__main__':
    main()

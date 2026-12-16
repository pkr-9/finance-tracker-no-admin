#!/usr/bin/env python3
"""Check independent rollback and reactivation on a completed synthetic workload."""
import argparse
import http.client
import json
import socket
import sys
import time

from ops.backup import operation_lock
from ops.common import ROOT, atomic_json, compose, load_context, run
from qualification.local import API, Rehearsal, Session, require
from qualification.workload import continuous_phase
from rehearsal import paired_release


def preconditions(current, previous):
    require(current['id'] != previous['id'], 'Need a different earlier release')
    require(current['schemaFiles'] and previous['schemaFiles'] == current['schemaFiles'],
            'Only identical migration inventories are eligible')
    for key in ('apiImage', 'frontendImage'):
        require(current[key] != previous[key], 'Need two distinguishable images per component')


def controls(directory):
    return json.loads(compose(directory, 'exec', '-T', '-e', 'PGPASSFILE=/run/secrets/backup.pgpass',
        'postgres', 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1', '-U', 'finance_backup', '-d', 'finance',
        data=(ROOT / 'infra/database/control-totals.sql').read_bytes()))


def public_health(test):
    # Keep the local certificate and hostname checks in force for both origins.
    connection = http.client.HTTPSConnection('app.finance.test', 8443, context=test.ca, timeout=15)
    connection._create_connection = lambda *a, **kw: socket.create_connection(('127.0.0.1', 8443), 15)
    try:
        connection.request('GET', '/runtime-config.json')
        response = connection.getresponse()
        require(response.status == 200 and json.loads(response.read())['apiBaseUrl'] == API,
                'Incorrect frontend API origin')
    finally:
        connection.close()
    status = Session(test).get('/service-info')
    require(status['environment'] == 'local' and status['registrationOpen'] is False, 'Registration changed')


def switch(directory, component, release):
    raw = run([sys.executable, ROOT / 'scripts/activate-local.py', '--context', directory,
               '--component', component, '--release', release['id']])
    result = json.loads(raw)
    require(result['active'] == release[component + 'Image'] and not result['rolledBack'],
            'Requested image did not become active')
    return result


def main(context, earlier):
    directory, _ = load_context(context)
    current, previous = paired_release(directory), paired_release(earlier)
    preconditions(current, previous)
    report = directory / 'm21-rollout.json'
    with operation_lock(directory, 'deploy.lock'):
        test = Rehearsal(directory, at_capacity=True)
        require(not report.exists() and test.info['activeRelease']['api'] == current['id'],
                'Rollout already attempted or release changed')
        require(all(continuous_phase(test, p) for p in ('mixed', 'burst', 'soak')),
                'Complete all workload phases before switching images')
        require(test.controls("select count(*) from identity_users where normalized_username "
                              "~ '^qa_[0-9a-f]{10}_(owner|member|third|scale[0-9]+)$' "
                              "and normalized_email=normalized_username||'@example.invalid'") == '100',
                'Only synthetic identities are eligible')
        baseline = controls(directory)
        require(baseline['identities'] == 100 and baseline['unbalancedHouseholds'] == 0,
                'Unexpected data or unbalanced obligations')
        public_health(test)
        releases = test.info['releases']
        existing = next((r for r in releases if r['id'] == previous['id']), None)
        require(existing is None or previous == existing, 'Conflicting prior release')
        if not existing:
            # Register a rollback target without changing the active build or
            # overwriting any environment file, credential or financial data.
            releases.insert(0, previous)
            atomic_json(directory / 'context.json', test.info)
        evidence = {'candidate': test.artifact(), 'previous': previous['id'], 'controls': baseline,
                    'steps': [], 'completed': False}
        atomic_json(report, evidence)
    try:
        for component, release in [('frontend', previous), ('api', previous),
                                   ('api', current), ('frontend', current)]:
            untouched = 'frontend' if component == 'api' else 'api'
            before = test.container(untouched)
            started = time.monotonic()
            result = switch(directory, component, release)
            _, test.info = load_context(directory)
            test.container(component)
            require(test.container(untouched) == before, 'Unrelated component was replaced')
            public_health(test)
            require(controls(directory) == baseline, 'Database controls changed during release switch')
            step = {'component': component, 'release': result['release'],
                    'elapsedSeconds': round(time.monotonic() - started, 2),
                    'otherContainerUnchanged': True, 'controlsMatch': True, 'httpsReady': True}
            evidence['steps'].append(step)
            atomic_json(report, evidence)
            print(step, flush=True)
    finally:
        for component in ('api', 'frontend'):
            _, active = load_context(directory)
            if active['activeRelease'][component] != current['id']:
                switch(directory, component, current)
    verified = Rehearsal(directory, at_capacity=True)
    require(verified.artifact() == evidence['candidate'], 'Did not return to the tested release')
    area = '/workspaces/' + verified.data['maximum_csv']['workspace']
    bank = verified.data['maximum_csv']['account']
    verified.identity('member').position(area, bank, '-21990.00')
    verified.identity('owner').get(area + '/accounts/' + bank, expected=[404])
    evidence.update(completed=True, importPosition='-21990.00', outsiderStatus=404)
    atomic_json(report, evidence)
    print('Verified both image switches, matching financial controls and private account access.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--context', required=True)
    parser.add_argument('--earlier', required=True)
    args = parser.parse_args()
    main(args.context, args.earlier)

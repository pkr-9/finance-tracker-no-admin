#!/usr/bin/env python3
"""Exercise local pressure and recovery alerts without touching a real data volume."""
import argparse
from contextlib import ExitStack
import json
import re
import time

from ops.common import ROOT, IMAGES, atomic_json, load_context, run
from qualification.local import require

EXPECTED = {'DataDiskWarning', 'DataDiskCritical', 'BudgetOrQuotaWarning', 'BudgetOrQuotaCritical',
            'BackupStale', 'BackupRpoExceeded', 'BackupRetentionUnverified'}
MONITOR = ROOT / 'infra/monitoring'

# Only the isolated collector sees these fixtures. No real costs or backup state
# are read, and the pressure file lives on a 4 MiB, memory-backed filesystem.
SETUP = """
from pathlib import Path
import json, os, shutil, time
logs = Path('/logs')
assert shutil.disk_usage(logs).total == 4 * 1024 * 1024
pressure = logs / 'pressure.bin'
old = logs / 'application-archive.log'
recent = logs / 'caddy-recent.log'
now = time.time()
if pressure.exists():
    assert not old.exists() and recent.read_bytes() == b'recent'
    pressure.unlink()
    for key in ['backup','retention']:
        Path('/input/last-'+key+'.json').write_text(json.dumps({'completedAt':now}))
    amount = 1000
else:
    old.write_bytes(b'expired')
    os.utime(old, (now-31*86400, now-31*86400))
    recent.write_bytes(b'recent')
    pressure.write_bytes(b'x' * (3690 * 1024))
    amount = 3700
costs = dict.fromkeys(['server','storage','domain','email','monitoring','ci','contingency'], 0)
costs['server'] = amount
Path('/input/costs.json').write_text(json.dumps({'monthlyInr':costs}))
print(round(1 - shutil.disk_usage(logs).free/shutil.disk_usage(logs).total, 4))
"""
RECEIPTS = """
import urllib.request
print(urllib.request.urlopen('http://127.0.0.1:9094/receipts',timeout=5).read().decode())
"""


def mounts(source, destination):
    return ['--mount', f'type=bind,src={source.resolve(strict=True)},dst={destination},readonly']


def memory(path, size):
    return ['--tmpfs', f'{path}:rw,nodev,nosuid,noexec,size={size}m,uid=10001,gid=10001,mode=0700']


def launch(stack, network, image, options, args):
    require(re.fullmatch('sha256:[0-9a-f]{64}', image) or image in
            (IMAGES['prometheus'], IMAGES['alertmanager']), 'Unexpected image')
    command = ['docker', 'run', '--rm', '--pull=never', '--detach', '--network', network,
               '--user', '10001:10001', '--cap-drop', 'ALL', '--read-only', '--security-opt',
               'no-new-privileges:true', '--log-driver', 'none', *options, image, *args]
    container = run(command).decode().strip()
    require(re.fullmatch('[0-9a-f]{64}', container), 'Expected a new disposable container')
    stack.callback(run, ['docker', 'stop', '--time', '5', container])
    return container


def await_delivery(collector, status, maximum):
    deadline = time.monotonic() + maximum
    observed = set()
    while time.monotonic() < deadline:
        raw = run(['docker', 'exec', collector, 'python3', '-c', RECEIPTS])
        items = json.loads(raw).get('receipts', [])
        observed = {r['name'] for r in items if r['status'] == status}
        if EXPECTED <= observed:
            return sorted(observed)
        time.sleep(12)
    raise RuntimeError('Missing ' + status + ' receipts for ' + ', '.join(sorted(EXPECTED - observed)))


def main(context):
    directory, info = load_context(context)
    output = directory / 'm21-alerts.json'
    require(not output.exists(), 'Alert evidence already exists')
    start = time.monotonic()
    with ExitStack() as stack:
        collector = launch(stack, 'none', info['toolsImage'], [
            '--memory=64m', '--entrypoint', 'python3', *memory('/state', 1), *memory('/input', 1),
            *memory('/logs', 4), *mounts(MONITOR / 'agent.py', '/app/agent.py')], ['/app/agent.py'])
        local = 'container:' + collector
        def fixture():
            return float(run(['docker', 'exec', collector, 'python3', '-c', SETUP]))
        peak = fixture()
        require(.85 < peak < .95, 'Pressure fixture is outside the expected range')
        launch(stack, local, IMAGES['alertmanager'], [
            '--memory=96m', *memory('/alertmanager', 8),
            *mounts(MONITOR / 'alertmanager.yml', '/etc/alertmanager/alertmanager.yml')],
            ['--config.file=/etc/alertmanager/alertmanager.yml', '--storage.path=/alertmanager',
             '--web.listen-address=127.0.0.1:9093', '--cluster.listen-address='])
        launch(stack, local, IMAGES['prometheus'], [
            '--memory=256m', *memory('/prometheus', 64),
            *mounts(MONITOR / 'prometheus.yml', '/etc/prometheus/prometheus.yml'),
            *mounts(MONITOR / 'operations.yml', '/etc/prometheus/operations.yml'),
            *mounts(ROOT / 'infra/privacy-alerts.yml', '/etc/prometheus/privacy.yml')],
            ['--config.file=/etc/prometheus/prometheus.yml', '--storage.tsdb.path=/prometheus',
             '--web.listen-address=127.0.0.1:9091'])
        print('Isolated pressure active. Waiting for the five-minute warning.', flush=True)
        fired = await_delivery(collector, 'firing', 480)
        low = fixture()
        require(low < .1, 'Pressure was not released')
        print('Pressure cleared. Confirming alert resolution.', flush=True)
        resolved = await_delivery(collector, 'resolved', 180)
    result = {'project': info['project'], 'peakRatio': peak, 'recoveredRatio': low, 'tmpfsMiB': 4,
              'oldLogExpired': True, 'recentLogKept': True, 'firing': fired, 'resolved': resolved,
              'elapsedSeconds': round(time.monotonic() - start, 2)}
    atomic_json(output, result)
    print(result)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--context', required=True)
    main(parser.parse_args().context)

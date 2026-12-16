"""Private health checks. Invoke directly on a separate Linux host for HTTPS probing."""
import json
import os
import shutil
import ssl
import socket
import time
import urllib.request
import urllib.parse
from pathlib import Path

ETC = Path('/etc/finance')


class RejectRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def https(url, payload=None):
    parsed = urllib.parse.urlsplit(url)
    if parsed.scheme != 'https' or not parsed.hostname or parsed.username or parsed.password:
        raise ValueError('Expected HTTPS endpoint')
    opener = urllib.request.build_opener(RejectRedirects(), urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    request = urllib.request.Request(url, data=payload, headers={'Content-Type': 'application/json'})
    with opener.open(request, timeout=10) as response:
        return response.read(65536)


def notify(issues, label='vps'):
    url = (ETC / 'webhook.url').read_text().strip()
    body = {'service': 'finance', 'source': label, 'state': 'firing' if issues else 'resolved', 'checks': issues}
    https(url, json.dumps(body).encode())


def report(issues, label):
    state = ETC / ('.alerts-' + label)
    previous = state.read_text() if state.exists() else '[]'
    values = json.dumps(sorted(issues))
    if values != previous or (issues and time.time() - state.stat().st_mtime >= 14400):
        notify(issues, label)
        state.write_text(values)
    if issues:
        print('Check failed:', ', '.join(issues))
        raise SystemExit(1)


def probe():
    hosts = json.loads((ETC / 'probe.json').read_text())
    issues = []
    for name, path in [('app', '/runtime-config.json'), ('api', '/api/v1/service-info')]:
        try:
            host = hosts[name]
            with ssl.create_default_context().wrap_socket(
                    socket.create_connection((host, 443), timeout=8), server_hostname=host) as sock:
                if ssl.cert_time_to_seconds(sock.getpeercert()['notAfter']) < time.time() + 14 * 86400:
                    issues.append(name + '-certificate')
            obj = json.loads(https('https://' + host + path))
            if name == 'api':
                valid = obj.get('environment') == 'prod'
            else:
                valid = obj.get('apiBaseUrl') == 'https://' + hosts['api'] + '/api/v1' and obj.get('environmentLabel') == 'production'
            if not valid:
                issues.append(name + '-configuration')
        except Exception:
            issues.append(name + '-https')
    report(issues, 'external')


def watch():
    from vps import DATA, KEYS, CURRENT, dc, query, run
    issues = []
    for name, root in [('data', DATA.parent), ('manifest', CURRENT.parent), ('root', Path('/'))]:
        if not root.is_mount():
            issues.append(name + '-mount')
        else:
            space = shutil.disk_usage(root)
            if space.free < 0.15 * space.total:
                issues.append(name + '-space')
    for name, hours in [('manifest', .5), ('database', 14), ('prune-database', 30), ('prune-manifest', 30)]:
        p = DATA / ('.success-' + name)
        if not p.exists() or not 0 <= time.time() - p.stat().st_mtime < hours * 3600:
            issues.append(name + '-stale')
    if DATA.parent.is_mount():
        try:
            from importlib.util import module_from_spec, spec_from_file_location
            spec = spec_from_file_location('logs', Path(__file__).resolve().parents[1] / 'infra/monitoring/agent.py')
            logs = module_from_spec(spec)
            spec.loader.exec_module(logs)
            logs.expire_logs(DATA / 'logs', time.time())
        except Exception:
            issues.append('log-retention')
    try:
        run(['openssl', 'x509', '-checkend', '2592000', '-noout', '-in', KEYS / 'db-certificates/server.crt'])
    except Exception:
        issues.append('database-certificate')
    try:
        statuses = dc('ps', '--format', 'json', timeout=30).decode().strip()
        rows = json.loads(statuses) if statuses.startswith('[') else [json.loads(r) for r in statuses.splitlines()]
        for name in ('api', 'frontend', 'proxy', 'postgres'):
            if not any(r['Service'] == name and r['State'] == 'running' and
                       (name == 'proxy' or r.get('Health') == 'healthy') for r in rows):
                issues.append(name + '-health')
        env = json.loads(dc('config', '--format', 'json'))['services']['api']['environment']
        cap = int(env['APP_MAIL_DAILY_CAP'])
        jobs, attempts = map(int, query("""
        SELECT (SELECT count(*) FROM jobs WHERE state='FAILED'
            OR (state='READY' AND available_at < now()-interval '15 minutes')
            OR (state='RUNNING' AND lease_expires_at < now()-interval '5 minutes')),
            (SELECT coalesce(sum(count),0) FROM rate_limit_windows
             WHERE action='ALL_MAIL' AND expires_at>now());""").split(b'|'))
        if jobs:
            issues.append('jobs')
        if attempts * 5 >= cap * 4:
            issues.append('mail-capacity')
    except Exception:
        issues.append('database-or-compose')
    report(issues, 'host')


if __name__ == '__main__':
    os.umask(0o077)
    try:
        probe()
    except Exception:
        raise SystemExit('External probe or delivery failed')

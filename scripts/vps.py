#!/usr/bin/env python3
"""Ubuntu VPS operator entry point. Fixed release files, never a rehearsal context."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import time
from contextlib import contextmanager

ROOT = Path(__file__).resolve().parents[1]
DATA = Path('/srv/finance/data')
KEYS = DATA.parent / 'secrets'
CURRENT = Path('/srv/finance-manifest/current')
ETC = Path('/etc/finance')
DC = ['docker', 'compose', '--env-file', ETC / 'production.env',
      '-f', ROOT / 'infra/compose.prod.yml', '-f', ROOT / 'infra/compose.vps.yml',
      '-f', ROOT / 'infra/compose.ops.yml', '--profile', 'tools']
SQL = ROOT / 'finance-tracker-springboot/src/main/resources/db/operations'
DB = ['exec', '-T', '-e', 'PGPASSFILE=/run/secrets/migrator.pgpass', 'postgres']
CLIENT = ['run', '--rm', '-T', '--no-deps', 'backup-client']
PSQL = ['psql', '-XqAt', '-v', 'ON_ERROR_STOP=1']
CHECK = """SELECT (SELECT count(*) FROM public.access_epoch),
(SELECT count(*) FROM public.spring_session), (SELECT count(*) FROM public.session_metadata),
(SELECT count(*) FROM public.identity_tokens WHERE consumed_at IS NULL),
(SELECT count(*) FROM public.invitations WHERE state='PENDING');"""


def require(condition, reason):
    if not condition:
        raise RuntimeError(reason)


def run(args, data=None, stdin=None, stdout=None, env=None, timeout=3600):
    result = subprocess.run(args, input=data, stdin=stdin, stdout=stdout or subprocess.PIPE,
                            stderr=subprocess.PIPE, env=env, timeout=timeout)
    require(result.returncode == 0, f'{Path(args[0]).name} failed (exit {result.returncode})')
    return result.stdout


def dc(*args, **kw):
    return run([*DC, *args], **kw)


def query(sql):
    return dc(*DB, *PSQL, '-U', 'finance_migrator', '-d', 'finance',
              data=b'SET ROLE finance_owner;\n' + sql.encode()).strip()


def admin(sql):
    # Password and role creation input travel over stdin, never in Docker argv.
    pw = (KEYS / 'admin/admin.password').read_bytes().strip()
    require(re.fullmatch(rb'[a-zA-Z0-9_-]{40,}', pw), 'Check administrator password file')
    return dc('exec', '-T', 'postgres', 'sh', '-ec',
              'IFS= read -r PGPASSWORD; export PGPASSWORD; exec psql -XqAt -v ON_ERROR_STOP=1 -U postgres -d finance',
              data=pw + b'\n' + sql.encode())


def support_user():
    return json.loads(dc('config', '--format', 'json'))['services']['support']['environment']['SUPPORT_DB_USER']


def provision():
    user = support_user()
    require(re.fullmatch('finance_support_[a-z][a-z0-9_]{1,40}', user)
            and user != 'finance_support_operator', 'Set a named SUPPORT_DB_USER')
    folder = KEYS / 'support'
    folder.mkdir(mode=0o700, exist_ok=True)
    password = folder / 'password'
    token = secrets.token_urlsafe(32)
    with password.open('x') as f:
        f.write(token)
    password.chmod(0o600)
    os.chown(password, 10001, 10001)
    sql = (ROOT / 'infra/support-operator-role.sql').read_text()
    admin("BEGIN;\n" + sql + f"""
CREATE ROLE {user} LOGIN PASSWORD '{token}';
GRANT CONNECT ON DATABASE finance TO {user};
GRANT finance_support_operator TO {user};
COMMIT;
SELECT pg_reload_conf();
""")


def controls(snapshot=None):
    sql = (ROOT / 'infra/database/control-totals.sql').read_text()
    if snapshot:
        sql = f"BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY; SET TRANSACTION SNAPSHOT '{snapshot}';\n{sql}\nROLLBACK;"
    return json.loads(dc(*CLIENT, *PSQL, data=sql.encode()))


@contextmanager
def consistent():
    import queue
    import threading
    with subprocess.Popen([*DC, *CLIENT, *PSQL], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL) as proc:
        try:
            proc.stdin.write(b'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;\nSELECT pg_export_snapshot();\n')
            proc.stdin.flush()
            replies = queue.Queue()
            threading.Thread(target=lambda: replies.put(proc.stdout.readline()), daemon=True).start()
            token = replies.get(timeout=60).strip().decode()
            require(re.fullmatch('[0-9A-Fa-f]+-[0-9A-Fa-f]+-[0-9]+', token), 'No database snapshot')
            yield token
            proc.stdin.write(b'ROLLBACK;\n\\q\n')
            proc.stdin.flush()
            require(proc.wait(timeout=60) == 0, 'Snapshot transaction failed')
        finally:
            if proc.poll() is None:
                proc.kill()


def digest(file):
    with file.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def export_database(stage):
    dump = stage / 'database.dump'
    with consistent() as snapshot:
        before = controls(snapshot)
        require(before['unbalancedHouseholds'] == 0, 'Unbalanced control totals')
        with dump.open('xb') as out:
            dc(*CLIENT, 'pg_dump', '--format=custom', '--no-owner', '--no-acl',
               '--exclude-table-data=public.access_epoch', '--snapshot', snapshot, stdout=out)
        with dump.open('rb') as source:
            toc = dc(*CLIENT, 'pg_restore', '--list', stdin=source)
        require(b' TABLE public access_epoch ' in toc and b' TABLE DATA public access_epoch ' not in toc,
                'Unexpected access marker inventory')
    (stage / 'controls.json').write_text(json.dumps({'controls': before, 'sha256': digest(dump)}))


def closed():
    running = dc('ps', '--status', 'running', '--services').decode().split()
    require('postgres' in running and not {'api', 'proxy', 'migrate'}.intersection(running),
            'Keep only the destination database and optional static site running')


def reset_restored_access():
    closed()
    dc('run', '--rm', '--no-deps', '-T', 'migrate')
    dc(*DB, *PSQL, '-U', 'finance_migrator', '-d', 'finance', data=(SQL / 'runtime-grants.sql').read_bytes())
    require(query('DELETE FROM public.access_epoch; SELECT count(*) FROM public.access_epoch;') == b'0',
            'Restored marker was not cleared')


def import_database(stage):
    closed()
    require(query("SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace;") == b'0',
            'Logical recovery requires a new empty destination')
    dump = stage / 'database.dump'
    meta = json.loads((stage / 'controls.json').read_text())
    require(digest(dump) == meta['sha256'], 'Dump checksum mismatch')
    with dump.open('rb') as source:
        dc(*DB, 'pg_restore', '-U', 'finance_migrator', '-d', 'finance', '--role=finance_owner',
           '--single-transaction', '--no-owner', '--no-acl', '--exit-on-error', stdin=source)
    require(json.loads(query((ROOT / 'infra/database/control-totals.sql').read_text())) == meta['controls'],
            'Restored control totals differ')
    reset_restored_access()


def start_recovered():
    closed()
    require(query('SELECT count(*) FROM public.access_epoch;') == b'0', 'Missing recovery preparation')
    try:
        dc('up', '-d', '--no-deps', '--wait', '--wait-timeout', '300', 'api')
        require(query(CHECK) == b'1|0|0|0|0', 'Historical access remains')
        require(controls()['unbalancedHouseholds'] == 0, 'Recheck household totals')
    except Exception:
        dc('stop', 'api')
        raise
    print('Recovery checks passed. Keep ingress closed until deletion and financial checks pass.')


def retain_assets():
    old = DATA / 'previous'
    cid = dc('ps', '-q', 'frontend').decode().strip()
    require(re.fullmatch('[a-f0-9]{12,64}', cid), 'No running frontend')
    import tempfile
    with tempfile.TemporaryDirectory(dir=DATA) as tmp:
        run(['docker', 'cp', cid + ':/usr/share/nginx/html/assets', tmp])
        src = Path(tmp) / 'assets'
        require(src.is_dir() and any(src.glob('*.js')), 'Missing frontend bundles')
        old.mkdir(exist_ok=True)
        for item in src.rglob('*'):
            require(not item.is_symlink(), 'Unexpected asset link')
        # Keep the previously published immutable files. No index, config or application data.
        shutil.copytree(src, old / 'assets', dirs_exist_ok=True)
        for path in [old, *old.rglob('*')]:
            path.chmod(0o755 if path.is_dir() else 0o644)

def repository(kind, *args, stdout=None, stdin=None):
    # The two configs are root-only and never enter the web service.
    config = json.loads((KEYS / 'backup' / (kind + '.json')).read_text())
    require(set(config) == {'RESTIC_REPOSITORY', 'AWS_ACCESS_KEY_ID', 'AWS_SECRET_ACCESS_KEY'}
            and all(config.values()) and config['RESTIC_REPOSITORY'].startswith('s3:https://'),
            'Expected a dedicated S3 HTTPS repository')
    env = {'PATH': os.environ['PATH'], 'HOME': '/root', **config,
           'RESTIC_PASSWORD_FILE': str(KEYS / 'backup' / ('restic.password' if kind == 'database' else 'manifest.password'))}
    return run(['restic', '--no-cache', *args], env=env, stdout=stdout, stdin=stdin)


def stamp(kind):
    (DATA / ('.success-' + kind)).touch(mode=0o600)


def snapshot_id(value):
    require(re.fullmatch('[0-9a-f]{64}', value or ''), 'Use the full snapshot ID')
    return value


def snapshots(kind):
    return json.loads(repository(kind, 'snapshots', '--json', '--tag', 'finance-' + kind))


def latest(kind):
    from datetime import datetime
    rows = snapshots(kind)
    require(rows, 'No tagged snapshot')
    return max(rows, key=lambda r: datetime.fromisoformat(r['time']))


def replicate():
    import base64
    import fcntl
    with (CURRENT / '.lock').open('r+b') as lock:
        fcntl.lockf(lock, fcntl.LOCK_EX)
        files = {}
        for p in CURRENT.iterdir():
            if p.name in ('manifest-v1', 'catalog-v1') or p.suffix == '.entry':
                require(not p.is_symlink() and p.is_file(), 'Invalid manifest file')
                files[p.name] = base64.b64encode(p.read_bytes()).decode()
        require('catalog-v1' in files and (CURRENT / 'manifest-v1').read_text().strip()
                == 'finance-deletion-manifest-v1', 'Uninitialized manifest')
    # Do not hold the Java-compatible file lock across network I/O.
    import tempfile
    with tempfile.TemporaryFile(dir=CURRENT.parent) as payload:
        payload.write(json.dumps(files).encode())
        payload.seek(0)
        repository('manifest', 'backup', '--tag', 'finance-manifest', '--stdin',
                   '--stdin-filename', 'current.json', stdin=payload)
    stamp('manifest')


def recover_manifest(expected):
    import base64
    closed()
    require(not any(CURRENT.iterdir()), 'Manifest destination must be empty')
    require(latest('manifest')['id'] == snapshot_id(expected), 'Require latest independent manifest')
    files = json.loads(repository('manifest', 'dump', expected, '/current.json'))
    require('manifest-v1' in files and 'catalog-v1' in files, 'Missing catalog')
    for name, encoded in files.items():
        require(name in ('manifest-v1', 'catalog-v1') or re.fullmatch('[A-Za-z0-9_-]+[.]entry', name),
                'Invalid manifest entry')
        p = CURRENT / name
        with p.open('xb') as f:
            f.write(base64.b64decode(encoded, validate=True))
        os.chown(p, 10001, 10001)
    require((CURRENT / 'manifest-v1').read_text().strip() == 'finance-deletion-manifest-v1',
            'Unexpected manifest marker')


@contextmanager
def staging():
    stage = DATA / '.backup-stage'
    stage.mkdir(mode=0o700)
    try:
        yield stage
    finally:
        for name in ('controls.json', 'database.dump'):
            (stage / name).unlink(missing_ok=True)
        stage.rmdir()


def backup():
    with staging() as stage:
        export_database(stage)
        repository('database', 'backup', '--tag', 'finance-database', str(stage))
        repository('database', 'check')
        print('Database snapshot', latest('database')['id'])
    stamp('database')


def restore(snapshot):
    closed()
    with staging() as stage:
        for name in ('controls.json', 'database.dump'):
            path = stage / name
            with path.open('xb') as out:
                repository('database', 'dump', snapshot_id(snapshot), str(path), stdout=out)
        import_database(stage)


def prune(kind):
    from ops.retention import expired_snapshot_ids
    rows = snapshots(kind)
    require(rows, 'Missing snapshots')
    expired = expired_snapshot_ids(rows, days=34 if kind == 'database' else 1)
    for i in range(0, len(expired), 100):
        repository(kind, 'forget', *expired[i:i + 100])
    repository(kind, 'prune')
    repository(kind, 'check')
    require(snapshots(kind), 'Retention completed with no remaining snapshots')
    stamp('prune-' + kind)


def ensure_host():
    require(os.getuid() == 0 and all(p.is_mount() for p in (DATA.parent, CURRENT.parent)),
            'Ubuntu root shell and both dedicated mounts required')
    run(['python3', ROOT / 'scripts/host-preflight.py', '--data-root', DATA, '--manifest-root', CURRENT])


def main():
    import fcntl
    from vps_watch import watch, notify
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['provision-support', 'assets', 'backup', 'manifest', 'prune',
                        'snapshots', 'restore-manifest', 'restore-db', 'prepare-copy', 'start-recovered',
                        'watch', 'test-alert'])
    parser.add_argument('--snapshot')
    parser.add_argument('--isolated-recovery', action='store_true')
    args = parser.parse_args()
    action = args.action
    if action == 'watch':
        return watch()
    if action == 'test-alert':
        notify(['operator-test'])
        return
    ensure_host()
    if action in ('restore-manifest', 'restore-db', 'prepare-copy', 'start-recovered'):
        require(args.isolated_recovery and (ETC / 'recovery-only').is_file(), 'Isolated recovery host required')
        closed()
    elif action in ('backup', 'manifest', 'prune'):
        require(not (ETC / 'recovery-only').exists(), 'Recovery hosts cannot publish snapshots')
    # An independent lock prevents long database uploads delaying deletion replication.
    kind = 'manifest' if action in ('manifest', 'restore-manifest') else 'database'
    with (DATA / ('.lock-' + kind)).open('a') as handle:
        fcntl.flock(handle, fcntl.LOCK_EX)
        if action == 'provision-support':
            provision()
        elif action == 'assets':
            retain_assets()
        elif action == 'backup':
            backup()
        elif action == 'manifest':
            replicate()
        elif action == 'snapshots':
            for name in ['database', 'manifest']:
                for item in snapshots(name):
                    print(name, item['id'], item['time'])
        elif action == 'prune':
            prune('database')
            with (DATA / '.lock-manifest').open('a') as other:
                fcntl.flock(other, fcntl.LOCK_EX)
                prune('manifest')
        elif action == 'restore-manifest':
            recover_manifest(args.snapshot)
        elif action == 'restore-db':
            restore(args.snapshot)
        elif action == 'prepare-copy':
            reset_restored_access()
        elif action == 'start-recovered':
            start_recovered()


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('Operation failed:', str(error) if type(error) is RuntimeError else type(error).__name__, file=sys.stderr)
        sys.exit(1)

#!/usr/bin/env python3
"""Review a legacy package, then load only a stopped synthetic rehearsal target."""
import argparse
import json
from pathlib import Path
import sys

from migration.transform import digest, transform
from migration.sql import compile_sql
from ops.backup import operation_lock
from ops.common import ROOT, atomic_json, compose, load_context, sha256


def migrations():
    directory = ROOT / 'finance-tracker-springboot/src/main/resources/db/migration'
    return {'BOOT-INF/classes/db/migration/' + p.name: sha256(p) for p in sorted(directory.glob('*.sql'))}


def tooling():
    paths = [Path(__file__), *sorted((ROOT / 'scripts/migration').glob('*.py'))]
    return digest({p.name: sha256(p) for p in paths})


def read_json(path):
    path = Path(path)
    if path.is_symlink() or not path.is_file() or path.stat().st_size > 25 * 1024 * 1024:
        raise ValueError('Input must be a regular file of at most 25 MiB')
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError('Duplicate JSON key')
            result[key] = value
        return result
    return json.loads(path.read_text(encoding='utf-8'), object_pairs_hook=unique)


def plan(source, decisions, output):
    source_value, decision_value = read_json(source), read_json(decisions)
    result = transform(source_value, decision_value)
    manifest = {'format': 1, 'sourceDigest': result['sourceDigest'], 'decisionDigest': result['decisionDigest'],
                'cutoverAt': result['cutoverAt'], 'toolDigest': tooling(), 'schemaFiles': migrations(),
                'synthetic': decision_value.get('synthetic') is True}
    conversion = digest(manifest)
    directory = Path(output).resolve()
    if directory.exists():
        raise ValueError('Use a new package directory; existing evidence is never overwritten')
    directory.mkdir(parents=True, mode=0o700)
    report = {key: result[key] for key in ['counts', 'controls', 'exceptions', 'mappings', 'ready']}
    report['recurrencePreviews'] = [{'id': r['id'], 'state': r['state'], 'dates': r['preview']} for r in result['rules']]
    atomic_json(directory / 'review.json', report)
    files = {'review.json': sha256(directory / 'review.json')}
    if result['ready']:
        (directory / 'load.sql').write_text(compile_sql(result, conversion), encoding='utf-8', newline='\n')
        (directory / 'load.sql').chmod(0o600)
        files['load.sql'] = sha256(directory / 'load.sql')
    manifest.update(conversionDigest=conversion, files=files, ready=result['ready'])
    package = digest(manifest)
    atomic_json(directory / 'package.json', {**manifest, 'packageDigest': package})
    return {'packageDigest': package, 'ready': result['ready'], 'exceptionCount': len(result['exceptions'])}


def verify(directory, accepted):
    directory = Path(directory).resolve()
    manifest = read_json(directory / 'package.json')
    identity = {k: value for k, value in manifest.items() if k != 'packageDigest'}
    if manifest['packageDigest'] != accepted or digest(identity) != accepted or not manifest['ready']:
        raise ValueError('The reviewed, exception-free package digest must match')
    if manifest['toolDigest'] != tooling() or manifest['schemaFiles'] != migrations():
        raise ValueError('Tooling/schema changed; generate and review a new package')
    if set(manifest['files']) != {'review.json', 'load.sql'} or {p.name for p in directory.iterdir()} != {'package.json', 'review.json', 'load.sql'}:
        raise ValueError('Unexpected or missing package files')
    for name, expected in manifest['files'].items():
        file = directory / name
        if file.is_symlink() or not file.is_file() or sha256(file) != expected:
            raise ValueError('Package file changed after review')
    return manifest


def apply(context, directory, accepted):
    directory = Path(directory).resolve()
    manifest = verify(directory, accepted)
    if not manifest['synthetic']:
        raise ValueError('This executor supports synthetic rehearsals only; live cutover is a separate reviewed gate')
    target, info = load_context(context)
    if info.get('schemaFiles') != manifest['schemaFiles']:
        raise ValueError('Build a fresh rehearsal from the matching target JAR first')
    with operation_lock(target, 'deploy.lock'):
        if compose(target, 'ps', '--status', 'running', '-q', 'api').decode().strip():
            raise ValueError('Stop the target API and its workers before migration')
        compose(target, 'exec', '-T', '-e', 'PGPASSFILE=/run/secrets/migrator.pgpass', 'postgres',
                'psql', '-Xq', '-v', 'ON_ERROR_STOP=1', '-U', 'finance_migrator', '-d', 'finance',
                data=("SET ROLE finance_owner; SET app.legacy_rehearsal='approved-synthetic';\n" + (directory / 'load.sql').read_text()).encode())
        atomic_json(target / 'last-legacy-migration.json', {'packageDigest': accepted, 'sourceDigest': manifest['sourceDigest']})
    return {'applied': accepted, 'target': info['project']}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command', required=True)
    review = commands.add_parser('plan')
    for field in ['source', 'decisions', 'output']:
        review.add_argument('--' + field, required=True)
    load = commands.add_parser('apply')
    for field in ['context', 'package', 'accept-digest']:
        load.add_argument('--' + field, required=True)
    args = parser.parse_args()
    try:
        result = plan(args.source, args.decisions, args.output) if args.command == 'plan' else apply(args.context, args.package, args.accept_digest)
        print(json.dumps(result))
        if result.get('ready') is False:
            sys.exit(2)
    except Exception as error:
        # SQL errors can include source text; never print raw command diagnostics.
        print('Migration stopped: ' + (str(error) if isinstance(error, ValueError) else 'operation failed; inspect private local evidence'), file=sys.stderr)
        sys.exit(1)

#!/usr/bin/env python3
"""Execute M21 synthetic financial journeys against an isolated, running rehearsal."""
import argparse
from datetime import datetime, timezone
import time

from ops.backup import operation_lock
from ops.common import atomic_json, load_context
from qualification import journeys
from qualification.capacity import maximum_csv
from qualification.local import Rehearsal, require

SCENARIOS = {fn.__name__: fn for fn in (journeys.personal, journeys.household, journeys.freelance, maximum_csv)}


def main(context, scenarios):
    directory, _ = load_context(context)
    with operation_lock(directory, 'deploy.lock'):
        scenarios = list(scenarios or SCENARIOS)
        require(len(set(scenarios)) == len(scenarios), 'Duplicate scenario')
        require(not any((directory / ('m21-' + name + '.json')).exists() for name in scenarios),
                'Result already recorded. Use a fresh context for a new run.')
        run = Rehearsal(directory)
        users = [run.identity(label) for label in ('owner', 'member', 'third')]
        for name in scenarios:
            report_path = directory / ('m21-' + name + '.json')
            print('Checking ' + name, flush=True)
            run.statuses.clear()
            start = time.monotonic()
            private, controls = SCENARIOS[name](*users)
            require(run.artifact() == run.data['candidate'], 'Candidate changed during measurement')
            run.data[name] = private
            run.save()
            report = {'scenario': name, 'candidate': run.artifact(), 'controls': controls,
                      'requestStatuses': dict(run.statuses), 'elapsedSeconds': round(time.monotonic() - start, 2),
                      'finishedAt': datetime.now(timezone.utc).isoformat()}
            atomic_json(report_path, report)
            require(controls.get('under60Seconds', True), 'Import preview exceeded 60 seconds')
            print(name + ' passed', controls, flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--context', required=True)
    parser.add_argument('--scenario', choices=SCENARIOS, action='append')
    args = parser.parse_args()
    main(args.context, args.scenario)

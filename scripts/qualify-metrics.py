#!/usr/bin/env python3
"""Read aggregate local Prometheus measurements during a recorded M21 workload."""
import argparse
import json
import math

from ops.common import ROOT, atomic_json, load_context, run
from qualification.local import require


def expressions(seconds):
    """Range selectors use the actual workload window, excluding later drills."""
    require(30 <= seconds <= 10800, 'Invalid sample duration')
    interval = f'[{seconds}s]'
    def peak(metric):
        return 'max(max_over_time(' + metric + interval + '))'
    result = {
        'apiScrapes': 'min(count_over_time(up{job="api"}' + interval + '))',
        'apiUpFraction': 'min(avg_over_time(up{job="api"}' + interval + '))',
        'probeUpFraction': 'min(avg_over_time(finance_probe_success' + interval + '))',
        'peakProcessCpuFraction': peak('process_cpu_usage'),
        'peakHeapBytes': 'max_over_time((sum(jvm_memory_used_bytes{area="heap"}))[' + str(seconds) + 's:15s])',
        'peakGcPauseSec': peak('jvm_gc_pause_seconds_max'),
        'peakPoolActive': peak('hikaricp_connections_active'),
        'peakPoolPending': peak('hikaricp_connections_pending'),
        'peakAcquireSec': peak('hikaricp_connections_acquire_seconds_max'),
        'oldestJobSec': peak('platform_jobs_oldest_seconds'),
        'oldestOutboxSec': peak('platform_outbox_oldest_seconds'),
        'retainedOutboxRows': peak('platform_outbox_unrouted'),
        'peakFailedJobs': peak('platform_jobs_failed'),
        'maxServerSec': peak('http_server_requests_seconds_max{uri=~"/api/v1/.*"}'),
    }
    for p in (50, 95, 99):
        result[f'serverP{p}Sec'] = ('histogram_quantile(' + str(p / 100) +
            ',sum by(le)(rate(http_server_requests_seconds_bucket{uri=~"/api/v1/.*"}' + interval + ')))')
    return result


# Executed only inside the monitoring container, on its own loopback interface.
READER = """
import json, math, sys, urllib.request, urllib.parse
job=json.load(sys.stdin)
out={}
for name,expression in job['expressions'].items():
    params=urllib.parse.urlencode({'query':expression, 'time':job['at']})
    with urllib.request.urlopen('http://127.0.0.1:9091/api/v1/query?'+params,timeout=15) as response:
        result=json.load(response)['data']['result']
    value=float(result[0]['value'][1]) if len(result)==1 else None
    out[name]=round(value,6) if value is not None and math.isfinite(value) else None
print(json.dumps(out))
"""


def collect(context, phase):
    directory, info = load_context(context)
    source = directory / f'm21-{phase}-samples.json'
    samples = json.loads(source.read_text(encoding='utf-8'))
    candidate = samples['candidate']
    for field in ('project', 'apiImage', 'frontendImage', 'activeRelease'):
        require(candidate[field] == info[field], 'Wrong measurement candidate')
    # Old runs without an explicit timestamp use the atomic sample-file write time.
    end = samples.get('endedAtEpoch', source.stat().st_mtime)
    seconds = math.ceil(samples['elapsedSeconds'])
    payload = json.dumps({'at': end, 'expressions': expressions(seconds)}).encode()
    report = json.loads(run(['docker', 'compose', '--env-file', directory / 'compose.env',
        '-f', ROOT / 'infra/compose.rehearsal.yml', '-f', ROOT / 'infra/compose.monitoring.yml',
        'exec', '-T', 'collector', 'python3', '-c', READER], data=payload))
    print(report)
    require(report['apiScrapes'], 'Missing API observations')
    output = directory / f'm21-{phase}-metrics-{int(end)}.json'
    atomic_json(output, {'candidate': candidate, 'windowSeconds': seconds, 'endEpoch': end, 'observations': report})


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--context', required=True)
    parser.add_argument('phase', choices=['mixed', 'soak', 'burst', 'pilot'])
    args = parser.parse_args()
    collect(args.context, args.phase)

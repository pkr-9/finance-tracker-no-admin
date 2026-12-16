from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import json
import runpy
import sys
import tempfile
import unittest
from unittest.mock import patch

SCRIPTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SCRIPTS))
import vps
import vps_watch


class VpsTest(unittest.TestCase):
    def test_encrypted_tree_and_flat_devices(self):
        script = runpy.run_path(str(SCRIPTS / 'host-preflight.py'))
        crypt = {'path': '/dev/crypt', 'type': 'crypt'}
        lv = {'path': '/dev/lv', 'type': 'lvm'}
        tree = {'blockdevices': [dict(crypt, children=[lv])]}
        encrypted = script['encrypted_ancestor']
        self.assertTrue(encrypted(tree, '/dev/lv'))
        self.assertTrue(encrypted({'blockdevices': [crypt]}, '/dev/crypt'))
        self.assertFalse(encrypted({'blockdevices': [lv]}, '/dev/lv'))
        self.assertIn('"--tree"', (SCRIPTS / 'host-preflight.py').read_text())

    def test_proxy_address_is_reserved(self):
        compose = (vps.ROOT / 'infra/compose.prod.yml').read_text()
        self.assertIn('172.30.251.2/32', compose)
        self.assertIn('ipv4_address: 172.30.251.2', compose)
        self.assertIn('ip_range: 172.30.251.128/25', compose)
        self.assertIn('header_up X-Forwarded-For {http.request.remote.host}',
                      (vps.ROOT / 'infra/Caddyfile.prod').read_text())

    def test_recovery_refuses_running_ingress_or_api(self):
        for services in [b'postgres\napi', b'proxy\npostgres', b'', b'postgres\nmigrate']:
            with patch.object(vps, 'dc', return_value=services) as run:
                with self.assertRaises(RuntimeError):
                    vps.reset_restored_access()
                self.assertEqual(run.call_count, 1)

    def test_restore_refuses_nonempty_database(self):
        with patch.object(vps, 'dc', return_value=b'postgres') as run, patch.object(vps, 'query', return_value=b'1'):
            with self.assertRaisesRegex(RuntimeError, 'empty'):
                vps.import_database(Path('.'))
            run.assert_called_once()

    def test_recovered_access_must_be_empty(self):
        with patch.object(vps, 'dc', return_value=b'postgres') as run, patch.object(vps, 'query', side_effect=[b'0', b'1|0|1|0|0']):
            with self.assertRaisesRegex(RuntimeError, 'Historical'):
                vps.start_recovered()
            run.assert_called_with('stop', 'api')

    def test_no_implicit_snapshot_or_unsupported_repository(self):
        for value in ['latest', 'abc123', None, '0'*63, '--help']:
            with self.assertRaises(RuntimeError):
                vps.snapshot_id(value)
        with tempfile.TemporaryDirectory() as temp, patch.object(vps, 'KEYS', Path(temp)):
            (Path(temp) / 'backup').mkdir()
            (Path(temp) / 'backup/database.json').write_text('{}')
            with self.assertRaises(RuntimeError):
                vps.repository('database', 'snapshots')

    def test_alerts_fire_deduplicate_and_resolve(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(vps_watch, 'ETC', Path(temp)), \
                patch.object(vps_watch, 'notify') as notify, redirect_stdout(StringIO()):
            for _ in range(2):
                with self.assertRaises(SystemExit):
                    vps_watch.report(['database-stale'], 'host')
            notify.assert_called_once_with(['database-stale'], 'host')
            vps_watch.report([], 'host')
            notify.assert_called_with([], 'host')

    def test_local_monitor_detects_job_and_mail_pressure(self):
        with patch.object(vps_watch, 'report') as report, patch.object(vps, 'run'), \
                patch.object(vps, 'query', return_value=b'1|89'), \
                patch.object(vps, 'dc', side_effect=[b'[]', json.dumps(
                    {'services': {'api': {'environment': {'APP_MAIL_DAILY_CAP': '90'}}}})]):
            vps_watch.watch()
            self.assertIn('jobs', report.call_args.args[0])
            self.assertIn('mail-capacity', report.call_args.args[0])

    def test_alerts_require_https(self):
        with self.assertRaises(ValueError):
            vps_watch.https('http://example.invalid/alerts')

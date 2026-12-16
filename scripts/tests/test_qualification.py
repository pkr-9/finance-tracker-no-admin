import csv
from decimal import Decimal
import io
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts'))
from qualification import inventory
from qualification.capacity import MAX_BYTES, ROWS, percentiles, statement
from qualification.local import Loopback, Rehearsal


class CoverageTest(unittest.TestCase):
    def setUp(self):
        self.plan = json.loads(inventory.read('contracts/planned-operations.json'))['operations']
        self.paths = json.loads(inventory.read('contracts/openapi.json'))['paths']
        self.api = inventory.read('docs/03-api-contract.md')

    def match(self):
        return inventory.match_operations(self.plan, self.paths, self.api)

    def test_committed_index_matches_approved_inventory_and_present_suites(self):
        self.assertEqual(inventory.INDEX.read_text(encoding='utf-8'), inventory.generate())
        self.assertEqual(len(self.match()), 148)

    def test_month_is_mandatory_even_when_paths_match(self):
        operation = self.paths['/api/v1/workspaces/{w}/budgets']['get']
        month = next(p for p in operation['parameters'] if p['name'] == 'month')
        month['required'] = False
        with self.assertRaisesRegex(ValueError, 'require query month'):
            self.match()
        operation['parameters'].remove(month)
        with self.assertRaisesRegex(ValueError, 'require query month'):
            self.match()

    def test_wrong_verb_and_missing_operation(self):
        item = self.paths['/api/v1/auth/login']
        item['put'] = item.pop('post')
        with self.assertRaisesRegex(ValueError, 'method or path mismatch'):
            self.match()
        del item['put']
        with self.assertRaisesRegex(ValueError, 'AUTH-LOGIN'):
            self.match()

    def test_renamed_placeholders_do_not_hide_duplicate_routes(self):
        self.paths['/api/v1/workspaces/{alias}/budgets'] = {'get': {'operationId': 'DUPLICATE'}}
        with self.assertRaisesRegex(ValueError, 'Duplicate'):
            self.match()

    def test_design_without_permission_is_rejected(self):
        self.api = self.api.replace('| POST `/auth/login` | Public |',
                                    '| POST `/auth/login` | |')
        with self.assertRaisesRegex(ValueError, 'AUTH-LOGIN'):
            self.match()

    def test_added_read_requires_explicit_review(self):
        self.paths['/api/v1/new'] = {'get': {'operationId': 'NEW-READ'}}
        with self.assertRaisesRegex(ValueError, 'NEW-READ'):
            self.match()


class QualificationTest(unittest.TestCase):
    def test_csv_hits_both_limits_without_duplicate_transactions(self):
        payload = statement()
        self.assertEqual(len(payload), MAX_BYTES)
        records = list(csv.DictReader(io.StringIO(payload.decode('ascii'))))
        self.assertEqual(len(records), ROWS)
        self.assertEqual(len({r['title'] for r in records}), 2000)
        self.assertTrue(all(len(row) == 5 and max(map(len, row.values())) <= 2000 for row in records))
        self.assertEqual(sum(Decimal(row['amount']) for row in records), Decimal('-21990.00'))

    def test_nearest_rank_uses_all_samples(self):
        self.assertEqual(percentiles(list(range(100, 0, -1))), {'samples': 100, 'p50': 50, 'p95': 95, 'p99': 99})
        with self.assertRaisesRegex(RuntimeError, 'No latency'):
            percentiles([])

    def test_unexpected_host_or_port_refused_before_connecting(self):
        with patch('socket.create_connection') as connect:
            for host, port in [('example.invalid', 8443), ('api.finance.test', 443)]:
                with self.assertRaisesRegex(RuntimeError, 'Unexpected HTTPS destination'):
                    Loopback(host, port).connect()
            connect.assert_not_called()

    def test_cannot_adopt_data_or_change_artifacts_mid_run(self):
        from tempfile import TemporaryDirectory
        with TemporaryDirectory() as folder:
            directory = Path(folder)
            project = 'finance-m19-12345678'
            info = {'project': project}
            with (patch('qualification.local.load_context', return_value=(directory, info)),
                  patch('qualification.local.ssl.create_default_context'),
                  patch('qualification.local.compose', return_value=b'127.0.0.1:8443'),
                  patch.object(Rehearsal, 'container'), patch.object(Rehearsal, 'controls', side_effect=['21', '1', '21']),
                  patch.object(Rehearsal, 'artifact', return_value={'schema': '21'})):
                with self.assertRaisesRegex(RuntimeError, 'empty M21 rehearsal'):
                    Rehearsal(folder)
                fixture = directory / 'm21-fixture.json'
                self.assertFalse(fixture.exists())
                fixture.write_text(json.dumps({'project': project, 'candidate': {'schema': '19'}}))
                with self.assertRaisesRegex(RuntimeError, 'Candidate changed'):
                    Rehearsal(folder)

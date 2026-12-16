from copy import deepcopy
from datetime import date
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts'))
from migration.transform import canonical, transform, preview
from migration.sql import compile_sql
spec = importlib.util.spec_from_file_location('migrate', ROOT / 'scripts/legacy-migrate.py')
cli = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cli)


def fixture():
    u = '00000000-0000-0000-0000-000000000001'
    source = {'format': 1, 'users': [{'id': u, 'username': 'fixture-alice', 'email': 'alice@example.invalid', 'password': '$2a$10$' + '.' * 53}],
              'transactions': [{'id': '00000000-0000-0000-0000-000000000011', 'user_id': u, 'title': 'Salary', 'amount': '1000.10', 'type': 'INCOME', 'category': 'Salary', 'date': '2024-02-01', 'notes': None},
                               {'id': '00000000-0000-0000-0000-000000000012', 'user_id': u, 'title': 'Food', 'amount': '123.45', 'type': 'EXPENSE', 'category': 'Food', 'date': '2024-02-29', 'notes': None}],
              'budgets': [{'id': '00000000-0000-0000-0000-000000000021', 'user_id': u, 'category': 'Food', 'limit_amount': '200.00', 'month': '2024-02-15'}],
              'recurring_expenses': [{'id': '00000000-0000-0000-0000-000000000031', 'user_id': u, 'title': 'Rent', 'amount': '50.25', 'frequency': 'MONTHLY', 'day_of_period': 31, 'category': 'Rent'}]}
    at = '2026-12-11T00:00:00Z'
    decisions = {'format': 1, 'synthetic': True, 'cutoverAt': at,
                 'users': {u: {'adultAttestedAt': at, 'emailVerifiedAt': at, 'policyAcceptedAt': at, 'termsVersion': 'synthetic-v1', 'privacyVersion': 'synthetic-v1'}},
                 'categories': {canonical([u, kind, name]): name for kind, name in [('INCOME', 'Salary'), ('EXPENSE', 'Food'), ('EXPENSE', 'Rent')]}}
    return source, decisions


class MigrationTests(unittest.TestCase):
    def test_order_independent_conversion_preserves_decimal_dates_and_private_owner(self):
        source, decisions = fixture()
        result = transform(source, decisions)
        source['transactions'].reverse()
        self.assertEqual(result, transform(source, decisions))
        self.assertTrue(result['ready'])
        self.assertEqual(result['controls'][source['users'][0]['id']]['2024-02'], {'count': 2, 'income': '1000.10', 'expense': '123.45'})
        self.assertEqual(result['budgets'][0]['month'], '2024-02-01')
        self.assertEqual(result['rules'][0]['state'], 'PAUSED')
        self.assertEqual(result['users'][0]['openingDate'], '2024-02-01')

    def test_ambiguous_money_dates_types_and_owners_never_produce_loadable_sql(self):
        for key, value in [('amount', '1e2'), ('amount', '1.001'), ('amount', 100), ('amount', '-1'), ('amount', '0'),
                           ('date', '2024-02-30'), ('date', '2027-01-01'), ('type', 'TRANSFER'), ('user_id', '00000000-0000-0000-0000-000000000099')]:
            with self.subTest(key=key, value=value):
                source, decisions = fixture()
                source['transactions'][0][key] = value
                result = transform(source, decisions)
                self.assertFalse(result['ready'])
                self.assertTrue(result['exceptions'])
                with self.assertRaises(ValueError):
                    compile_sql(result, 'a' * 64)

    def test_missing_eligibility_hash_and_category_proof_is_quarantined_without_guessing(self):
        for mutation in ['proof', 'password', 'category']:
            source, decisions = fixture()
            if mutation == 'proof':
                decisions['users'] = {}
            elif mutation == 'password':
                source['users'][0]['password'] = 'unknown plaintext'
            else:
                decisions['categories'] = {}
            result = transform(source, decisions)
            self.assertFalse(result['ready'])
            self.assertNotIn('unknown plaintext', json.dumps(result['exceptions']))
            self.assertNotIn('alice@example.invalid', json.dumps(result['exceptions']))

    def test_duplicate_normalized_identity_budget_and_source_ids_block_the_package(self):
        for kind in ['identity', 'budget', 'id']:
            source, decisions = fixture()
            if kind == 'identity':
                other = {**source['users'][0], 'id': '00000000-0000-0000-0000-000000000002', 'email': 'ALICE@example.invalid'}
                source['users'].append(other)
            elif kind == 'budget':
                source['budgets'].append({**source['budgets'][0], 'id': '00000000-0000-0000-0000-000000000022', 'month': '2024-02-29'})
            else:
                source['transactions'].append(deepcopy(source['transactions'][0]))
            self.assertFalse(transform(source, decisions)['ready'])

    def test_recurrence_retains_anchor_after_february_and_weekly_day(self):
        self.assertEqual(preview('MONTHLY', date(2024, 1, 1), 31, 3), ['2024-01-31', '2024-02-29', '2024-03-31'])
        self.assertEqual(preview('WEEKLY', date(2024, 2, 5), None, 4), ['2024-02-05', '2024-02-12', '2024-02-19', '2024-02-26'])
        source, decisions = fixture()
        source['recurring_expenses'][0].update(frequency='WEEKLY', day_of_period=8)
        self.assertFalse(transform(source, decisions)['ready'])

    def test_sql_delimiter_and_quotes_from_user_text_are_data(self):
        source, decisions = fixture()
        source['transactions'][0]['title'] = "$migration$ '; DELETE FROM identity_users; --"
        sql = compile_sql(transform(source, decisions), 'a' * 64)
        self.assertIn('DO $migration_safe$ BEGIN', sql)
        self.assertIn("$migration$ ''; DELETE", sql)

    def test_reviewed_artifact_digest_binds_sql_and_review_even_if_inventory_is_rewritten(self):
        source, decisions = fixture()
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            (directory / 'source.json').write_text(json.dumps(source))
            (directory / 'decisions.json').write_text(json.dumps(decisions))
            output = directory / 'package'
            result = cli.plan(directory / 'source.json', directory / 'decisions.json', output)
            cli.verify(output, result['packageDigest'])
            with (output / 'load.sql').open('a') as stream:
                stream.write('-- tampered')
            manifest = json.loads((output / 'package.json').read_text())
            manifest['files']['load.sql'] = cli.sha256(output / 'load.sql')
            (output / 'package.json').write_text(json.dumps(manifest))
            with self.assertRaises(ValueError):
                cli.verify(output, result['packageDigest'])

    def test_duplicate_json_fields_are_rejected_before_interpretation(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / 'source.json'
            path.write_text('{"amount":"1.00","amount":"2.00"}')
            with self.assertRaises(ValueError):
                cli.read_json(path)

    def test_unknown_fields_invalid_ids_and_capacity_are_quarantined(self):
        source, decisions = fixture()
        source['transactions'][0]['id'] = 'private@example.invalid'
        source['budgets'][0]['unexpected'] = 'must not silently disappear'
        result = transform(source, decisions)
        self.assertFalse(result['ready'])
        self.assertNotIn('private@example.invalid', json.dumps(result['exceptions']))
        self.assertIn('UNEXPECTED_SOURCE_FIELDS', json.dumps(result['exceptions']))
        source, decisions = fixture()
        source['recurring_expenses'] = [{**source['recurring_expenses'][0], 'id': f'00000000-0000-0000-0000-{i:012d}'} for i in range(101)]
        self.assertIn('TARGET_CAPACITY_EXCEEDED', json.dumps(transform(source, decisions)['exceptions']))

    def test_free_text_is_preserved_including_multiline_and_empty_notes(self):
        source, decisions = fixture()
        source['transactions'][0].update(title='  Preserved title  ', notes='  First line\nSecond\tline  ')
        source['transactions'][1]['notes'] = ''
        result = transform(source, decisions)
        self.assertTrue(result['ready'])
        self.assertEqual(result['transactions'][0]['title'], '  Preserved title  ')
        self.assertEqual(result['transactions'][0]['notes'], '  First line\nSecond\tline  ')
        self.assertEqual(result['transactions'][1]['notes'], '')

    def test_executor_refuses_non_synthetic_data_before_loading_a_context(self):
        with patch.object(cli, 'verify', return_value={'synthetic': False}), patch.object(cli, 'load_context') as load:
            with self.assertRaisesRegex(ValueError, 'synthetic rehearsals only'):
                cli.apply('not-a-context', '.', 'a' * 64)
            load.assert_not_called()


if __name__ == '__main__':
    unittest.main()

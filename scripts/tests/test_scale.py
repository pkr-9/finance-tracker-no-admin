import importlib.util
import json
from io import StringIO
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
from collections import Counter
import unittest
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts'))
from qualification.observations import outcomes, review_access, verify_summary
from qualification.workload import PHASES, action, snapshot, perform, continuous_phase
import rehearsal

spec = importlib.util.spec_from_file_location('metrics', ROOT / 'scripts/qualify-metrics.py')
metrics = importlib.util.module_from_spec(spec)
spec.loader.exec_module(metrics)
drill_spec = importlib.util.spec_from_file_location('drills', ROOT / 'scripts/qualify-failures.py')
drills = importlib.util.module_from_spec(drill_spec)
drill_spec.loader.exec_module(drills)
rollout_spec = importlib.util.spec_from_file_location('rollout', ROOT / 'scripts/qualify-rollout.py')
rollout = importlib.util.module_from_spec(rollout_spec)
rollout_spec.loader.exec_module(rollout)


class ScaleTest(unittest.TestCase):
    def test_rollout_requires_same_schema_and_distinct_images(self):
        current = dict(id='new', apiImage='api2', frontendImage='web2', schemaFiles={'V1': 'hash'})
        earlier = dict(id='old', apiImage='api1', frontendImage='web1', schemaFiles={'V1': 'hash'})
        rollout.preconditions(current, earlier)
        for change in ({'schemaFiles': {'V1': 'changed'}}, {'apiImage': 'api2'},
                       {'frontendImage': 'web2'}, {'id': 'new'}):
            with self.assertRaises(RuntimeError):
                rollout.preconditions(current, earlier | change)

    def test_only_completed_continuous_phases_can_be_reused(self):
        with TemporaryDirectory() as directory:
            run = Mock(directory=Path(directory))
            run.artifact.return_value = {'apiImage': 'candidate'}
            self.assertFalse(continuous_phase(run, 'burst'))
            header = {'candidate': run.artifact(), 'phase': 'burst'}
            rows = [[n, 'read', 20, ''] for n in range(1, 21)]
            data = dict(header, samples=rows, elapsedSeconds=60)
            samples = run.directory / 'm21-burst-samples.json'
            samples.write_text(json.dumps(data))
            summary = run.directory / 'm21-burst.json'
            controls = {'users': 20, 'actions': 20, 'elapsedSeconds': 60, 'continuous': True,
                        'reconciled': True, 'errors': 0}
            for change in ({'users': 19}, {'actions': 21}, {'elapsedSeconds': 59.9},
                           {'continuous': False}, {'reconciled': False}, {'errors': 1}):
                summary.write_text(json.dumps(dict(header, controls=controls | change)))
                with self.assertRaisesRegex(RuntimeError, 'incomplete'):
                    continuous_phase(run, 'burst')
            summary.write_text(json.dumps(dict(header, controls=controls)))
            self.assertTrue(continuous_phase(run, 'burst'))
            rows[5][3] = 'HTTP 503'
            samples.write_text(json.dumps(data))
            with self.assertRaisesRegex(RuntimeError, 'incomplete'):
                continuous_phase(run, 'burst')
            run.artifact.return_value = {'apiImage': 'different'}
            rows[5][3] = ''
            samples.write_text(json.dumps(data))
            with self.assertRaisesRegex(RuntimeError, 'incomplete'):
                continuous_phase(run, 'burst')

    def test_fresh_candidate_only_reuses_pinned_images_and_release_metadata(self):
        with TemporaryDirectory() as directory:
            src = Path(directory)
            dst = src / 'destination'
            dst.mkdir()
            (dst / 'compose.env').write_text('PFT_PROJECT=new\nPFT_API_IMAGE=api\nPFT_FRONTEND_IMAGE=ui\n')
            name = 'a' * 32
            image = 'sha256:' + 'b' * 64
            release = dict(apiImage=image, frontendImage=image, schemaFiles={'V1': 'digest'},
                           jarSha256='jar', id=name)
            info = dict(release, releases=[release], activeRelease={'api': name, 'frontend': name},
                        project='original', privateSetting='must not copy')
            def read(path):
                return (dst, {'project': 'new'}) if path == dst else (src, info)
            with patch.object(rehearsal, 'load_context', side_effect=read), \
                    patch.object(rehearsal, 'initialize', return_value=dst) as init, \
                    patch.object(rehearsal, 'run', return_value=image.encode()):
                self.assertEqual(rehearsal.fresh(src), dst)
                saved = json.loads((dst / 'context.json').read_text())
                self.assertEqual(saved['project'], 'new')
                self.assertNotIn('privateSetting', saved)
                self.assertEqual((dst / 'compose.env').read_text().count(image), 2)
                info['activeRelease']['api'] = 'c' * 32
                with self.assertRaisesRegex(ValueError, 'paired'):
                    rehearsal.fresh(src)
                init.assert_called_once()

    def test_drills_reject_unknown_projects_and_services_before_interruption(self):
        test = Mock()
        test.info = {'project': 'finance-m19-12345678'}
        with patch.object(drills, 'compose', return_value=b'a' * 64) as compose, \
                patch.object(drills, 'run', return_value=b'{}') as command:
            with self.assertRaisesRegex(RuntimeError, 'Unsupported'):
                drills.verified_container(test, 'frontend')
            compose.assert_not_called()
            with self.assertRaisesRegex(RuntimeError, 'Wrong container'):
                drills.verified_container(test, 'api')
            self.assertEqual(command.call_count, 1)
            self.assertEqual(command.call_args.args[0][:2], ['docker', 'inspect'])

    def test_storage_outage_always_restarts_the_mock(self):
        test, owner, other = Mock(), Mock(), Mock()
        test.identity.side_effect = (owner, other)
        test.data = {'personal': {'workspace': 'test'}}
        owner.post.return_value = {'id': 'resource'}
        owner.get.return_value = b'csv'
        other.get.side_effect = RuntimeError('Unexpected access')
        with patch.object(drills, 'verified_container', return_value='mock'), patch.object(drills, 'run') as command:
            with self.assertRaisesRegex(RuntimeError, 'Unexpected access'):
                drills.storage(test)
            self.assertEqual(command.call_args.args[0], ['docker', 'start', 'mock'])

    def test_mail_timeout_always_unpauses_the_mock(self):
        test = Mock()
        test.controls.return_value = '2'
        test.identity.return_value.post.side_effect = RuntimeError('Failed to submit')
        with patch.object(drills, 'verified_container', return_value='mail'), patch.object(drills, 'run') as command:
            with self.assertRaisesRegex(RuntimeError, 'Failed to submit'):
                drills.mail(test)
            self.assertEqual(command.call_args.args[0], ['docker', 'unpause', 'mail'])

    def test_twenty_users_preserve_traffic_mix_and_area_caps(self):
        for step in range(77):
            work = {n: action(n, step) for n in range(1, 21)}
            self.assertEqual(Counter(work.values()), {'read': 12, 'save': 5, 'settings': 1, 'split': 1, 'receipt': 1})
            self.assertEqual((work[8], work[9]), ('read', 'read'))
            self.assertTrue(all(n <= 7 for n, kind in work.items() if kind in ('split', 'receipt')))
        self.assertEqual(PHASES['mixed'][:2], (20, 1800))
        self.assertEqual(PHASES['soak'][:2], (20, 7200))

    def test_failed_timing_included_even_when_followed_by_recovery(self):
        result = snapshot([(1, 'save', 11, ''), (2, 'save', 4023, 'HTTP 503')])
        self.assertEqual(result['actions'], 2)
        self.assertEqual(result['errors'], 1)
        self.assertEqual(result['latencyMs']['save']['p95'], 4023)

    def test_duplicate_submission_uses_identical_key_and_body(self):
        actor = Mock()
        actor.post.return_value = {'amount': '10.00'}
        state = actor, '/private', {}, '/house', {'amount': '10.00'}, '0.00'
        for _ in range(2):
            perform(state, 'split', 1, key='same-key')
        self.assertEqual(actor.post.call_args_list[0], actor.post.call_args_list[1])
        self.assertEqual(actor.post.call_args.kwargs['key'], 'same-key')
        self.assertEqual(actor.post.call_args.args, ('/house/household/expenses', {'amount': '10.00'}))

    def test_unknown_or_malformed_observer_data_never_enters_markdown(self):
        for item in ('OTHER,OWNER,201', 'REPORT,UNEXPECTED,403', 'REPORT,OWNER,600',
                     'REPORT,OWNER,200,extra', 'REPORT,OWNER,200 extra'):
            with self.assertRaises(ValueError):
                outcomes(StringIO(item), {'REPORT'})
        actual = outcomes(StringIO('REPORT,MEMBER,200\nREPORT,MEMBER,200\nREPORT,FORMER,404\n'), {'REPORT'})
        self.assertEqual(actual['REPORT'], {'MEMBER': {200}, 'FORMER': {404}})

    def test_access_review_flags_unexpected_successes(self):
        for role in ('ANONYMOUS', 'UNVERIFIED', 'NONMEMBER', 'FORMER', 'MISSING_USER', 'INVALID_SCOPE'):
            review_access('REPORT', 'Verified', {role: {401, 403, 404}})
            with self.assertRaisesRegex(ValueError, 'Review successful'):
                review_access('REPORT', 'Verified', {role: {403, 200}})
        review_access('AUTH-VERIFY', 'Public', {'UNVERIFIED': {204}})

    def test_observation_report_rejects_incomplete_or_flaky_runs(self):
        with TemporaryDirectory() as tmp:
            target = Path(tmp)
            summary = target / 'failsafe-reports/failsafe-summary.xml'
            summary.parent.mkdir()
            with self.assertRaisesRegex(ValueError, 'Missing completed'):
                verify_summary(target, 1)
            document = ('<failsafe-summary timeout="false"><completed>1</completed><errors>0</errors>'
                        '<failures>0</failures><skipped>0</skipped><flakes>0</flakes></failsafe-summary>')
            summary.write_text(document)
            verify_summary(target, 1)
            with self.assertRaisesRegex(ValueError, 'inconsistent'):
                verify_summary(target, 2)
            summary.write_text(document.replace('<flakes>0', '<flakes>1'))
            with self.assertRaisesRegex(ValueError, 'inconsistent'):
                verify_summary(target, 1)

    def test_metrics_are_bounded_to_the_requested_window(self):
        for duration in (0, 29, 10801):
            with self.assertRaisesRegex(RuntimeError, 'Invalid sample duration'):
                metrics.expressions(duration)
        for expression in metrics.expressions(1800).values():
            self.assertIn('[1800s', expression)

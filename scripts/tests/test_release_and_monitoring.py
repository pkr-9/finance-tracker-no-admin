from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import tempfile
import sys
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))


def module(name, relative):
    spec = importlib.util.spec_from_file_location(name, ROOT / relative)
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value


release = module("release", "scripts/release-artifact.py")
selection = module("selection", "scripts/select-release-run.py")
agent = module("monitor", "infra/monitoring/agent.py")
host = module("host", "scripts/host-preflight.py")
activation = module("activation", "scripts/activate-local.py")
rehearsal = module("rehearsal", "scripts/rehearsal.py")


class ReleaseTests(unittest.TestCase):
    def test_lazy_asset_compatibility_expires_old_sets_instead_of_accumulating_them(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            history = []
            for number in range(4):
                site = directory / "build" / str(number) / "frontend/site"
                (site / "assets").mkdir(parents=True)
                (site / "assets" / f"chunk-{number}.js").write_text(str(number))
                inventory = rehearsal.retain_assets(directory, site, history)
                self.assertEqual(inventory, [f"chunk-{number}.js"])
                self.assertEqual(sorted(path.name for path in (site / "assets").iterdir()),
                                 [f"chunk-{index}.js" for index in range(max(0, number - 2), number + 1)])
                history.append({"id": str(number), "frontendAssets": inventory})

    def test_conflicting_immutable_asset_cannot_replace_an_open_tabs_chunk(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            old = directory / "build/old/frontend/site/assets"
            current = directory / "current/assets"
            old.mkdir(parents=True)
            current.mkdir(parents=True)
            (old / "chunk.js").write_text("old bytes")
            (current / "chunk.js").write_text("different bytes")
            with self.assertRaisesRegex(ValueError, "asset name collision"):
                rehearsal.retain_assets(directory, current.parent, [{"id": "old", "frontendAssets": ["chunk.js"]}])

    def test_schema_change_is_refused_before_any_container_or_backup_action(self):
        state = {"schemaFiles": {"V1.sql": "old"}, "releases": [{"id": "candidate", "schemaFiles": {"V1.sql": "changed"}}]}
        with patch.object(activation, "load_context", return_value=(Path("unused"), state)), patch.object(activation, "run") as command:
            with self.assertRaises(ValueError):
                activation.activate("unused", "api", "candidate")
            command.assert_not_called()

    def test_failed_candidate_restores_previous_image_without_marking_it_successful(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            state = {"apiImage": "previous", "schemaFiles": {"V1.sql": "same"}, "releases": [{"id": "candidate", "apiImage": "new", "schemaFiles": {"V1.sql": "same"}}]}
            with patch.object(activation, "load_context", return_value=(directory, state)), patch.object(activation, "run"), patch.object(activation, "backup") as backup, patch.object(activation, "environment_image") as configure, patch.object(activation, "restart_component", side_effect=[RuntimeError("unhealthy"), None]):
                with self.assertRaisesRegex(RuntimeError, "previous image restored"):
                    activation.activate("unused", "api", "candidate")
                self.assertEqual([call.args[-1] for call in configure.call_args_list], ["new", "previous"])
                backup.assert_called_once()
                result = json.loads((directory / "last-activation.json").read_text())
                self.assertTrue(result["rolledBack"])
                self.assertEqual(result["active"], "previous")

    def test_monitoring_failure_does_not_hide_successful_application_rollback(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            state = {"apiImage": "previous", "schemaFiles": {"V1.sql": "same"}, "releases": [{"id": "candidate", "apiImage": "new", "schemaFiles": {"V1.sql": "same"}}]}
            with patch.object(activation, "load_context", return_value=(directory, state)), patch.object(activation, "run"), patch.object(activation, "backup"), patch.object(activation, "environment_image"), patch.object(activation, "restart_component", side_effect=[RuntimeError("monitoring unavailable"), None]), patch.object(activation, "reconnect_monitoring", side_effect=RuntimeError("still unavailable")):
                with self.assertRaisesRegex(RuntimeError, "monitoring recovery failed"):
                    activation.activate("unused", "api", "candidate")
                result = json.loads((directory / "last-activation.json").read_text())
                self.assertTrue(result["rolledBack"])
                self.assertFalse(result["monitoringRestored"])
                self.assertEqual(state["apiImage"], "previous")

    def test_unhealthy_previous_image_is_never_reported_as_a_successful_rollback(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            state = {"frontendImage": "previous", "releases": [{"id": "candidate", "frontendImage": "new"}]}
            with patch.object(activation, "load_context", return_value=(directory, state)), patch.object(activation, "run"), patch.object(activation, "environment_image"), patch.object(activation, "restart_component", side_effect=RuntimeError("unhealthy")):
                with self.assertRaisesRegex(RuntimeError, "previous image failed readiness"):
                    activation.activate("unused", "frontend", "candidate")
                result = json.loads((directory / "last-activation.json").read_text())
                self.assertFalse(result["rolledBack"])
                self.assertTrue(result["rollbackFailed"])

    def test_modified_extra_missing_and_wrong_revision_artifacts_are_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            content = directory / "application.jar"
            content.write_bytes(b"synthetic artifact")
            commit = "a" * 40
            release.atomic_json(directory / "release.json", {"format": 1, "component": "backend", "commit": commit, "files": {"application.jar": release.sha256(content)}})
            release.verify(directory, "backend", commit)
            for component, revision in [("frontend", commit), ("backend", "b" * 40)]:
                with self.assertRaises(ValueError):
                    release.verify(directory, component, revision)
            content.write_bytes(b"tampered")
            with self.assertRaises(ValueError):
                release.verify(directory, "backend", commit)
            content.unlink()
            with self.assertRaises(ValueError):
                release.verify(directory, "backend", commit)

    def test_release_requires_all_exact_main_checks_and_latest_attempt(self):
        commit = "a" * 40
        runs = [{"id": index, "name": name, "head_sha": commit, "head_branch": "main", "event": "push", "run_number": 1, "run_attempt": 1, "status": "completed", "conclusion": "success"} for index, name in enumerate(sorted(selection.REQUIRED))]
        selection.select(runs, commit, "backend")
        for key, value in [("head_sha", "b" * 40), ("head_branch", "codex/task"), ("event", "pull_request"), ("conclusion", "failure")]:
            altered = [dict(run) for run in runs]
            altered[0][key] = value
            with self.assertRaises(ValueError):
                selection.select(altered, commit, "backend")
        with self.assertRaises(ValueError):
            selection.select(runs + [{**runs[0], "run_attempt": 2, "conclusion": "failure"}], commit, "frontend")


class OperatingTests(unittest.TestCase):
    def test_availability_records_sampling_gaps_and_expires_90_day_aggregates(self):
        now = datetime(2026, 12, 5, tzinfo=timezone.utc).timestamp()
        values = {'finance_probe_success{service="frontend"}': 1, 'finance_probe_success{service="api"}': 0}
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            (directory / "2026-09-06.json").write_text('{}')
            agent.record_day(values, now, directory)
            agent.record_day(values, now + 3600, directory)
            result = json.loads((directory / "2026-12-05.json").read_text())
            self.assertEqual(result['sampledSeconds'], agent.INTERVAL)
            self.assertEqual(result['frontend']['successfulChecks'], 2)
            self.assertEqual(result['api']['successfulChecks'], 0)
            self.assertFalse((directory / "2026-09-06.json").exists())

    def test_missing_costs_do_not_report_zero_spend_and_thresholds_are_exact(self):
        self.assertEqual(agent.cost_metrics({}), {"finance_budget_verified": 0})
        value = {"monthlyInr": {"server": 2200, "storage": 300, "domain": 150, "email": 0, "monitoring": 0, "ci": 0, "contingency": 1350}, "quotas": {"mail": {"forecast": 90, "limit": 100}}}
        self.assertEqual(agent.cost_metrics(value)["finance_budget_forecast_ratio"], 1)
        self.assertEqual(agent.cost_metrics(value)['finance_quota_forecast_ratio{provider="mail"}'], 0.9)
        value["monthlyInr"]["server"] = -1
        self.assertEqual(agent.cost_metrics(value)["finance_budget_verified"], 0)

    def test_log_expiry_removes_stopped_service_logs_but_never_unknown_files(self):
        now = 1800000000
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            for name, days in [("application.log", 31), ("application.2026-01-01.0.log.gz", 30), ("caddy-2026-01-02.log.gz", 29), ("operator-notes.txt", 90)]:
                path = directory / name
                path.write_text("synthetic")
                os.utime(path, (now - days * 86400, now - days * 86400))
            agent.expire_logs(directory, now)
            self.assertEqual(sorted(path.name for path in directory.iterdir()), ["caddy-2026-01-02.log.gz", "operator-notes.txt"])

    def test_mount_requires_encrypted_ancestry_not_a_directory_name(self):
        tree = {"blockdevices": [{"path": "/dev/a", "type": "disk", "children": [{"path": "/dev/secure", "type": "crypt", "children": [{"path": "/dev/data", "type": "lvm"}]}]}, {"path": "/dev/plain", "type": "disk"}]}
        self.assertTrue(host.encrypted_ancestor(tree, "/dev/data"))
        self.assertFalse(host.encrypted_ancestor(tree, "/dev/plain"))
        self.assertFalse(host.encrypted_ancestor(tree, "/dev/missing"))


if __name__ == "__main__":
    unittest.main()

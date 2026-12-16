from datetime import datetime, timedelta, timezone
from pathlib import Path
import json
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ops import common
from ops.backup import operation_lock
from ops.retention import expired_snapshot_ids, validate_snapshot_id


class RetentionTests(unittest.TestCase):
    now = datetime(2026, 12, 4, tzinfo=timezone.utc)

    def item(self, number, days):
        return {"id": f"{number:064x}", "time": (self.now - timedelta(days=days)).isoformat()}

    def test_absolute_expiry_does_not_keep_the_newest_backup_forever(self):
        snapshots = [self.item(1, 60), self.item(2, 36)]
        self.assertEqual(expired_snapshot_ids(snapshots, self.now), [s["id"] for s in snapshots])

    def test_exact_ceiling_expires_but_recent_snapshot_survives(self):
        snapshots = [self.item(1, 35), self.item(2, 34.999), self.item(3, 0)]
        self.assertEqual(expired_snapshot_ids(snapshots, self.now), [snapshots[0]["id"]])

    def test_invalid_identity_and_time_never_reach_a_forget_command(self):
        for item in [{"id": "--keep-last", "time": self.now.isoformat()},
                     {"id": "a" * 64, "time": "2026-12-04"}, self.item(1, -1)]:
            with self.assertRaises(ValueError):
                expired_snapshot_ids([item], self.now)
        for identity in ["latest", "a" * 8, "../repository", "a" * 63 + ";"]:
            with self.assertRaises(ValueError):
                validate_snapshot_id(identity)

    def test_retention_cannot_exceed_the_promised_ceiling(self):
        with self.assertRaises(ValueError):
            expired_snapshot_ids([], self.now, 36)
        with self.assertRaises(ValueError):
            expired_snapshot_ids([], self.now.replace(tzinfo=None))


class OperationBoundaryTests(unittest.TestCase):
    def test_rehearsal_cannot_target_an_arbitrary_directory_or_production_context(self):
        with tempfile.TemporaryDirectory() as temporary, patch.object(common, "ROOT", Path(temporary)):
            root = Path(temporary)
            outside = root / "outside"
            outside.mkdir()
            with self.assertRaises(ValueError):
                common.load_context(outside)
            context = root / ".local/finance-m19-12345678"
            context.mkdir(parents=True)
            common.atomic_json(context / "context.json", {"kind": "production", "project": context.name})
            with self.assertRaises(ValueError):
                common.load_context(context)
            common.atomic_json(context / "context.json", {"kind": "synthetic-rehearsal", "project": context.name})
            self.assertEqual(common.load_context(context)[0], context)
            with self.assertRaises(ValueError):
                common.volume("production", "postgres-data")

    def test_backup_and_prune_are_mutually_exclusive_without_stale_lock_deletion(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            with operation_lock(directory):
                with self.assertRaises(OSError):
                    with operation_lock(directory):
                        self.fail("Concurrent operation acquired an exclusive lock")
            with operation_lock(directory):
                self.assertTrue((directory / "backup.lock").exists())


if __name__ == "__main__":
    unittest.main()

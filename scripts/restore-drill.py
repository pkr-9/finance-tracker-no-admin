#!/usr/bin/env python3
"""Restore a local encrypted snapshot into newly generated synthetic volumes only."""
import argparse
import json
from pathlib import Path
import shutil
import sys
import time
import uuid

from ops.backup import operation_lock, restic
from ops.common import ROOT, DB_OPERATIONS, atomic_json, compose, load_context, run, sha256, volume
from ops.retention import validate_snapshot_id
from rehearsal import initialize


def totals(context):
    return json.loads(compose(context, "exec", "-T", "-e", "PGPASSFILE=/run/secrets/backup.pgpass", "postgres",
        "psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-U", "finance_backup", "-d", "finance",
        data=(ROOT / "infra/database/control-totals.sql").read_bytes()))


def restore(context, snapshot):
    directory, source = load_context(context)
    validate_snapshot_id(snapshot)
    started = time.time()
    # No destination argument exists: a drill cannot overwrite an existing database.
    with operation_lock(directory):
        metadata = json.loads(restic(context, "dump", snapshot, "/staging/backup.json"))
        if metadata.get("format") != 1 or metadata.get("independentDeletionManifestIncluded") is not False:
            raise ValueError("Unsupported backup manifest")
        stage = directory / "staging" / uuid.uuid4().hex
        stage.mkdir(parents=True)
        try:
            dump = stage / "database.dump"
            with dump.open("wb") as output:
                restic(context, "dump", snapshot, "/staging/database.dump", stdout=output)
            if sha256(dump) != metadata["dumpSha256"]:
                raise RuntimeError("Restored database checksum mismatch")
            # A reviewed schema-compatible image must already exist locally.
            run(["docker", "image", "inspect", metadata["apiImage"]])
            destination = initialize()
            _, target = load_context(destination)
            target.update(apiImage=metadata["apiImage"], frontendImage=source["frontendImage"], jarSha256=metadata["jarSha256"])
            atomic_json(destination / "context.json", target)
            env = destination / "compose.env"
            images = {"PFT_API_IMAGE": target["apiImage"], "PFT_FRONTEND_IMAGE": target["frontendImage"]}
            env.write_text("\n".join(line.partition("=")[0] + "=" + images[line.partition("=")[0]] if line.partition("=")[0] in images else line for line in env.read_text().splitlines()) + "\n", encoding="utf-8", newline="\n")
            compose(destination, "up", "-d", "--wait", "postgres")
            with dump.open("rb") as input_file:
                compose(destination, "exec", "-T", "-e", "PGPASSFILE=/run/secrets/migrator.pgpass", "postgres",
                    "pg_restore", "-U", "finance_migrator", "-d", "finance", "--role=finance_owner", "--no-owner", "--no-acl", "--exit-on-error", stdin=input_file)
            compose(destination, "exec", "-T", "-e", "PGPASSFILE=/run/secrets/migrator.pgpass", "postgres",
                "psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "finance_migrator", "-d", "finance", data=(DB_OPERATIONS / "runtime-grants.sql").read_bytes())
            before = totals(destination)
            if before != metadata["controls"]:
                raise RuntimeError("Restored financial controls differ from the consistent backup")
            # A restored database never inherits a live epoch, even for a dump
            # created outside the normal backup job. Older images revoke on every boot.
            if int(before["schemaVersion"]) >= 21:
                compose(destination, "exec", "-T", "-e", "PGPASSFILE=/run/secrets/migrator.pgpass", "postgres",
                        "psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "finance_migrator", "-d", "finance",
                        data=b"SET ROLE finance_owner; DELETE FROM public.access_epoch;")
            # Copy the latest independent manifest, never the historical backup's
            # view of it. Quiesce the synthetic source before invoking this drill.
            api = json.loads(compose(context, "ps", "--format", "json", "api").decode() or "{}")
            if isinstance(api, list):
                api = next(iter(api), {})
            if api.get("State") == "running":
                raise RuntimeError("Stop the synthetic source API before copying its latest independent manifest")
            mounts = []
            for project, suffix, target_path, readonly in [
                (source["project"], "manifest", "/source-manifest", True), (target["project"], "manifest", "/target-manifest", False),
                (source["project"], "runtime-secrets", "/source-keys", True), (target["project"], "runtime-secrets", "/target-keys", False)]:
                mounts += ["--mount", f"type=volume,src={volume(project, suffix)},dst={target_path}" + (",readonly" if readonly else "")]
            copy = "set -eu; cp -a /source-manifest/. /target-manifest/; for f in hmac.key object-keys.properties deletion-keys.properties support-keys.properties; do cp -p /source-keys/$f /target-keys/$f; done; chown -R 10001:10001 /target-manifest /target-keys"
            run(["docker", "run", "--rm", "--network", "none", "--user", "0", *mounts, "--entrypoint", "sh", source["toolsImage"], "-c", copy])
            compose(destination, "up", "-d", "api", "mailpit", "s3mock")
            deadline = time.monotonic() + 240
            while time.monotonic() < deadline:
                try:
                    compose(destination, "exec", "-T", "api", "bash", "/app/healthcheck.sh")
                    break
                except RuntimeError:
                    time.sleep(3)
            else:
                raise RuntimeError("Restored application did not pass recovery readiness")
            if int(before["schemaVersion"]) >= 21:
                status = compose(destination, "exec", "-T", "-e", "PGPASSFILE=/run/secrets/backup.pgpass", "postgres",
                                 "psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-U", "finance_backup", "-d", "finance",
                                 data=b"""SELECT (SELECT count(*) FROM access_epoch) = 1
                                   AND NOT EXISTS (SELECT FROM session_metadata)
                                   AND NOT EXISTS (SELECT FROM spring_session)
                                   AND NOT EXISTS (SELECT FROM identity_tokens WHERE consumed_at IS NULL)
                                   AND NOT EXISTS (SELECT FROM invitations WHERE state='PENDING');""")
                if status.strip() != b"t":
                    raise RuntimeError("Restore did not invalidate historical access")
            after = totals(destination)
            if after["unbalancedHouseholds"] != 0:
                raise RuntimeError("Restored household obligations are not balanced")
            result = {"snapshotId": snapshot, "destination": target["project"], "checksumVerified": True,
                      "controlsBeforeReconciliation": before, "controlsAfterReconciliation": after,
                      "readinessAfterReconciliation": True, "completedAt": time.time(), "seconds": time.time() - started,
                      "backupAgeSeconds": started - metadata["startedAt"], "physicalHostLossTested": False}
            atomic_json(directory / "last-restore.json", result)
            return result
        finally:
            if stage.resolve().parent == directory / "staging" and not stage.is_symlink():
                shutil.rmtree(stage)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--context", required=True)
    parser.add_argument("--snapshot", required=True)
    args = parser.parse_args()
    try:
        print(json.dumps(restore(args.context, args.snapshot)))
    except Exception as error:
        if hasattr(error, "diagnostic"):
            (ROOT / ".artifacts/m19-restore-error.log").write_bytes(error.diagnostic)
        print(str(error), file=sys.stderr)
        sys.exit(1)

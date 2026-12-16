from __future__ import annotations

from contextlib import contextmanager
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import queue
import re
import shutil
import subprocess
import threading
import time
import uuid

from .common import ROOT, atomic_json, compose, load_context, run, sha256, volume
from .retention import expired_snapshot_ids, validate_snapshot_id


def pg_command(context, *args):
    directory, _ = load_context(context)
    return ["docker", "compose", "--env-file", directory / "compose.env", "-f", ROOT / "infra/compose.rehearsal.yml",
            "exec", "-T", "-e", "PGPASSFILE=/run/secrets/backup.pgpass", "postgres", *args]


@contextmanager
def consistent_snapshot(context):
    # Keep an exported REPEATABLE READ snapshot alive until pg_dump finishes.
    process = subprocess.Popen([str(p) for p in pg_command(context, "psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-U", "finance_backup", "-d", "finance")],
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    try:
        process.stdin.write("BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;\nSELECT pg_export_snapshot();\n")
        process.stdin.flush()
        replies = queue.Queue()
        reader = threading.Thread(target=lambda: replies.put(process.stdout.readline()), daemon=True)
        reader.start()
        snapshot = replies.get(timeout=15).strip()
        if not re.fullmatch(r"[0-9A-Fa-f]+-[0-9A-Fa-f]+-[0-9]+", snapshot):
            raise RuntimeError("Database did not export a valid consistent snapshot")
        yield snapshot
        process.stdin.write("ROLLBACK;\n\\q\n")
        process.stdin.flush()
        if process.wait(timeout=15):
            raise RuntimeError("Snapshot session failed")
    finally:
        if process.poll() is None:
            process.kill()
            process.wait(timeout=15)


@contextmanager
def operation_lock(directory, name="backup.lock"):
    # flock semantics through Python platform primitives; no stale lock-file deletion.
    if name not in ["backup.lock", "deploy.lock"]:
        raise ValueError("Unsupported operation lock")
    lock = directory / name
    with lock.open("a+b") as stream:
        stream.seek(0)
        if not stream.read(1):
            stream.write(b"0")
            stream.flush()
        stream.seek(0)
        if os.name == "nt":
            import msvcrt
            msvcrt.locking(stream.fileno(), msvcrt.LK_NBLCK, 1)
        else:
            import fcntl
            fcntl.flock(stream.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        try:
            yield
        finally:
            stream.seek(0)
            if os.name == "nt":
                msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)
            else:
                fcntl.flock(stream.fileno(), fcntl.LOCK_UN)


def restic(context, *args, stage=None, stage_readonly=True, stdout=None):
    directory, info = load_context(context)
    # A distinct repository volume models the off-host boundary locally. It is
    # explicitly not evidence of survival of physical host loss.
    command = ["docker", "run", "--rm", "--network", "none", "--user", "10001:10001",
               "--mount", f"type=volume,src={volume(info['project'], 'backup-repository')},dst=/repository",
               "--mount", f"type=volume,src={volume(info['project'], 'backup-secrets')},dst=/run/secrets,readonly"]
    if stage:
        command += ["--mount", f"type=bind,src={Path(stage).resolve()},dst=/staging" + (",readonly" if stage_readonly else "")]
    command += ["--entrypoint", "restic", info["toolsImage"], "--no-cache", "--repo", "/repository", "--password-file", "/run/secrets/restic.password", *args]
    return run(command, stdout=stdout)


def initialize_repository(context):
    directory, info = load_context(context)
    if info.get("repositoryInitialized"):
        restic(context, "cat", "config")
        return
    name = volume(info["project"], "backup-repository")
    run(["docker", "volume", "create", "--label", "finance.rehearsal=" + info["project"], name])
    run(["docker", "run", "--rm", "--network", "none", "--user", "0", "--entrypoint", "chown",
         "--mount", f"type=volume,src={name},dst=/repository", info["toolsImage"], "10001:10001", "/repository"])
    restic(context, "init")
    info["repositoryInitialized"] = True
    atomic_json(directory / "context.json", info)


def backup(context):
    directory, info = load_context(context)
    with operation_lock(directory):
        initialize_repository(context)
        stage = directory / "staging" / uuid.uuid4().hex
        if (directory / "staging").is_symlink():
            raise ValueError("Staging cannot be a symlink")
        stage.mkdir(parents=True)
        started = time.time()
        try:
            if shutil.disk_usage(stage).free < 512 * 1024 * 1024:
                raise RuntimeError("Insufficient staging capacity")
            with consistent_snapshot(context) as snapshot:
                query = "BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY; SET TRANSACTION SNAPSHOT '" + snapshot + "';\n"
                query += (ROOT / "infra/database/control-totals.sql").read_text(encoding="utf-8") + "\nROLLBACK;\n"
                controls = json.loads(run(pg_command(context, "psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-U", "finance_backup", "-d", "finance"), data=query.encode()))
                with (stage / "database.dump").open("wb") as output:
                    run(pg_command(context, "pg_dump", "-U", "finance_backup", "-d", "finance", "--format=custom", "--no-owner", "--no-acl",
                                   "--exclude-table-data=public.access_epoch", "--snapshot", snapshot), stdout=output)
                if (stage / "database.dump").stat().st_size < 1024:
                    raise RuntimeError("Database dump is empty or invalid")
                with (stage / "database.dump").open("rb") as source:
                    inventory = run(pg_command(context, "pg_restore", "--list"), stdin=source)
                if b" TABLE DATA public access_epoch " in inventory:
                    raise RuntimeError("Backup must exclude live access epoch data")
            if controls["unbalancedHouseholds"] != 0:
                raise RuntimeError("Financial control totals are invalid")
            manifest = {"format": 1, "startedAt": started, "controls": controls,
                        "dumpSha256": sha256(stage / "database.dump"), "apiImage": info["apiImage"],
                        "jarSha256": info["jarSha256"], "independentDeletionManifestIncluded": False}
            atomic_json(stage / "backup.json", manifest)
            # Only the selected leaf is mounted. The enclosing context stays 0700;
            # container UID 10001 needs read access to the two mounted input files.
            stage.chmod(0o755)
            (stage / "database.dump").chmod(0o644)
            (stage / "backup.json").chmod(0o644)
            # Stable paths and tags keep one logical backup series. Every snapshot
            # is retained until its absolute 35-day ceiling, independent of counts.
            output = restic(context, "backup", "/staging", "--host", info["project"], "--tag", "finance-db", "--json", stage=stage)
            summary = [json.loads(line) for line in output.splitlines() if line.strip()]
            identifier = next(item["snapshot_id"] for item in summary if item.get("message_type") == "summary")
            snapshots = json.loads(restic(context, "snapshots", "--json"))
            matches = [item["id"] for item in snapshots if item["id"].startswith(identifier)]
            if len(matches) != 1:
                raise RuntimeError("Backup snapshot identity is ambiguous")
            full_id = validate_snapshot_id(matches[0])
            restic(context, "check", "--read-data")
            result = {"snapshotId": full_id, "startedAt": started, "completedAt": time.time(),
                      "dumpBytes": (stage / "database.dump").stat().st_size, "verified": True}
            atomic_json(directory / "last-backup.json", result)
            return result
        finally:
            # Only this newly created staging leaf; never an operator-supplied path.
            if stage.resolve().parent == directory / "staging" and re.fullmatch(r"[0-9a-f]{32}", stage.name) and not stage.is_symlink():
                shutil.rmtree(stage)


def prune(context, now=None):
    directory, _ = load_context(context)
    with operation_lock(directory):
        snapshots = json.loads(restic(context, "snapshots", "--json"))
        identifiers = expired_snapshot_ids(snapshots, now or datetime.now(timezone.utc))
        if identifiers:
            restic(context, "forget", *identifiers)
        # Always retry prune, even if a previous forget succeeded before a crash.
        restic(context, "prune")
        restic(context, "check", "--read-data")
        remaining = json.loads(restic(context, "snapshots", "--json"))
        if expired_snapshot_ids(remaining, now or datetime.now(timezone.utc)):
            raise RuntimeError("Backup expiry is still overdue")
        atomic_json(directory / "last-retention.json", {"completedAt": time.time(), "expiredSnapshots": len(identifiers)})
        return len(identifiers)

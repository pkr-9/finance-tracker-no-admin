#!/usr/bin/env python3
"""Independent, same-schema image activation and rollback for synthetic rehearsal."""
import argparse
import json
import sys
import time
from ops.backup import backup, operation_lock
from ops.common import ROOT, atomic_json, compose, load_context, run


def environment_image(directory, component, identity):
    key = "PFT_API_IMAGE" if component == "api" else "PFT_FRONTEND_IMAGE"
    path = directory / "compose.env"
    lines = path.read_text().splitlines()
    path.write_text("\n".join(key + "=" + identity if line.startswith(key + "=") else line for line in lines) + "\n", encoding="utf-8", newline="\n")


def ready(context, component):
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        ids = compose(context, "ps", "-q", component).decode().strip()
        if ids:
            status = run(["docker", "inspect", "--format", "{{if .State.Health}}{{.State.Health.Status}}{{end}}", ids]).decode().strip()
            if status == "healthy":
                return
            if status == "unhealthy":
                break
        time.sleep(3)
    raise RuntimeError("Candidate did not become healthy")


def reconnect_monitoring(context):
    directory, _ = load_context(context)
    if (directory / "telemetry").is_dir():
        run([sys.executable, ROOT / "scripts/monitor-local.py", "start", "--context", directory])


def restart_component(context, component, monitoring=True):
    compose(context, "up", "-d", "--no-deps", "--force-recreate", component)
    if component == "api":
        compose(context, "up", "-d", "--no-deps", "--force-recreate", "mailpit", "s3mock")
    ready(context, component)
    if component == "api" and monitoring:
        reconnect_monitoring(context)


def activate(context, component, release_id):
    directory, info = load_context(context)
    candidate = next((entry for entry in info.get("releases", []) if entry["id"] == release_id), None)
    if component not in ["api", "frontend"] or candidate is None:
        raise ValueError("Choose an existing recorded component release")
    if component == "api" and (not candidate.get("schemaFiles") or candidate["schemaFiles"] != info.get("schemaFiles")):
        raise ValueError("Schema-changing activation needs a reviewed migration and compatibility rehearsal; automatic rollback is refused")
    image = candidate[component + "Image"]
    run(["docker", "image", "inspect", image])
    with operation_lock(directory, "deploy.lock"):
        _, info = load_context(context)
        if component == "api" and candidate["schemaFiles"] != info.get("schemaFiles"):
            raise ValueError("Active schema changed before the deployment lock was acquired")
        previous = info[component + "Image"]
        if component == "api":
            backup(context)
        environment_image(directory, component, image)
        try:
            restart_component(context, component)
        except Exception:
            environment_image(directory, component, previous)
            try:
                restart_component(context, component, monitoring=False)
            except Exception:
                atomic_json(directory / "last-activation.json", {"component": component, "candidate": image, "active": previous, "rolledBack": False, "rollbackFailed": True, "completedAt": time.time()})
                raise RuntimeError("Candidate and previous image failed readiness; preserve evidence and keep service closed") from None
            monitoring_restored = True
            if component == "api":
                try:
                    reconnect_monitoring(context)
                except Exception:
                    monitoring_restored = False
            atomic_json(directory / "last-activation.json", {"component": component, "candidate": image, "active": previous, "rolledBack": True, "monitoringRestored": monitoring_restored, "completedAt": time.time()})
            if not monitoring_restored:
                raise RuntimeError("Candidate failed; previous image restored, but monitoring recovery failed; repair monitoring before another activation") from None
            raise RuntimeError("Candidate failed; previous image restored without changing the database") from None
        _, updated = load_context(context)  # preserve backup metadata updates
        updated[component + "Image"] = image
        updated.setdefault("activeRelease", {})[component] = release_id
        if component == "api":
            updated["jarSha256"] = candidate["jarSha256"]
        atomic_json(directory / "context.json", updated)
        result = {"component": component, "previous": previous, "active": image, "release": release_id, "rolledBack": False, "completedAt": time.time()}
        atomic_json(directory / "last-activation.json", result)
        return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--context", required=True)
    parser.add_argument("--component", choices=["api", "frontend"], required=True)
    parser.add_argument("--release", required=True)
    args = parser.parse_args()
    print(json.dumps(activate(args.context, args.component, args.release)))

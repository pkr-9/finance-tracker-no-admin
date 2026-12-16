#!/usr/bin/env python3
"""Create and operate an isolated synthetic container rehearsal; never production."""
from __future__ import annotations

import argparse
import base64
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import sys
import time
import uuid
import hashlib
import zipfile

from ops.common import ROOT, IMAGES, DB_OPERATIONS, atomic_json, compose, load_context, run, sha256, volume
from ops.backup import operation_lock

VOLUMES = {"postgres-data": "/database", "db-certificates": "/certificates", "db-trust": "/trust",
           "db-secrets": "/db-secrets", "manifest": "/manifest", "logs": "/logs",
           "caddy-data": "/caddy-data", "caddy-config": "/caddy-config", "runtime-secrets": "/runtime-secrets",
           "migration-secrets": "/migration-secrets", "backup-secrets": "/backup-secrets"}


def secret_file(path, content):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        stream.write(content)
    path.chmod(0o600)


def initialize():
    project = "finance-m19-" + uuid.uuid4().hex[:8]
    directory = ROOT / ".local" / project
    directory.mkdir(parents=True, exist_ok=False)
    directory.chmod(0o700)
    passwords = {role: secrets.token_urlsafe(32) for role in ["admin", "migrator", "runtime", "backup"]}
    runtime = directory / "secrets/runtime"
    secret_file(runtime / "spring.datasource.username", "finance_runtime")
    secret_file(runtime / "spring.datasource.password", passwords["runtime"])
    secret_file(runtime / "hmac.key", base64.b64encode(secrets.token_bytes(32)).decode())
    for purpose in ["object", "deletion", "support"]:
        secret_file(runtime / (purpose + "-keys.properties"), "active=v1\nv1=" + base64.b64encode(secrets.token_bytes(32)).decode() + "\n")
    secret_file(runtime / "storage.properties", "accessKey=local-synthetic\nsecretKey=local-synthetic\n")
    secret_file(directory / "secrets/migration/username", "finance_migrator")
    secret_file(directory / "secrets/migration/password", passwords["migrator"])
    secret_file(directory / "secrets/database/admin.password", passwords["admin"])
    secret_file(directory / "secrets/database/admin.pgpass", "*:*:*:postgres:" + passwords["admin"] + "\n")
    secret_file(directory / "secrets/database/backup.pgpass", "*:*:*:finance_backup:" + passwords["backup"] + "\n")
    secret_file(directory / "secrets/database/migrator.pgpass", "*:*:*:finance_migrator:" + passwords["migrator"] + "\n")
    secret_file(directory / "secrets/backup/restic.password", secrets.token_urlsafe(48))
    roles = (DB_OPERATIONS / "roles.sql").read_text(encoding="utf-8")
    variables = "".join("\\set " + role + "_password '" + passwords[role] + "'\n" for role in ["migrator", "runtime", "backup"])
    secret_file(directory / "roles.initial.sql", variables + roles)
    context = {"kind": "synthetic-rehearsal", "project": project, "createdAt": int(time.time()), "initialized": False}
    atomic_json(directory / "context.json", context)
    tools_tag = project + "-tools:current"
    run(["docker", "build", "--tag", tools_tag, "--file", ROOT / "infra/Dockerfile.tools", ROOT / "infra"])
    context["toolsImage"] = run(["docker", "image", "inspect", "--format", "{{.Id}}", tools_tag]).decode().strip()
    atomic_json(directory / "context.json", context)
    lines = {"PFT_PROJECT": project, "PFT_CONTEXT": directory.as_posix(),
             "PFT_API_IMAGE": project + "-api:current", "PFT_FRONTEND_IMAGE": project + "-frontend:current"}
    for key in ["postgres", "caddy", "mailpit", "s3mock"]:
        lines[key.upper() + "_IMAGE"] = IMAGES[key]
    (directory / "compose.env").write_text("".join(f"{key}={value}\n" for key, value in lines.items()), encoding="utf-8", newline="\n")
    for name in VOLUMES:
        run(["docker", "volume", "create", "--label", "finance.rehearsal=" + project, volume(project, name)])
    mounts = [part for name, target in VOLUMES.items() for part in ["--mount", f"type=volume,src={volume(project, name)},dst={target}"]]
    run(["docker", "run", "--rm", "--network", "none", "--user", "0", *mounts,
         "--mount", f"type=bind,src={directory},dst=/input,readonly",
         "--mount", f"type=bind,src={ROOT / 'infra/rehearsal-init-volumes.sh'},dst=/init.sh,readonly",
         "--entrypoint", "bash", context["toolsImage"], "/init.sh"])
    run(["docker", "run", "--rm", "--network", "none", "--user", "70:70",
         "--mount", f"type=volume,src={volume(project, 'postgres-data')},dst=/var/lib/postgresql/data",
         "--mount", f"type=volume,src={volume(project, 'db-secrets')},dst=/run/bootstrap,readonly",
         "--mount", f"type=bind,src={ROOT / 'infra/rehearsal-init-database.sh'},dst=/init.sh,readonly",
         "--entrypoint", "bash", IMAGES["postgres"], "/init.sh"])
    (directory / "roles.initial.sql").unlink()
    run(["docker", "run", "--rm", "--network", "none", "--user", "70:70", "--entrypoint", "rm",
         "--mount", f"type=volume,src={volume(project, 'db-secrets')},dst=/run/bootstrap",
         IMAGES["postgres"], "/run/bootstrap/roles.initial.sql"])
    context["initialized"] = True
    atomic_json(directory / "context.json", context)
    print(directory)
    return directory


def build(context, jar, frontend):
    directory, _ = load_context(context)
    with operation_lock(directory, "deploy.lock"):
        return build_candidate(context, jar, frontend)


def paired_release(context):
    """Resolve an existing local API and frontend pair by immutable image IDs."""
    source, _ = load_context(context)
    with operation_lock(source, "deploy.lock"):
        _, info = load_context(source)
        release = info.get("activeRelease", {}).get("api", "")
        if not re.fullmatch(r"[0-9a-f]{32}", release) or info["activeRelease"].get("frontend") != release:
            raise ValueError("Choose a recorded, paired local release")
        candidate = next((item for item in info["releases"] if item["id"] == release), None)
        if not candidate or any(candidate[key] != info[key] for key in
                                ("apiImage", "frontendImage", "jarSha256", "schemaFiles")):
            raise ValueError("Release metadata does not match the active build")
        for key in ("apiImage", "frontendImage"):
            image = candidate[key]
            if not re.fullmatch("sha256:[0-9a-f]{64}", image) or run(
                    ["docker", "image", "inspect", "--format", "{{.Id}}", image]).decode().strip() != image:
                raise ValueError("Exact release image missing from the local cache")
        return candidate


def fresh(context):
    """Reuse a verified local release with new data, keys, credentials and volumes."""
    candidate = paired_release(context)
    directory = initialize()
    _, target = load_context(directory)
    for key in ("apiImage", "frontendImage", "jarSha256", "schemaFiles"):
        target[key] = candidate[key]
    target["activeRelease"] = {"api": candidate["id"], "frontend": candidate["id"]}
    target["releases"] = [candidate]
    save_images(directory, target)
    return directory


def retain_assets(directory, site, releases):
    assets = site / "assets"
    assets.mkdir(exist_ok=True)
    own_assets = sorted(path.name for path in assets.iterdir() if path.is_file() and not path.is_symlink() and path.suffix != ".map")
    for previous in releases[-2:]:
        old_assets = directory / "build" / previous["id"] / "frontend/site/assets"
        if not old_assets.is_dir():
            continue
        # Older local contexts lack inventories. Carry their files for this
        # compatibility window only; never include them in the new inventory.
        names = previous.get("frontendAssets", [path.name for path in old_assets.iterdir()])
        for name in names:
            if not isinstance(name, str) or Path(name).name != name or "/" in name or "\\" in name:
                raise ValueError("Invalid retained asset name")
            asset = old_assets / name
            if not asset.is_file() or asset.is_symlink() or asset.suffix == ".map":
                continue
            destination = assets / name
            if destination.exists() and sha256(destination) != sha256(asset):
                raise ValueError("Immutable frontend asset name collision")
            if not destination.exists():
                shutil.copyfile(asset, destination)
    return own_assets


def build_candidate(context, jar, frontend):
    directory, info = load_context(context)
    jar = Path(jar).resolve()
    frontend = Path(frontend).resolve()
    if not jar.is_file() or not all((frontend / name).is_file() for name in ["runtime-config.json", "index.html", "404.html", "security-headers.conf"]):
        raise ValueError("Prepared backend JAR and configured frontend artifact required")
    if json.loads((frontend / "runtime-config.json").read_text())["apiBaseUrl"] != "https://api.finance.test:8443/api/v1":
        raise ValueError("Configure the frontend for this synthetic HTTPS API before building")
    release = uuid.uuid4().hex
    output = directory / "build" / release
    output.mkdir(parents=True)
    backend = output / "backend"
    backend.mkdir(exist_ok=True)
    shutil.copyfile(jar, backend / "application.jar")
    shutil.copyfile(ROOT / "infra/healthcheck.sh", backend / "healthcheck.sh")
    shutil.copyfile(ROOT / "finance-tracker-springboot/Dockerfile.release", backend / "Dockerfile")
    web = output / "frontend"
    shutil.copytree(frontend, web / "site", ignore=shutil.ignore_patterns("*.map", ".vite"))
    # Keep the preceding two immutable asset sets so an open tab can load a lazy
    # chunk after promotion. Never copy old HTML, configuration or source maps.
    own_assets = retain_assets(directory, web / "site", info.get("releases", []))
    shutil.copyfile(ROOT / "finance-tracker-react/nginx.conf", web / "nginx.conf")
    shutil.copyfile(ROOT / "finance-tracker-react/nginx-main.conf", web / "nginx-main.conf")
    shutil.copyfile(ROOT / "finance-tracker-react/Dockerfile.release", web / "Dockerfile")
    candidate = {"id": release, "jarSha256": sha256(jar), "frontendAssets": own_assets}
    with zipfile.ZipFile(jar) as archive:
        candidate["schemaFiles"] = {name: hashlib.sha256(archive.read(name)).hexdigest() for name in sorted(archive.namelist()) if name.startswith("BOOT-INF/classes/db/migration/") and name.endswith(".sql")}
    for name, folder in [("api", backend), ("frontend", web)]:
        tag = info["project"] + "-" + name + ":" + release
        run(["docker", "build", "--tag", tag, folder])
        candidate[name + "Image"] = run(["docker", "image", "inspect", "--format", "{{.Id}}", tag]).decode().strip()
        if name + "Image" not in info:
            info[name + "Image"] = candidate[name + "Image"]
            info.setdefault("activeRelease", {})[name] = release
    info.setdefault("jarSha256", candidate["jarSha256"])
    if "schemaFiles" not in info and len(info.get("releases", [])) == 0:
        info["schemaFiles"] = candidate["schemaFiles"]
    info.setdefault("releases", []).append(candidate)
    save_images(directory, info)
    print("Built candidate " + release + "; running components are unchanged until activation.")


def save_images(directory, info):
    environment = directory / "compose.env"
    lines = environment.read_text(encoding="utf-8").splitlines()
    images = {"PFT_API_IMAGE": info["apiImage"], "PFT_FRONTEND_IMAGE": info["frontendImage"]}
    environment.write_text("\n".join(key + "=" + images[key] if (key := line.partition("=")[0]) in images else line for line in lines) + "\n", encoding="utf-8", newline="\n")
    atomic_json(directory / "context.json", info)


def start(context):
    directory, info = load_context(context)
    if not info.get("initialized") or not info.get("apiImage"):
        raise ValueError("Initialize and build this rehearsal first")
    compose(context, "up", "-d", "--wait", "postgres")
    compose(context, "run", "--rm", "migrate")
    compose(context, "exec", "-T", "-e", "PGPASSFILE=/run/secrets/migrator.pgpass", "postgres",
            "psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "finance_migrator", "-d", "finance",
            data=(DB_OPERATIONS / "runtime-grants.sql").read_bytes())
    compose(context, "up", "-d", "api", "frontend", "mailpit", "s3mock", "proxy")
    print("Rehearsal started on loopback TLS port 8443; wait for readiness before testing.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["init", "fresh", "build", "start", "stop", "status", "trust"])
    parser.add_argument("--context")
    parser.add_argument("--jar")
    parser.add_argument("--frontend")
    args = parser.parse_args()
    if args.command == "init":
        initialize()
    elif not args.context:
        parser.error("--context is required")
    elif args.command == "fresh":
        fresh(args.context)
    elif args.command == "build":
        build(args.context, args.jar, args.frontend)
    elif args.command == "start":
        start(args.context)
    elif args.command == "stop":
        compose(args.context, "stop")
        print("Stopped this rehearsal; volumes, manifests, keys and backups are preserved.")
    elif args.command == "trust":
        directory, _ = load_context(args.context)
        compose(args.context, "cp", "proxy:/data/caddy/pki/authorities/local/root.crt", str(directory / "browser-ca.crt"))
        print("Local test CA copied; no operating-system trust settings were changed.")
    else:
        print(compose(args.context, "ps").decode())


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        if hasattr(error, "diagnostic"):
            diagnostic = ROOT / ".artifacts/m19-operation-error.log"
            diagnostic.parent.mkdir(exist_ok=True)
            diagnostic.write_bytes(error.diagnostic)
            print(str(error) + "; private diagnostic saved under .artifacts.", file=sys.stderr)
        else:
            print(str(error), file=sys.stderr)
        sys.exit(1)

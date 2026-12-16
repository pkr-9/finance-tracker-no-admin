#!/usr/bin/env python3
"""Package successful CI outputs; verify their complete inventory before promotion."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
from ops.common import ROOT, atomic_json, sha256


def verify(directory, component, commit):
    if component not in ["backend", "frontend"] or not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise ValueError("Exact component and commit required")
    directory = Path(directory).resolve()
    manifest = json.loads((directory / "release.json").read_text())
    if manifest.get("format") != 1 or manifest.get("component") != component or manifest.get("commit") != commit:
        raise ValueError("Artifact provenance differs from the approved release")
    actual = {}
    for file in directory.rglob("*"):
        if file.is_symlink():
            raise ValueError("Artifact cannot contain symlinks")
        if file.is_file() and file != directory / "release.json":
            actual[file.relative_to(directory).as_posix()] = sha256(file)
    if not actual or actual != manifest.get("files"):
        raise ValueError("Artifact inventory or checksum mismatch")
    return manifest


def package(component, commit, destination):
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise ValueError("A full source commit is required")
    destination = Path(destination).resolve()
    destination.mkdir(parents=True, exist_ok=False)
    if component == "backend":
        shutil.copyfile(ROOT / "finance-tracker-springboot/target/finance-tracker-springboot-0.0.1-SNAPSHOT.jar", destination / "application.jar")
        shutil.copyfile(ROOT / "finance-tracker-springboot/target/bom.json", destination / "bom.json")
        shutil.copyfile(ROOT / "finance-tracker-springboot/Dockerfile.release", destination / "Dockerfile")
        shutil.copyfile(ROOT / "infra/healthcheck.sh", destination / "healthcheck.sh")
    elif component == "frontend":
        shutil.copytree(ROOT / "finance-tracker-react/dist", destination / "site", ignore=shutil.ignore_patterns("*.map", ".vite"))
        shutil.copyfile(ROOT / "finance-tracker-react/Dockerfile.release", destination / "Dockerfile")
        shutil.copyfile(ROOT / "finance-tracker-react/nginx.conf", destination / "nginx.conf")
        shutil.copyfile(ROOT / "finance-tracker-react/nginx-main.conf", destination / "nginx-main.conf")
    else:
        raise ValueError("Unknown release component")
    shutil.copyfile(ROOT / "contracts/openapi.json", destination / "openapi.json")
    files = {p.relative_to(destination).as_posix(): sha256(p) for p in sorted(destination.rglob("*")) if p.is_file()}
    atomic_json(destination / "release.json", {"format": 1, "component": component, "commit": commit, "files": files})
    verify(destination, component, commit)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["package", "verify"])
    parser.add_argument("--component", required=True, choices=["backend", "frontend"])
    parser.add_argument("--commit", required=True)
    parser.add_argument("--directory", required=True)
    args = parser.parse_args()
    if args.action == "package":
        package(args.component, args.commit, args.directory)
    else:
        verify(args.directory, args.component, args.commit)
    print("Release artifact inventory verified.")

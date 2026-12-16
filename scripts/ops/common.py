from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
IMAGES = json.loads((ROOT / "infra/images.json").read_text(encoding="utf-8"))
DB_OPERATIONS = ROOT / "finance-tracker-springboot/src/main/resources/db/operations"


def run(args, *, data=None, env=None, stdout=None, stdin=None):
    result = subprocess.run([str(v) for v in args], input=data, env=env,
                            stdin=stdin, stdout=stdout or subprocess.PIPE, stderr=subprocess.PIPE)
    if result.returncode:
        # Never include environment values, dump bytes or SQL inputs in errors.
        error = RuntimeError(f"{Path(args[0]).name} failed with exit {result.returncode}")
        error.diagnostic = result.stderr
        raise error
    return result.stdout


def atomic_json(path: Path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.is_symlink():
        raise ValueError("State file cannot be a symlink")
    fd, temporary = tempfile.mkstemp(prefix=".state-", dir=path.parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as stream:
            json.dump(value, stream, indent=2)
            stream.write("\n")
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)


def sha256(path: Path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def load_context(path):
    directory = Path(path).resolve()
    if not directory.is_relative_to((ROOT / ".local").resolve()):
        raise ValueError("Rehearsals must stay inside this project's ignored .local directory")
    value = json.loads((directory / "context.json").read_text(encoding="utf-8"))
    if value.get("kind") != "synthetic-rehearsal" or not re.fullmatch(r"finance-m19-[a-f0-9]{8}", value.get("project", "")):
        raise ValueError("Not a recognized synthetic rehearsal")
    if directory.name != value["project"]:
        raise ValueError("Rehearsal identity does not match its directory")
    return directory, value


def compose(context, *args, **kwargs):
    directory, _ = load_context(context)
    return run(["docker", "compose", "--env-file", directory / "compose.env",
                "-f", ROOT / "infra/compose.rehearsal.yml", *args], **kwargs)


def volume(project, suffix):
    if not re.fullmatch(r"finance-m19-[a-f0-9]{8}", project) or not re.fullmatch(r"[a-z-]+", suffix):
        raise ValueError("Invalid rehearsal volume identity")
    return f"{project}_{suffix}"

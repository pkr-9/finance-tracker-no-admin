#!/usr/bin/env python3
"""Select only successful main push runs for an exact manually chosen revision."""
import argparse
import json
from pathlib import Path
import re

REQUIRED = {"Backend CI", "Frontend CI", "Contracts and documentation CI", "Initial security checks", "Operations CI"}


def select(runs, commit, component):
    if not re.fullmatch(r"[0-9a-f]{40}", commit) or component not in ["backend", "frontend"]:
        raise ValueError("Invalid release selection")
    matches = {}
    for run in runs:
        if run.get("head_sha") == commit and run.get("head_branch") == "main" and run.get("event") == "push" and run.get("name") in REQUIRED:
            name = run["name"]
            if name not in matches or run["run_number"] > matches[name]["run_number"] or (run["run_number"] == matches[name]["run_number"] and run.get("run_attempt", 1) > matches[name].get("run_attempt", 1)):
                matches[name] = run
    if set(matches) != REQUIRED or any(run.get("status") != "completed" or run.get("conclusion") != "success" for run in matches.values()):
        raise ValueError("Every required main check must pass for the exact commit")
    return matches["Backend CI" if component == "backend" else "Frontend CI"]["id"]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runs", required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--component", required=True)
    args = parser.parse_args()
    print(select(json.loads(Path(args.runs).read_text())["workflow_runs"], args.commit, args.component))

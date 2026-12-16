#!/usr/bin/env python3
"""Start the local alert-delivery rehearsal; publish no management ports."""
import argparse
import json
import shutil
from ops.common import ROOT, IMAGES, atomic_json, load_context, run, volume


def synchronize(directory):
    telemetry = directory / "telemetry"
    telemetry.mkdir(exist_ok=True)
    for name in ["backup", "retention", "restore"]:
        source = directory / ("last-" + name + ".json")
        if source.is_file():
            value = json.loads(source.read_text())
            atomic_json(telemetry / source.name, {"completedAt": value.get("completedAt", 0)})
    if not (telemetry / "costs.json").exists():
        atomic_json(telemetry / "costs.json", {"monthlyInr": None, "quotas": {}})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["start", "sync", "stop", "receipts"])
    parser.add_argument("--context", required=True)
    args = parser.parse_args()
    directory, info = load_context(args.context)
    synchronize(directory)
    env = directory / "compose.env"
    values = dict(line.split("=", 1) for line in env.read_text().splitlines())
    values.update(PROMETHEUS_IMAGE=IMAGES["prometheus"], ALERTMANAGER_IMAGE=IMAGES["alertmanager"], TOOLS_IMAGE=info["toolsImage"])
    env.write_text("".join(key + "=" + value + "\n" for key, value in values.items()), encoding="utf-8", newline="\n")
    command = ["docker", "compose", "--env-file", env, "-f", ROOT / "infra/compose.rehearsal.yml", "-f", ROOT / "infra/compose.monitoring.yml"]
    if args.command == "start":
        for suffix in ["metrics", "alerts", "alert-receipts", "probe-history"]:
            name = volume(info["project"], suffix)
            run(["docker", "volume", "create", "--label", "finance.rehearsal=" + info["project"], name])
            run(["docker", "run", "--rm", "--network", "none", "--user", "0", "--mount", f"type=volume,src={name},dst=/state", "--entrypoint", "chown", info["toolsImage"], "-R", "10001:10001", "/state"])
        run(command + ["--profile", "monitoring", "up", "-d", "--no-deps", "--force-recreate", "prometheus", "alertmanager", "collector", "probe"])
        print("Private metrics and local alert-receipt rehearsal started.")
    elif args.command == "stop":
        run(command + ["stop", "prometheus", "alertmanager", "collector", "probe"])
    elif args.command == "receipts":
        print(run(command + ["exec", "-T", "collector", "python3", "-c", "import urllib.request; print(urllib.request.urlopen('http://127.0.0.1:9094/receipts').read().decode())"]).decode())


if __name__ == "__main__":
    main()

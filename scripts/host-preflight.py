#!/usr/bin/env python3
"""Read-only Linux host prerequisites; never create or format a disk."""
import argparse
import json
import os
from pathlib import Path
import subprocess


def encrypted_ancestor(tree, device):
    device = os.path.realpath(device)
    def visit(node, encrypted=False):
        encrypted = encrypted or node.get("type") == "crypt"
        if os.path.realpath(node.get("path", "")) == device:
            return encrypted
        return any(visit(child, encrypted) for child in node.get("children", []))
    return any(visit(node) for node in tree.get("blockdevices", []))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data-root", required=True)
    parser.add_argument("--manifest-root", required=True)
    args = parser.parse_args()
    if os.name != "posix":
        raise SystemExit("This read-only host check requires the future Linux host. Docker Desktop does not prove host encryption.")
    tree = json.loads(subprocess.check_output(["lsblk", "--json", "--tree", "--paths", "--output", "PATH,TYPE"]))
    for value in [args.data_root, args.manifest_root]:
        if Path(value).is_symlink():
            raise SystemExit("Use explicit mounted data directories")
        path = Path(value).resolve(strict=True)
        if path == Path("/"):
            raise SystemExit("Use explicit mounted data directories")
        mounted = json.loads(subprocess.check_output(["findmnt", "--json", "--target", str(path), "--output", "SOURCE,TARGET"]))["filesystems"][0]
        if not encrypted_ancestor(tree, str(Path(mounted["source"]).resolve())):
            raise SystemExit("Encrypted device ancestry not proven; deployment remains closed")
    print("Encrypted mount ancestry verified. This does not prove off-host keys, manifest durability, reboot or hosted recovery.")


if __name__ == "__main__":
    main()

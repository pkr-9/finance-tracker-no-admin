#!/usr/bin/env python3
import argparse
import json
import sys
from ops.backup import backup, prune
from ops.common import ROOT

parser = argparse.ArgumentParser(description="Encrypted synthetic-container backup and strict 35-day retention")
parser.add_argument("command", choices=["backup", "prune"])
parser.add_argument("--context", required=True)
args = parser.parse_args()
try:
    print(json.dumps(backup(args.context) if args.command == "backup" else {"expiredSnapshots": prune(args.context)}))
except Exception as error:
    if hasattr(error, "diagnostic"):
        (ROOT / ".artifacts/m19-backup-error.log").write_bytes(error.diagnostic)
    print(str(error), file=sys.stderr)
    sys.exit(1)

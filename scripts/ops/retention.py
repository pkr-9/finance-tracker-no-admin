"""Retention based on wall-clock age, never the newest snapshot's timestamp."""
from datetime import datetime, timedelta, timezone
import re


def expired_snapshot_ids(snapshots, now=None, days=35):
    now = now or datetime.now(timezone.utc)
    if not now.tzinfo or not 1 <= days <= 35:
        raise ValueError("Explicit timezone and a retention ceiling of 35 days required")
    cutoff = now - timedelta(days=days)
    result = []
    for snapshot in snapshots:
        identifier = snapshot.get("id", "")
        if not re.fullmatch(r"[0-9a-f]{64}", identifier):
            raise ValueError("Invalid snapshot identity")
        created = datetime.fromisoformat(snapshot["time"].replace("Z", "+00:00"))
        if created.tzinfo is None or created > now + timedelta(minutes=5):
            raise ValueError("Invalid snapshot timestamp")
        if created <= cutoff:
            result.append(identifier)
    return result


def validate_snapshot_id(value):
    if not re.fullmatch(r"[0-9a-f]{64}", value):
        raise ValueError("Use a complete immutable snapshot ID")
    return value

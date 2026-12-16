"""Small bounded operations exporter/probe and local-only alert receipt sink."""
from datetime import datetime, timezone, timedelta
import http.client
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import shutil
import socket
import ssl
import threading
import time

MODE = os.getenv("MODE", "collector")
INTERVAL = int(os.getenv("INTERVAL_SECONDS", "10"))
if not 5 <= INTERVAL <= 300:
    raise ValueError("Invalid collection interval")
metrics = {}
lock = threading.Lock()
ALLOWED_ALERT = re.compile(r"[A-Za-z][A-Za-z0-9_]{0,80}\Z")


def load_json(path):
    try:
        return json.loads(Path(path).read_text())
    except (OSError, ValueError):
        return {}


def cost_metrics(value):
    # Missing real invoices/quotas must remain visible rather than look like zero.
    result = {"finance_budget_verified": 0}
    costs = value.get("monthlyInr")
    if isinstance(costs, dict) and set(costs) == {"server", "storage", "domain", "email", "monitoring", "ci", "contingency"} and all(type(v) in (int, float) and 0 <= v <= 1e7 for v in costs.values()):
        result.update(finance_budget_verified=1, finance_budget_forecast_ratio=sum(costs.values()) / 4000)
    for name in ["storage", "mail", "monitoring", "ci"]:
        quota = value.get("quotas", {}).get(name, {})
        used, limit = quota.get("forecast"), quota.get("limit")
        if type(used) in (int, float) and type(limit) in (int, float) and 0 <= used <= 1e12 and 0 < limit <= 1e12:
            result['finance_quota_forecast_ratio{provider="' + name + '"}'] = used / limit
    return result


def expire_logs(directory, now):
    # Fixed directory and filename allowlist; never traverse directories/symlinks.
    oldest = 0
    for path in Path(directory).glob("*"):
        if path.is_symlink() or not path.is_file() or not re.fullmatch(r"(?:application|caddy)(?:[.\-][A-Za-z0-9.\-]+)?\.log(?:\.gz)?", path.name):
            continue
        age = now - path.stat().st_mtime
        if age >= 30 * 86400:
            path.unlink()
        else:
            oldest = max(oldest, age)
    return oldest


def probe(host, path):
    context = ssl.create_default_context(cafile="/trust/ca.crt")
    connection = http.client.HTTPSConnection(host, 8443, context=context, timeout=5)
    connection._create_connection = lambda address, timeout, source_address=None: socket.create_connection(("proxy", 8443), timeout)
    started = time.monotonic()
    try:
        connection.request("GET", path)
        response = connection.getresponse()
        expires = ssl.cert_time_to_seconds(connection.sock.getpeercert()["notAfter"]) if connection.sock else 0
        response.read(65536)
        return int(response.status == 200), time.monotonic() - started, expires
    finally:
        connection.close()


def collect():
    now = time.time()
    values = {}
    if MODE == "probe":
        for name, host, path in [("frontend", "app.finance.test", "/"), ("api", "api.finance.test", "/api/v1/service-info")]:
            try:
                success, elapsed, expiry = probe(host, path)
            except (OSError, http.client.HTTPException, ValueError):
                success, elapsed, expiry = 0, 5, 0
            values.update({f'finance_probe_success{{service="{name}"}}': success,
                           f'finance_probe_seconds{{service="{name}"}}': elapsed,
                           f'finance_probe_certificate_expiry{{service="{name}"}}': expiry})
        record_day(values, now)
    else:
        for name in ["backup", "retention", "restore"]:
            state = load_json("/input/last-" + name + ".json")
            values["finance_" + name + "_last_success_seconds"] = state.get("completedAt", 0)
        values.update(cost_metrics(load_json("/input/costs.json")))
        try:
            values["finance_log_oldest_seconds"] = expire_logs("/logs", now)
            values["finance_log_cleanup_success"] = 1
        except OSError:
            values["finance_log_cleanup_success"] = 0
        usage = shutil.disk_usage("/logs")
        values["finance_data_disk_used_ratio"] = (usage.total - usage.free) / usage.total
    values["finance_operations_collected_seconds"] = now
    with lock:
        metrics.clear()
        metrics.update(values)


def record_day(values, now, directory="/state/daily"):
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    day = datetime.fromtimestamp(now, timezone.utc).date()
    destination = directory / (day.isoformat() + ".json")
    record = load_json(destination)
    elapsed = max(0, min(INTERVAL, now - record.get("lastObservedAt", now)))
    record["lastObservedAt"] = now
    record["sampledSeconds"] = record.get("sampledSeconds", 0) + elapsed
    for service in ["frontend", "api"]:
        counts = record.setdefault(service, {"checks": 0, "successfulChecks": 0})
        counts["checks"] += 1
        counts["successfulChecks"] += values[f'finance_probe_success{{service="{service}"}}']
    temporary = destination.with_suffix(".tmp")
    temporary.write_text(json.dumps(record))
    os.replace(temporary, destination)
    for path in directory.glob("????-??-??.json"):
        if not path.is_symlink() and datetime.strptime(path.stem, "%Y-%m-%d").date() <= day - timedelta(days=90):
            path.unlink()


def worker():
    while True:
        try:
            collect()
        except Exception:
            # No paths, request bodies, exception text or credentials in logs.
            with lock:
                metrics["finance_operations_collection_failed"] = 1
        time.sleep(INTERVAL)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, content, content_type="text/plain; charset=utf-8"):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(content)))
        self.end_headers()
        self.wfile.write(content)

    def do_GET(self):
        if self.path == "/metrics":
            with lock:
                body = "\n".join(f"{key} {value}" for key, value in sorted(metrics.items())) + "\n"
            self.reply(200, body.encode(), "text/plain; version=0.0.4; charset=utf-8")
        elif self.path == "/receipts" and MODE == "collector":
            self.reply(200, json.dumps(load_json("/state/alerts.json")).encode(), "application/json")
        else:
            self.reply(404, b"")

    def do_POST(self):
        if self.path != "/alerts" or MODE != "collector":
            return self.reply(404, b"")
        length = int(self.headers.get("Content-Length", "0"))
        if not 0 < length <= 65536:
            return self.reply(413, b"")
        try:
            payload = json.loads(self.rfile.read(length))
            entries = []
            for alert in payload["alerts"][:100]:
                name = alert.get("labels", {}).get("alertname", "")
                status = alert.get("status")
                if not ALLOWED_ALERT.fullmatch(name) or status not in ["firing", "resolved"]:
                    raise ValueError("Invalid receipt")
                entries.append({"name": name, "status": status, "receivedAt": time.time()})
            with lock:
                existing = load_json("/state/alerts.json").get("receipts", [])
                temporary = Path("/state/alerts.tmp")
                temporary.write_text(json.dumps({"receipts": (existing + entries)[-100:]}))
                os.replace(temporary, "/state/alerts.json")
        except (ValueError, KeyError, TypeError):
            return self.reply(400, b"")
        self.reply(200, b"accepted")


if __name__ == "__main__":
    threading.Thread(target=worker, daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0" if MODE == "probe" else "127.0.0.1", 9115 if MODE == "probe" else 9094), Handler).serve_forever()

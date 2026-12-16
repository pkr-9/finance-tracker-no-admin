#!/usr/bin/env python3
"""Verified local TLS, financial fixture, encrypted backup and deletion recovery fixture."""
import argparse
import http.cookiejar
import json
import re
import secrets
import socket
import ssl
import time
import urllib.error
import urllib.request
import uuid

from ops.backup import backup
from ops.common import ROOT, atomic_json, compose, load_context, run


def main(context):
    directory, info = load_context(context)
    if not (directory / "browser-ca.crt").is_file():
        raise ValueError("Run rehearsal.py trust first")
    original_resolver = socket.getaddrinfo
    socket.getaddrinfo = lambda host, *a, **k: original_resolver("127.0.0.1" if host in ["app.finance.test", "api.finance.test"] else host, *a, **k)
    ssl_context = ssl.create_default_context(cafile=str(directory / "browser-ca.crt"))
    cookies = http.cookiejar.CookieJar()
    client = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=ssl_context), urllib.request.HTTPCookieProcessor(cookies))
    base = "https://api.finance.test:8443/api/v1"
    origin = "https://app.finance.test:8443"

    def request(method, url, body=None, headers=None):
        req = urllib.request.Request(url, data=None if body is None else json.dumps(body).encode(), method=method, headers=headers or {})
        try:
            response = client.open(req, timeout=30)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read()
            return response.status, json.loads(raw) if raw and "json" in response.headers.get("Content-Type", "") else raw, response.headers

    def call(method, path, body=None):
        headers = {"Origin": origin}
        if method != "GET":
            headers.update({"X-CSRF-TOKEN": call("GET", "/auth/csrf")[1]["token"], "Idempotency-Key": str(uuid.uuid4()), "Content-Type": "application/json"})
        response = request(method, base + path, body, headers)
        if response[0] >= 400:
            raise RuntimeError(f"Synthetic API {method} {path} failed with HTTP {response[0]}")
        return response

    def wait_for(fn, seconds=240, interval=2):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            try:
                result = fn()
                if result:
                    return result
            except (ConnectionError, urllib.error.URLError, TimeoutError):
                pass
            time.sleep(interval)
        raise RuntimeError("Synthetic workflow timed out")

    wait_for(lambda: request("GET", base + "/service-info")[0] == 200)
    service = call("GET", "/service-info")[1]
    assert service["environment"] == "local"
    for path in ["/", "/sign-in", "/w/synthetic/transactions"]:
        response = request("GET", origin + path)
        assert response[0] == 200 and "no-cache" in response[2]["Cache-Control"]
        assert "script-src 'self'" in response[2]["Content-Security-Policy"]
    assert request("GET", origin + "/assets/missing.js")[0] == 404
    assert request("GET", origin + "/runtime-config.json")[2]["Cache-Control"] == "no-store"
    assert request("GET", "https://api.finance.test:8443/actuator/health")[0] == 404
    denied = request("OPTIONS", base + "/profile", headers={"Origin": "https://untrusted.example", "Access-Control-Request-Method": "GET"})
    assert "Access-Control-Allow-Origin" not in denied[2]
    allowed = request("OPTIONS", base + "/profile", headers={"Origin": origin, "Access-Control-Request-Method": "GET"})
    assert allowed[2]["Access-Control-Allow-Origin"] == origin and allowed[2]["Access-Control-Allow-Credentials"] == "true"
    assert request("POST", base + "/auth/login", {}, {"Origin": origin, "Content-Type": "application/json"})[0] == 403

    name = "m19_" + uuid.uuid4().hex[:12]
    email = name + "@example.invalid"
    password = secrets.token_urlsafe(24) + "7!"
    call("POST", "/auth/register", {"email": email, "username": name, "displayName": "Synthetic recovery fixture", "password": password, "adultAttested": True, "acceptedTermsVersion": service["termsVersion"], "acceptedPrivacyVersion": service["privacyVersion"]})
    api_id = compose(context, "ps", "-q", "api").decode().strip()

    def mail(path):
        return json.loads(run(["docker", "run", "--rm", "--network", "container:" + api_id, "--entrypoint", "python3", info["toolsImage"], "-c", "import urllib.request; print(urllib.request.urlopen('http://127.0.0.1:8025" + path + "').read().decode())"]))

    def verification():
        for item in mail("/api/v1/messages").get("messages", []):
            if any(to.get("Address") == email for to in item.get("To", [])):
                return re.search(r"#token=([A-Za-z0-9_-]{43})", mail("/api/v1/message/" + item["ID"])["Text"]).group(1)

    call("POST", "/auth/email-verification", {"token": wait_for(verification)})
    call("POST", "/auth/login", {"identifier": email, "password": password})
    session = next(cookie for cookie in cookies if cookie.name.startswith("__Host-"))
    assert session.secure and not session.domain_specified and session.path == "/" and session.has_nonstandard_attr("HttpOnly") and session.get_nonstandard_attr("SameSite") == "Lax"
    area = call("POST", "/workspaces", {"kind": "PERSONAL", "name": "Recovery fixture", "timezone": "Asia/Kolkata"})[1]
    prefix = "/workspaces/" + area["id"]
    account = call("POST", prefix + "/accounts", {"name": "Synthetic bank", "type": "BANK", "openingBalance": "5000.00", "openingDate": "2024-01-01"})[1]
    categories = call("GET", prefix + "/categories")[1]
    for kind, amount, title in [("INCOME", "20000.00", "Synthetic salary"), ("EXPENSE", "750.25", "Synthetic groceries")]:
        call("POST", prefix + "/transactions", {"type": kind, "accountId": account["id"], "categoryId": next(c["id"] for c in categories if c["applicableTo"] == kind), "date": "2024-02-01", "amount": amount, "title": title})
    assert call("GET", prefix + "/accounts/" + account["id"])[1]["position"] == "24249.75"
    snapshot = backup(context)
    receipt = secrets.token_urlsafe(32)
    call("POST", "/auth/reauthentication", {"password": password})
    call("POST", "/account-deletion-requests", {"receiptToken": receipt, "acknowledgedSharedRetention": True, "acknowledgedBackupRetention": True, "acknowledgedSoleOwnerClosure": True})
    assert request("GET", base + "/profile", headers={"Origin": origin})[0] == 401
    print("TLS, headers, cookie/CORS/CSRF, exact financial balance and encrypted backup passed. Waiting for the real deletion drain window.", flush=True)
    wait_for(lambda: call("POST", "/account-deletion-status", {"receiptToken": receipt})[1]["state"] == "COMPLETED", 450, 8)
    atomic_json(directory / "smoke.json", {"tlsVerified": True, "headers": True, "corsAndCsrf": True, "secureHostCookie": True, "financialPosition": "24249.75", "snapshotId": snapshot["snapshotId"], "deletionCompletedAfterBackup": True})
    print("Deletion completed after the encrypted backup. Ready for the isolated restore drill.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--context", required=True)
    args = parser.parse_args()
    main(args.context)

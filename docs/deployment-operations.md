# Deployment, monitoring and recovery

For a single Ubuntu VPS use the [production operations guide](ubuntu-vps-deployment.md#support-alerts-and-independent-recovery). Its dedicated script, host timers and private support CLI are separate from the local rehearsal tools below. External recovery, alert delivery and provider capacity still require host evidence.

Status: M19 local container implementation and acceptance complete, 10 December 2026. Hosted qualification remains deferred by the owner. See [verification](m19-verification.md) for evidence and open launch gates. These instructions do not authorize deployment or purchases.

## Scope and environment boundaries

The owner has a domain, server and Cloudflare account and explicitly requested **local containers only for now**. All executed workflows use synthetic data, independently generated credentials and project names under `.local/finance-m19-*`. No hosted environment, DNS entry, provider credential or real financial record has been changed.

The local environment models production boundaries: separate static frontend and API images, HTTPS subdomains, PostgreSQL with verified TLS and separate roles, private management endpoints, mounted secrets, independent deletion records, encrypted backups and delivered alerts. A second Docker volume is **not** an off-host backup. Docker Desktop does not prove Linux host disk encryption, recovery after physical host loss, public certificate renewal, provider quotas or a ₹4,000 actual bill.

## Entry points and ownership

| Area | Files | Operating contract |
| --- | --- | --- |
| Local topology | `infra/compose.rehearsal.yml`, `scripts/rehearsal.py` | Generates isolated credentials/volumes; only `127.0.0.1:8443` is published |
| Production preparation | `infra/compose.prod.yml`, `infra/production.env.example`, `scripts/host-preflight.py` | Required values intentionally empty; [registration defaults to closed](ubuntu-vps-deployment.md#enable-or-disable-user-registration); no automatic disk formatting |
| Runtime images | Both projects' `Dockerfile.release` | Consume already verified JAR/static artifacts; no dependency installation in application runtime images |
| Release provenance | `scripts/release-artifact.py`, `scripts/select-release-run.py`, `.github/workflows/release-image.yml` | Complete file hashes, exact commit, all required successful main checks, image scan and SBOM before manual registry promotion |
| Local activation | `scripts/activate-local.py` | Independent frontend/API activation; same-schema restriction; healthy rollback image; no database downgrade |
| Database privileges | Backend `src/main/resources/db/operations/` | Shared tested source of role/bootstrap and runtime grants |
| Backup and expiry | `scripts/backup-db.py`, `scripts/ops/backup.py` | Consistent exported SQL snapshot; encrypted restic repository; absolute 35-day expiry |
| Restore | `scripts/restore-drill.py` | New destination only; checksum and financial controls; current independent suppression before readiness |
| Observability | `infra/monitoring/`, `infra/compose.monitoring.yml`, `scripts/monitor-local.py` | Private Prometheus/Alertmanager, separate TLS probe, bounded local alert receipts, dashboard and future Alloy configuration |

The project owner is the operator. Real email/monitoring destination, invoice facts, second recovery location and operator MFA/recovery verification remain hosted qualification inputs. The local alert receiver records delivery to a container, not delivery to the owner’s phone or mailbox.

## Local rehearsal

Use the pinned project Node/Java/Maven versions and Docker with Linux containers. Run from the repository root. Commands below use a shell variable named `context`; replace it with the generated absolute path when switching shells.

1. Run backend `verify`, frontend `verify` and browser tests. Preserve their artifacts and results. A successful image build is not proof of those tests.
2. Run `python scripts/rehearsal.py init`. Record the generated context directory. This creates a new environment and never resets an existing database.
3. Configure the frontend artifact:

   ```text
   node finance-tracker-react/scripts/configure-runtime.mjs --api-url https://api.finance.test:8443/api/v1 --environment staging --out finance-tracker-react/dist
   ```

4. Build and start using the generated context:

   ```text
   python scripts/rehearsal.py build --context <context> --jar <verified-jar> --frontend finance-tracker-react/dist
   python scripts/rehearsal.py start --context <context>
   python scripts/rehearsal.py trust --context <context>
   python scripts/rehearsal-smoke.py --context <context>
   ```

The smoke test uses its own DNS resolution and trusts only the generated local CA. It does not edit the OS hosts file or install a CA. The browser script uses Chromium host rules and a context-specific local-CA exception; the Python HTTPS check separately verifies the actual certificate chain and hostname.

The smoke workflow registers/verifies a fictional adult, logs in, creates a personal area, posts exact income/expense values, backs up, requests account deletion and waits through the real five-minute drain window. It leaves a pre-deletion encrypted snapshot for the recovery drill. A failed attempt may leave an unrelated pending synthetic identity; recovery checks must distinguish this from restoration of the deleted identity.

To stop: `python scripts/rehearsal.py stop --context <context>`. Stop monitoring separately with `python scripts/monitor-local.py stop --context <context>`. Volumes, keys and backups are preserved. Never run an indiscriminate Docker prune or delete another project’s volumes.

Local mocks and private monitoring share the API network namespace. When replacing the API, recreate those dependent containers so they attach to its new namespace. The activation helper does this. Raw `docker restart` is not the release procedure.

## Delivery and browser boundaries

The static artifact contains public configuration only: API base URL, frontend version and environment label. Its approved-origin metadata, CSP and API CORS must agree. Production uses same-site HTTPS subdomains even when frontend and backend are hosted by different providers; an arbitrary unrelated frontend origin is not supported by the cookie policy.

Static HTML is revalidated, runtime JSON is `no-store`, and successful hashed assets are immutable. Missing assets/configuration must return an error, never the application HTML. Pages receives explicit known-route rewrites plus a root `404.html`; the optional Nginx container supplies its own routing and the same security headers. Generated deployment files are not public application routes. Source maps are excluded from release packaging.

Local candidate builds retain the previous two build asset sets to protect open tabs loading lazy chunks. Each build records its own asset inventory so inherited assets do not accumulate indefinitely; older local contexts without inventories age out after that compatibility window. Keep the active and previous published releases in the promotion window rather than building a long chain of unused candidates. A Pages deployment must retain the equivalent published-release window. Do not publish previous HTML or configuration alongside the new entry point. Backend changes must remain compatible with the current and preceding frontend release.

Host-only secure session cookies remain HttpOnly, SameSite=Lax and path `/`; production cannot disable secure cookies. Requests require exact origins and CSRF protection. Caddy exposes only `/api/v1/*` on the API host, limits request bodies, sets timeouts and strips untrusted forwarding headers. Health and Prometheus endpoints remain on API loopback port 9090.

## Database, keys and encrypted host preparation

The schema owner cannot log in. The migration login explicitly assumes that owner; it is mounted only into a one-shot migration container. The API login has necessary DML privileges, no schema DDL or owner membership and no Flyway-history writes. The backup login has read-only access. Runtime and migration connections verify the PostgreSQL certificate and its `postgres` hostname. The API receives the database CA certificate without the private server/CA keys.

Runtime, migration, database administration and restic credentials occupy distinct restricted mounts. Object, support, deletion and HMAC keys are independent. Never paste their values into documentation, workflow inputs, command arguments or logs. Preserve every key version still referenced by retained ciphertext. Restore source encryption keys without replacing the destination database login.

The production host needs an encrypted data mount and an independently recoverable deletion-manifest location. Run the read-only `host-preflight.py` on the actual Linux host to check encrypted device ancestry. It cannot prove recovery access or off-host durability. Do not format a disk based on an example path. Prepare and review these steps on the actual host before launch:

1. Record the precise data device and existing contents; take an approved preservation snapshot when appropriate.
2. Establish LUKS encryption/unlock and restrictive ownership with verified recovery material held separately from the host.
3. Initialize PostgreSQL with SCRAM, the committed role SQL and a certificate issued for its private hostname; remove bootstrap SQL containing passwords immediately.
4. Set the API/migration/backup mounts separately; mount the latest independent deletion manifest before any restored API can become ready.
5. Apply host firewall/SSH policy and the reviewed journal retention drop-in. Do not open SQL, management, mock-provider or monitoring ports publicly.
6. Reboot and prove that writes remain unavailable until the encrypted mount and current suppression manifest are available. Test the documented unlock/recovery process without the original host.

These host actions have not been executed. Production Compose is preparation, not an attestation that host prerequisites are satisfied.

## Backup, expiry and restore

Local commands:

```text
python scripts/backup-db.py backup --context <context>
python scripts/backup-db.py prune --context <context>
python scripts/restore-drill.py --context <context> --snapshot <full-64-character-snapshot-id>
```

Backup holds one exported REPEATABLE READ snapshot while both financial control totals and the custom PostgreSQL dump are read. Dump and restore streams are bounded rather than loaded wholesale into process memory. The backup manifest records the artifact identity, schema, checksum and control totals. Restic encrypts the repository, and success is recorded only after an integrity check. Plain staging files are removed on success or failure from the validated generated leaf directory. Backup and prune share an exclusive operation lock.

Expiry uses the current clock and complete snapshot IDs. Every snapshot at or beyond 35 days expires even when it is the newest remaining snapshot. Prune runs even if a previous forget succeeded before interruption, followed by a repository check. Never attach a blanket object-age rule to the deduplicated backup bucket: recent snapshots may reference older chunks. Follow the [restic forget/prune model](https://restic.readthedocs.io/en/stable/060_forget.html).

Before the local restore drill, stop the source API so the latest independent manifest is stable. The drill generates a fresh database and credentials, decrypts and checks the chosen dump, restores as the restricted schema owner and compares pre-reconciliation financial totals exactly. It then copies the **current** deletion manifest and original encryption keys independently of the old database snapshot. Only the restored application’s recovery fence can release readiness. The [V21 access epoch](ubuntu-vps-deployment.md#restarts-and-restores) separates normal restarts from database recovery. The backup excludes the marker row and the restore drill clears it on the recovered destination. On that first startup the API revokes all historical sessions, links, invitations and stale deliveries. Always clear the marker manually before starting a physical or manually restored copy. Expected deletion/expiry changes explain differences in post-reconciliation totals; an unexplained difference is a failure.

The local repository demonstrates encryption and recoverability within Docker. Before hosted acceptance, adapt and test the repository transport against a private off-host bucket using separate write/read recovery credentials, schedule backups every 12 hours and prune daily, retrieve keys without the original server, and repeat the drill from that off-host copy. Remote transport, scheduling, manifest replication and host-loss recovery must not be assumed from this rehearsal. Targets remain RPO ≤24 hours and RTO ≤8 hours; measured local drill time is not a promised hosted RTO.

Temporary import/export bytes need not survive recovery because they expire within 24 hours. Their metadata/access must still be reconciled before readiness. Do not roll the independent deletion manifest back with the database.

## Metrics, alerts, logs and costs

Start monitoring after copying the local CA:

```text
python scripts/monitor-local.py start --context <context>
python scripts/monitor-local.py sync --context <context>
python scripts/monitor-local.py receipts --context <context>
```

The sync step exposes only operating timestamps and public cost inputs to the collector, never database dumps, secret directories or deletion manifests. Prometheus scrapes private API metrics, the operations collector and a separate HTTPS probe container. Alertmanager forwards to a bounded local receiver that stores only alert name, firing/resolved state and receipt time. A real failure test requires an actual received firing alert and a later resolution, not merely a valid rule file.

Rules cover availability, missing telemetry, HTTP errors/latency, JVM/pool pressure, job backlog, import duration, backup age, retention, privacy deadlines and budget/quota thresholds. HTTP metrics use route templates; job types come from registered handlers. Never introduce user/workspace IDs, emails, raw URLs, descriptions or amounts as metric labels. The dashboard can be imported into Grafana. The Alloy configuration is a prepared private remote-write adapter with file-mounted credentials, not an active cloud integration. See [Alloy remote-write configuration](https://grafana.com/docs/alloy/latest/reference/components/prometheus/prometheus.remote_write/).

Prometheus raw retention has both a 90-day maximum and a 512 MB size bound, so capacity can shorten raw history. The probe separately maintains daily non-identifying availability/check-coverage summaries for at most 90 days. Sampling gaps are recorded as missing coverage rather than claimed uptime. The local probe checks endpoints; a hosted authenticated read/save journey and an outside-host probe location still require qualification.

Application/Caddy file cleanup uses a fixed directory and filename allowlist, refuses symlinks and removes files at 30 days even when the application is stopped. The future host journal has a separate 30-day retention drop-in. Docker’s bounded local log driver in the synthetic rehearsal does not establish production time-based log retention.

Cost inputs default to unknown and generate an alert. Populate `telemetry/costs.json` with verified monthly INR values for server, storage, domain, email, monitoring, CI and contingency, plus forecast/limit pairs for storage, mail, monitoring and CI quotas. Thresholds are 70% and 90%. The ₹4,000 envelope is a cap, not a vendor quote. No existing server price, tax, region, exchange rate or paid allowance is inferred. Procurement checks remain in the [operating contract](07-delivery-and-operations.md#2-selected-launch-services-and-cost-envelope).

## Release, rollback and final hosted qualification

**Hosted releases are paused.** Follow the [source-only policy](development.md#source-only-pushes). Keep existing deployment and rollback resources intact. Do not start promotion or substitute an unverified local image.

When authorized and enabled, successful CI produces separately hashed backend/frontend release artifacts. The manual image-promotion workflow accepts a full main commit, requires successful Backend, Frontend, Contracts/documentation, Security and Operations checks for that exact commit, downloads its artifact, verifies the complete inventory, builds a runtime image and scans it before publishing a digest and SBOM. Failed or unavailable security scans block promotion. Configure the protected `release` environment before use. No release workflow has been executed as part of this local-only task.

Local activation accepts a recorded candidate release, acquires a deployment lock, backs up before API changes and checks health. Frontend activation is independent. API automatic rollback is limited to identical migration inventories; schema changes require explicit migration review and a compatibility rehearsal. A failed candidate restores its preceding image/configuration without downgrading or overwriting the database. Never use a database restore as an automatic rollback for an ordinary application release.

API replacement recreates its local providers and monitoring namespace attachments, initializing newly introduced monitoring volumes first. If the previous image also fails health checks, the activation record reports a failed rollback. If application recovery succeeds but monitoring recovery fails, it records that distinction and exits with an error; repair monitoring before another activation.

Before public launch, record and verify: real-domain TLS/cookie/CORS and Pages headers; server encryption/reboot/unlock; off-host manifest and key recovery; remote encrypted backups and scheduled expiry; external alert recipient and synthetic journey; actual provider costs/quotas; release registry and protected environment; and current image scans plus load/launch gates owned by M21/M22. User-requested deferral of hosted work does not count as execution of these checks.

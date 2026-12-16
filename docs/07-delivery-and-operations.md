# 7. Delivery, deployment, and operations

Status: Target operating contract. Scripts, manifests, pipelines, cloud accounts, and deployments described here must be implemented and tested. This documentation does not purchase services, provision a server, or demonstrate measured capacity.

Implementation checkpoint, 10 December 2026: M19 has qualified the [local container operating procedures](deployment-operations.md) under the owner's local-only direction. Hosted requirements in this chapter remain binding before launch, including off-host backup transport/scheduling and independent manifest replication, which the local volume rehearsal does not implement.

## 1. Environments and independent delivery

| Environment | Purpose | Data and topology |
| --- | --- | --- |
| Local | Feature development and debugging | React/Vite, local Spring Boot, Docker PostgreSQL, local email/object-storage substitutes; synthetic data only |
| CI | Deterministic automated verification | Ephemeral test containers/services, contract/build checks, browser tests; no production credentials |
| Staging | Integration, migration, security, recovery, and performance rehearsal | Temporary production-like environment with separate database/storage/domain/secrets; synthetic/anonymized fixture data only |
| Production | Controlled public launch | Cloudflare Pages frontend, Caddy + Spring Boot + PostgreSQL on one Singapore VPS, encrypted off-host storage, transactional email and monitoring |

Staging is temporary within the operating envelope; there is no unbudgeted always-on duplicate production host. Run expensive performance/recovery rehearsals before launch and on significant changes, measure their cost, and destroy only disposable synthetic infrastructure after evidence is saved. Tests must never reset or reseed production.

Frontend and backend have independent pipeline paths, artifacts, version numbers, and rollback controls. Frontend requires a compatible API contract and public runtime configuration; backend requires no frontend build. Both are reachable through owned same-site HTTPS subdomains. Arbitrary unrelated provider origins are not a supported production authentication topology for the cookie design.

## 2. Selected launch services and cost envelope

The selected service roles are Cloudflare Pages for static assets/DNS, Hetzner Cloud Singapore for the backend/database host, Cloudflare R2 private storage for encrypted backups/temporary objects, Resend for email, Grafana Cloud within a free/limited quota for metrics and external checks, and GitHub Actions/GHCR for builds/images. The server starts with **at least 2 vCPU and 4 GiB RAM**, subject to the workload test. This is a sizing hypothesis, not a guarantee that the smallest offering meets every target.

| Cost bucket | Monthly planning allocation in INR |
| --- | ---: |
| VPS, required data storage, and normal network use, including taxes | 2,200 |
| Off-host backup/temporary storage and request/transfer allowance | 300 |
| Domain renewal averaged monthly, including taxes | 150 |
| Static hosting, CI registry, email, monitoring within verified free quotas | 0 |
| Contingency for exchange-rate/tax/quota variation and temporary staging | 1,350 |
| **Total operating envelope** | **4,000** |

These are allocation caps, **not vendor quotations**. Before provisioning, record the actual selected SKU, region, tax treatment, exchange rate/card fees, storage capacity, egress policy, provider quotas, and renewal charges. If the required encrypted-volume setup and measured host size do not fit this envelope, hold public registration until a documented cost/capacity adjustment is agreed. Do not remove backups or access controls to fit a quote. No spending commitment is made by this design.

Official pages to recheck at procurement: [Hetzner Cloud offerings](https://www.hetzner.com/cloud), [Cloudflare Pages limits](https://developers.cloudflare.com/pages/platform/limits/), [R2 pricing](https://developers.cloudflare.com/r2/pricing/), [Resend pricing](https://resend.com/pricing), [Grafana Cloud pricing](https://grafana.com/pricing/), and [GitHub Actions billing](https://docs.github.com/en/billing/concepts/product-billing/github-actions). Free quotas are operating constraints, not permanent guarantees. Alert at 70% and 90% of each relevant quota and of the ₹4,000 forecast; stop optional work before an automatic paid upgrade/overage where provider controls permit.

Bank APIs, SMS, AI services, paid analytics, managed Kubernetes, and an always-on staging cluster are not part of the first-release bill. Domain ownership, off-host recovery, and transactional recovery email are required operating capabilities.

## 3. Local setup contract

Required tools: Node.js 24 LTS, npm as pinned by the project, Java 21, committed Maven wrapper, Docker Engine/Compose v2 (Docker Desktop with Linux containers on Windows), and Git. Exact supported patches are recorded in the implementation lockfiles/toolchain files. M02 implements local PostgreSQL, Mailpit and S3Mock startup; the [platform handoff](platform.md) contains the current executable commands and secret-file contract.

From the repository root in PowerShell:

```powershell
./infra/init-local.ps1
docker compose -f infra/compose.dev.yml up -d --wait
```

The initializer creates ignored local-only key files under `.local/secrets/` and preserves existing keys. Mailpit captures email locally; Adobe S3Mock provides a local S3 test endpoint. Neither is exposed as a production service. Development containers bind host ports to loopback. Synthetic integration fixtures load only inside disposable Testcontainers databases.

In the backend directory:

```powershell
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=local'
```

In a separate terminal in the frontend directory:

```powershell
npm ci
npm run dev
```

The Vite dev proxy sends `/api` to the configured local backend. Development uses a distinct local cookie name, local CORS configuration, and no production email/storage keys. Integration tests create their own PostgreSQL via Testcontainers; an unavailable Docker daemon is a setup failure, not permission to silently skip those tests.

Expected frontend scripts: `lint`, `typecheck`, `test:unit`, `build`, `test:e2e`, and `check:bundle`. Expected backend verification: unit, Spring Security, repository/Testcontainers, API contract, ArchUnit, migration, and coverage checks under `mvnw verify`. Root scripts validate docs/contracts and orchestrate integration tests. These are implementation deliverables, not scripts created in the documentation task.

## 4. Configuration and secret inventory

No production hostname is hardcoded in React or Spring source. Validate mandatory configuration at startup and fail fast on missing/insecure values. Each environment has distinct credentials, origins, object prefixes, email sender, and database. Secrets are mounted as restricted files; environment variables point to paths where practical.

| Setting/group | Example name | Visibility and validation |
| --- | --- | --- |
| Frontend API origin | `apiBaseUrl` in runtime-config.json | Public; HTTPS and approved origin in production |
| Frontend release | `frontendVersion`, `environmentLabel` | Public; generated from immutable build metadata |
| Profile / app mode | `SPRING_PROFILES_ACTIVE`, `APP_MODE` | Nonsecret; prod profile rejects local defaults; mode web/migrate/worker tooling |
| Browser origin | `APP_FRONTEND_ORIGIN` | Exact HTTPS frontend origin, no wildcard |
| Canonical API URL | `APP_API_PUBLIC_URL` | HTTPS; used for safe generated links |
| Database location | `SPRING_DATASOURCE_URL` | Private JDBC URL with verified TLS in production |
| Runtime DB credentials | Config-tree files `spring.datasource.username/password` | Secret; least-privilege runtime role |
| Migration credentials | Separate files for one-shot migration job | Secret; never mounted into normal API process |
| DB certificate trust | `DB_CA_FILE` / client trust configuration | Trusted CA material, correct private hostname; no trust-all |
| Session policy | `APP_SESSION_IDLE_MINUTES=30`, `APP_SESSION_ABSOLUTE_DAYS=7` | Enforced server policy; prod startup checks agreed bounds |
| Private object storage | `APP_STORAGE_ENDPOINT`, `APP_STORAGE_BUCKET`, region | Private bucket/prefix; TLS; separate temp/backup access |
| Object credentials/key | `APP_STORAGE_CREDENTIALS_FILE`, `APP_OBJECT_KEY_FILE` | Secret; versioned encryption key, no reuse as session/password secret |
| Email | `APP_MAIL_FROM`, `APP_MAIL_API_KEY_FILE` | Verified sender domain; provider key secret |
| Email adapter | `APP_MAIL_TRANSPORT`, local SMTP host/port | `resend` in production; `smtp` to Mailpit locally; local mode cannot relay to real recipients |
| Email/usage quotas | `APP_MAIL_DAILY_CAP`, `APP_OPTIONAL_MAIL_DAILY_CAP`, registration/capacity limits | Must not exceed provider/product limits; configuration change audited |
| Log/rate pseudonymization | `APP_LOG_HMAC_KEY_FILE` | Secret; independent of password/encryption keys |
| Backup repository | `RESTIC_REPOSITORY`, `RESTIC_PASSWORD_FILE`, storage credentials | Secret repository access and decryption; off-host recovery copy required |
| Monitoring output | Alloy destination and write credential files | Secret write scope; aggregate labels only |
| Build metadata | backend version, commit, contract revision | Safe health/version metadata; no environment dump |

Use Spring config-tree imports or an equivalent audited secret-file adapter. Do not paste passwords into process arguments, Dockerfiles, Compose YAML, pipeline logs, `.env.example`, screenshots, or Markdown. Keep an inventory of owner, scope, creation/rotation date, and recovery location. Rotate on suspected exposure and during planned maintenance; test decrypting existing retained backups after key changes.

## 5. Container and host layout

Production Compose services: `proxy`, `api`, `postgres`, `alloy`, plus on-demand `migrate`, `backup`, and `restore-check` tools. Heavy background jobs initially run inside the API with bounded concurrency; they are durable in PostgreSQL. Separating workers later must use the same lease/idempotency rules.

Networks: proxy-to-api, API-to-database, and private management access. PostgreSQL has no public host port. The API's application port is reachable only from the proxy; Actuator management port only from Alloy/local diagnostic access. Public liveness returns a minimal result, not database credentials or component detail.

Persistent volumes contain PostgreSQL data, Caddy certificate state, and restricted staging data. Financial database/backup staging uses the encrypted data volume. Configure container log rotation by size and count as well as the 30-day retention ceiling. Set `restart: unless-stopped`, health checks, startup dependencies, graceful termination, and disk-space alerts. Health checks must verify readiness, not merely that a process exists.

Initial 4 GiB host memory allocation hypothesis: PostgreSQL about 1 GiB, API about 1.5 GiB container limit with JVM heap around 768 MiB, proxy/agent under 256 MiB combined, and remaining space for OS/page cache/maintenance headroom. Do not reserve all RAM as JVM heap. Tune using load and backup tests. Start Hikari at maximum 10 connections, minimum idle 2; cap heavy jobs so they cannot consume the whole pool. PostgreSQL connection limits leave room for migration, backup, and operations. Set bounded statement/lock timeouts for interactive queries; export/backup tools have separate limits.

Backend image: multi-stage Java 21 build/runtime, Maven dependency cache in CI, non-root runtime user, pinned base digest, only application artifact/certificates/runtime files. Frontend is a static artifact deployed to Pages; an optional multistage frontend Dockerfile serves it with a lightweight web server for local/staging parity, not a mandatory production container. Both build contexts exclude `.git`, secrets, node_modules, target outputs from unrelated stages, test data, and financial files.

Provision Caddy with automatic certificate issuance/renewal and a valid DNS record; [Caddy's HTTPS documentation](https://caddyserver.com/docs/automatic-https) describes its certificate management. Validate DNS, sender-domain SPF/DKIM/DMARC settings, database certificates, firewall rules, and browser cookie/CORS behavior using the real staging domains before public access.

## 6. CI and release workflow

| Pipeline | Required jobs and artifacts |
| --- | --- |
| Frontend CI | `npm ci`; lint/typecheck; behavior tests; production build; compressed chunk report; accessibility and browser critical paths; immutable static artifact and private source maps |
| Backend CI | Maven verify; Testcontainers; migrations on empty and legacy fixtures; contract/security/concurrency tests; JaCoCo/ArchUnit; executable artifact and scanned container image |
| Contract CI | Generate OpenAPI; compare breaking changes; regenerate TypeScript definitions; compile frontend consumers against current/prior supported contract fixtures |
| Security CI | Secret scan, dependency audit, image scan, SBOM and vulnerability triage; scheduled checks and pull-request checks; no real secrets in fork builds |
| Integration release | Production-like configuration, manual/CSV flows for all segments, cross-user isolation, migration rehearsal, monitoring/backup checks; evidence artifact |
| Documentation | Relative links, operation IDs, requirement coverage, examples/config names, and changed decision history |

Pin CI actions by reviewed commit SHA, give jobs least permissions, and use protected production environments. Build once and promote the exact artifact/digest. A release record captures commit, image/static artifact digest, contract revision, schema migration versions, test evidence, configuration revision, and rollback target. Do not rebuild with different dependency resolution on the production host.

### Backend deployment sequence

1. Verify CI gates, latest restorable backup, free disk/memory, release compatibility, and migration review. Pause new heavy jobs and finish/checkpoint active work.
2. Pull the immutable image. Run a one-shot migration command using the migrator role and the **same release's** Flyway files. Normal API startup uses Hibernate `validate` and does not possess DDL credentials.
3. Apply only backward-compatible expansion migrations in routine deployment. Existing API remains schema-compatible until the new release is healthy. A one-host restart can still cause brief downtime; measure it in availability.
4. Start the new API, check readiness, schema version, session/cookie behavior, and synthetic financial smoke flow. Resume jobs only after checks pass.
5. Record release time, artifact, metrics, and result. If readiness fails, restore the previous compatible image/configuration. Do not automatically run down-migrations or restore an old database over new transactions.

Target operator entry point: `scripts/release-backend.sh <image-digest>`. It must implement the above checks, acquire a deployment lock, fail on any migration error, and provide a safe rollback instruction. It must not embed credentials or run arbitrary destructive shell strings.

### Frontend deployment sequence

Deploy the reviewed static artifact to a preview site with synthetic backend data, check routes/headers/asset budgets, then promote to the production Pages project. Configure SPA route fallback without rewriting `/runtime-config.json` or missing asset requests into HTML. Serve hashed assets with immutable caching and HTML/runtime config with revalidation/no-cache. Keep previous hashed assets available through the compatibility window so open tabs do not break after a deployment.

Backend changes precede frontend use of new optional fields/endpoints. Maintain compatibility with the current and immediately preceding frontend release. A breaking contract uses `/api/v2` or a separately reviewed transition, never a surprise removal. Frontend rollback restores the previous static artifact and matching runtime configuration independently of backend deployment.

## 7. Monitoring, performance, and alerts

Actuator exposes minimal liveness/readiness and private metrics. See [Spring Boot's monitoring controls](https://docs.spring.io/spring-boot/reference/actuator/monitoring.html). Readiness includes required database connectivity/schema readiness; liveness must not kill/restart the process merely because a remote mail provider is temporarily unavailable. Use Micrometer histograms and bounded labels, and ship aggregate metrics through Alloy within the monitoring quota.

Measure HTTP rate/error/latency by route template and status, JVM heap/GC, connection-pool wait/usage, PostgreSQL connections/query latency/locks, host disk/memory/CPU, queue depth/oldest age, import validation/commit duration and outcomes, email backlog/quota, backup age/size/restore verification, deletion deadline lag, and external availability. Never label metrics by user/workspace/event ID, email, raw URL, or transaction title.

| Signal | Initial alert and response |
| --- | --- |
| External service unavailable | Two consecutive one-minute checks fail; verify from another location, then inspect proxy/API/DB |
| API server errors | More than 2% 5xx over five minutes with at least 20 requests; also alert on repeated errors at low traffic |
| Routine API latency | p95 above one second for ten minutes at sufficient samples; investigate before full-user three-second target is breached |
| Interactive pool saturation | More than 80% active/waiting connections for five minutes; inspect slow queries/worker load |
| Host memory / disk | Sustained memory above 85%; disk warning at 70%, critical at 85%; pause heavy jobs before disk exhaustion |
| Job backlog | Oldest ready job above five minutes; any exhausted critical job; check lease/retry/provider state |
| Maximum CSV preview | Any supported 2,000-row preview exceeds 60 seconds under the agreed load; capture request/job IDs and investigate |
| Backup freshness | Warning at 18 hours since last verified successful backup, critical at 24 hours |
| Retention deadlines | Warning with 24 hours left for private purge; immediate alert for missed temporary-object/log/backup expiry |
| Authentication abuse | Sustained rate-limit/failed-login spikes; verify abuse without logging credentials |
| Budget/provider quota | 70% and 90% monthly forecast/quota; reduce optional activity and review capacity before overrun |
| TLS certificate expiry | Warn at 14 days remaining; verify automatic renewal/network/DNS |

Availability target is 99.5% per calendar month, including maintenance. In a 30-day month this permits about 216 minutes of unavailability. Measure the frontend shell and authenticated synthetic read/save critical journey from outside the VPS at least every five minutes, plus one-minute endpoint checks. Synthetic writes use a dedicated fictional account and idempotent cleanup/void flow, not real user records. Report measurement coverage and probe outages honestly. Small traffic volumes make percentile estimates noisy; retain counts and supplement with controlled load tests.

Start with one combined browser probe location and one combined API probe so the frequency fits the verified monitoring execution allowance. Check a second location on alerts rather than silently doubling continuous executions. Grafana's free raw-metric retention may be shorter than a calendar month; export daily aggregate availability/error counts and coverage to a private non-identifying report retained up to 90 days, so a monthly availability calculation is reproducible without buying longer raw retention.

Frontend monitoring includes CI compressed bundle/chunk reports and laboratory route performance plus aggregate real-user timing only if implemented with the published privacy notice. Do not add third-party behavioral/session-replay scripts. Use coarse route templates and timings without amounts, descriptions, query strings, or identifiers. Web-vital thresholds in [chapter 4](04-frontend-workflows.md) follow [web.dev's Core Web Vitals guidance](https://web.dev/articles/vitals).

## 8. Backup and restoration runbook

Schedule an encrypted off-host backup every 12 hours, exceeding the minimum daily requirement and leaving time to respond before the 24-hour RPO target is breached. Use a consistent PostgreSQL custom-format dump plus schema/version manifest, object/key-version inventory, configuration templates, and independent deletion-suppression manifest. Do not copy a live database directory as if it were a consistent backup. Persistent temporary CSV/export objects need not be backed up because they expire within 24 hours.

The backup job uses a restricted role/PGPASSFILE, checks process exit codes and available disk, encrypts before off-host transfer, verifies repository readability/integrity, records completion timestamp/size, and removes local staging promptly. Bash wrappers use strict error handling including pipeline failure checks; a successful upload of a failed/empty dump is not a successful backup. Keep at least one restorable snapshot for each day within the retention window, prune every snapshot older than 35 days, and verify prune/remote lifecycle outcomes. Logs contain no dump content or credentials.

Use restic snapshot forget/prune for backup expiry. Do not apply a blanket 35-day object-age deletion rule to a deduplicated restic repository: newer snapshots may reference older chunks. Temporary-file buckets can use direct object lifecycle expiry; backup repository cleanup must preserve referenced chunks and remove data no longer referenced by retained snapshots.

Target script entry points: `scripts/backup-db.sh` and `scripts/restore-drill.sh <snapshot-id>`. They require explicit destination environment checks and refuse to overwrite production during a drill. Retention policy must not preserve old snapshots indefinitely merely to satisfy a count-based keep rule.

Restore procedure:

1. Declare the incident, disable financial writes, record the last known good commit/time and likely recovery-point loss. Preserve the failed host for investigation where safe.
2. Provision/recover a clean host with the reviewed image/configuration and encrypted data volume. Obtain keys from the separate recovery location; verify access without relying on the lost host.
3. Restore the selected database snapshot into an isolated database. Check schema/application compatibility and restore consistency. Do not start notification/import workers yet.
4. Apply deletion tombstones, private purge/shared pseudonymization, temporary-data expiry, session/token revocation, and stale job reconciliation before exposing any records.
5. Validate row/count control totals, event/posting sums, household zero-sum obligations, invoice outstanding/allocation totals, and representative authorized reports. Compare backup manifest/checksums and financial invariants.
6. Run authenticated synthetic read/write/export checks, verify TLS/CORS/CSRF, and record the actual data-loss interval and elapsed restoration time. Target RPO ≤24 hours and RTO ≤8 hours from incident detection.
7. Reopen service, communicate the verified restoration point and any known missing interval, resume jobs carefully, and monitor. Record incident cause and corrective work.

Perform a full restore drill before launch and at least monthly thereafter, including retrieval of decryption keys and deletion suppression. Test a backup older than a completed account deletion at least once before launch. A green backup task is not evidence that restoration works.

## 9. Incident, maintenance, and growth procedures

For financial correctness or privacy incidents, stop the affected write/sharing path immediately, retain sanitized evidence, identify impacted commands, and use explained corrections rather than ad hoc SQL edits. For availability incidents, inspect proxy, readiness, database, disk, and recent releases in that order; do not restart repeatedly without preserving the cause. For email failure, preserve in-app notices and prioritize recovery; do not claim mail was delivered merely because it was queued.

The project owner monitors alerts and acknowledges routine support within two business days. There is no staffed 24/7 promise. Publish a service notice for material disruption and a plain-language incident summary when appropriate. Provider/host MFA and recovery access are part of operational readiness, not optional documentation.

Weekly: review failures, quota/cost forecast, dependency/security updates, storage growth, job/deletion lag, and backup verification. Monthly: restore drill, spend review, capacity trend, access/secret inventory, and one critical mobile user-flow check. Patch critical exploitable issues promptly with a tested release; record remediation dates rather than claiming every vulnerability has the same urgency.

Scale based on evidence: first improve slow SQL/indexes and request/job limits, then resize the host within an approved budget, then separate PostgreSQL and workers when resource isolation/recovery demands it. Shared JDBC sessions and durable jobs permit multiple API instances later, but they require cross-instance rate limits, migrations, locks, health checks, and load testing. Redis, a message broker, read replicas, partitioning, and microservices are not automatic next steps. More users are admitted only after the corresponding load/cost/backup gates pass and limits are updated transparently.

# Backend platform handoff (M02)

This is the implemented foundation for later modules. The [module register](module-status.md) records acceptance, and the [technical specification](technical-specification.md) remains the complete target design. M04 adds [identity and account security](identity.md), and M05 adds [workspace authorization](workspaces.md). M06 adds [financial accounts, categories and the ledger foundation](ledger.md). M07 adds [transactions and reconciliation](transactions.md); M08 adds [reports and dashboards](reports.md); M09 adds [monthly budgets](budgets.md); M10 adds [recurring plans](recurring.md). Legacy routes are denied by the active security chain; characterization fixtures remain for migration work. This is not a public-launch release.

## Local startup

Install the toolchain in [development](development.md) and start Docker with Linux containers. From the repository root in PowerShell:

```powershell
./infra/init-local.ps1
docker compose -f infra/compose.dev.yml up -d --wait
Set-Location finance-tracker-springboot
./mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=local'
```

The initializer generates keys in ignored `.local/secrets/`, preserves existing keys, and sets `APP_LOCAL_SECRETS_DIR` to its normalized absolute path in the current terminal. Run it in every new terminal used to start the local backend. It never prints secret values. On other operating systems create the same restricted files with cryptographically random keys and export that absolute directory path. Normalization is necessary: this Spring/Windows combination can load an empty configuration tree from a path containing `..`. Compose creates a dedicated local database/volumes and binds host ports to loopback. It does not connect to an existing remote database.

| Service | Local address |
| --- | --- |
| API | `http://localhost:8080/api/v1/service-info` |
| Readiness | `http://127.0.0.1:9090/actuator/health/readiness` |
| Prometheus | `http://127.0.0.1:9090/actuator/prometheus` |
| PostgreSQL | `127.0.0.1:54329`, database/user `finance_local` |
| Mailpit inbox | `http://127.0.0.1:8025`; SMTP port `1025` |
| Adobe S3Mock | `http://127.0.0.1:9099`; bucket `finance-local` |

Use `docker compose -f infra/compose.dev.yml stop` to stop local services while preserving volumes. Never reuse local keys or the explicitly synthetic database/storage credentials in production. Local SMTP is restricted to loopback and the example.invalid sender; Mailpit has no outbound relay configured.

## Schema and environment safety

Flyway migrations are [V1](../finance-tracker-springboot/src/main/resources/db/migration/V1__legacy_compatibility.sql), [V2](../finance-tracker-springboot/src/main/resources/db/migration/V2__platform.sql), and [V3](../finance-tracker-springboot/src/main/resources/db/migration/V3__private_objects.sql). V1 creates the four legacy tables **only in a fresh database** so the existing JPA entities can coexist during replacement. V2 owns receipts, outbox, jobs, rate windows and platform audit. V3 owns encrypted temporary-object metadata. Flyway rejects a populated schema without migration history; it never automatically baselines it. M20 must inventory and explicitly migrate any existing real installation.

M04's [V4 migration](../finance-tracker-springboot/src/main/resources/db/migration/V4__identity.sql) adds identity foreign keys for receipt/audit actors and private-object owners. M05's [V5 migration](../finance-tracker-springboot/src/main/resources/db/migration/V5__workspaces.sql) adds workspace receipt constraints and the [workspace authorization boundary](workspaces.md). M06 adds [V6](../finance-tracker-springboot/src/main/resources/db/migration/V6__ledger.sql) for immutable finance history, accounts/categories and capacity reservations. A platform UUID is never an authorization credential. Only owning feature code can supply an authorized actor, workspace or resource.

Common configuration uses Hibernate `validate`, disables Open Session in View and SQL/bind logging, and sets a 10-connection Hikari pool with a 3-second connection timeout and a 15-second PostgreSQL statement timeout. Commands time out after 30 seconds; queue/store metadata transactions after 5 seconds. Request JSON is bounded to 512 KiB and nesting depth 50. Production disables runtime Flyway and API explorers. Management binds `127.0.0.1:9090`; monitoring must reach that private namespace, not publish it to the internet.

[EnvironmentSafety](../finance-tracker-springboot/src/main/java/com/tracker/finance/config/EnvironmentSafety.java) rejects unsafe profiles, schema mutation, automatic baselining, public management binding, local providers in production, wildcard origins, unverified database TLS and invalid production registration values. The [registration switch](ubuntu-vps-deployment.md#enable-or-disable-user-registration) defaults to closed. Production requires an exact HTTPS frontend origin/API origin and an HTTPS R2 account endpoint. This is startup validation, not proof of provider-side bucket permissions, encrypted disks, certificate provisioning or a secure host; M19 verifies those controls.

Production web secrets are mounted through `/run/secrets/`. Required file names:

| File | Content and purpose |
| --- | --- |
| `spring.datasource.username`, `spring.datasource.password` | Least-privilege runtime DB credentials |
| `hmac.key` | Base64-encoded independent random 32-byte key; domain-separated rate and cursor HMACs |
| `object-keys.properties` | `active=v1` plus `v1=<base64 32-byte AES key>`; retain prior version entries until retained objects expire |
| `storage.properties` | `accessKey` and `secretKey` for the private temporary-object bucket |
| `mail-api.key` | Resend credential; never used by local tests |

Public configuration includes `SPRING_DATASOURCE_URL`, `APP_FRONTEND_ORIGIN`, `APP_API_PUBLIC_URL`, `APP_STORAGE_ENDPOINT`, `APP_STORAGE_BUCKET`, `APP_MAIL_FROM`, `APP_MAIL_DAILY_CAP` (90), and `APP_OPTIONAL_MAIL_DAILY_CAP` (40). Production source secret files require operator-managed permissions outside Git/backups. Rotate object keys by adding a version and changing `active`; deleting a version early makes old objects unreadable.

The separate [DatabaseMigrations](../finance-tracker-springboot/src/main/java/com/tracker/finance/config/DatabaseMigrations.java) entry point accepts `APP_MIGRATION_ENV` (`local` or `prod`), `APP_MIGRATION_URL`, `APP_MIGRATION_USER_FILE`, and `APP_MIGRATION_PASSWORD_FILE`. The file paths identify migration-role credentials, which are never mounted in the web container. After packaging:

```sh
java -Dloader.main=com.tracker.finance.config.DatabaseMigrations -cp target/finance-tracker-springboot-0.0.1-SNAPSHOT.jar org.springframework.boot.loader.launch.PropertiesLauncher
```

Run this only against an explicitly identified database after the backup/migration procedure. Production requires `sslmode=verify-full`. Normal web startup never invokes this entry point. M19 supplies deployment orchestration and role grants; M20 supplies existing-data migration.

## Contracts consumed by feature modules

Application ports are under `modules/platform/application/`; JDBC and provider implementations are under `modules/platform/infrastructure/`. ArchUnit forbids application/API dependencies on those infrastructure classes. Domain code contains no Spring, HTTP or persistence dependencies. [PlatformConfiguration](../finance-tracker-springboot/src/main/java/com/tracker/finance/config/PlatformConfiguration.java) wires implementations.

| Contract | Consumer obligations |
| --- | --- |
| `CommandExecutor.execute(Intent, authorize, command)` | Owns the transaction; do not call inside another transaction. Supply actor/key/operation/workspace and the digest of method, path and exact request bytes. Authorization runs inside the transaction on every execution, including replay. The command writes effects, audit and outbox and returns a `ResourceReference`. Never call a provider inside it. |
| `CommandExecutor.Result` | Contains original resource reference and replay flag. Re-read the authorized resource to build the response. If it has been deleted, return authorized 410; never recreate it. There is intentionally no sensitive response-body cache. Minimal receipts remain until their resource is purged. |
| `OutboxWriter.append(type, aggregate, version, payloadReference)` | Requires the business transaction. Unique type/aggregate/version prevents duplicate events. Payload is a UUID reference, never a CSV/email body. |
| `AuditWriter.append(actor, action, resource, requestId)` | Requires the business transaction; accepts safe symbols/UUIDs only. This is operational audit with 30-day cleanup. M07 financial revision history is a separate parent-owned record with its parent's lifetime. |
| `JobStore` / `JobHandler` / `JobRunner` | Register one handler per stable type and LIGHT/HEAVY weight. Recheck domain authorization. Use an idempotent business command and `requireOwned(lease)` inside each checkpoint transaction. External calls occur outside database transactions. |
| `RateLimiter.acquire(action, subject, limit, window)` | Atomic PostgreSQL fixed-window policy, short-lived HMAC identifiers; return 429 and `Retry-After` when denied. M04/feature modules connect their route policies. These primitives alone do not rate-limit every legacy endpoint. |
| `EmailSender.send(Message)` | Call from a durable handler after commit. Retain a stable delivery UUID and minimal provider status in the owning module. Resend receives that UUID as `Idempotency-Key`; uncertain delivery remains a retry/reconciliation concern. SMTP does not promise exactly-once delivery. |
| `PrivateObjectStore` | Supply authorized owner + purpose on every access. No signed public URLs. Default maximum plaintext object 32 MiB and app-wide active reservation 256 MiB; raw CSV's stricter 5 MiB limit belongs to M15. Consumers must use bounded exports and handle capacity errors. |
| `RetentionContributor` | Each module exposes restartable, bounded expiry/private-purge work; expiry cutoff means its policy's due timestamp. M18 composes contributors and preserves shared records. No automatic generic user deletion is implemented here. |

`Money` uses exact `BigDecimal` and serializes a decimal string. JSON numbers, exponent notation and excess fraction digits are rejected. `input(allowZero, signed)` applies the individual-input bound of 999999999.99; aggregate values retain numeric(19,2) precision. `FinancialDates` handles strict calendar days/months and workspace-zone “today” using an injected clock. The existing legacy clock bean retains its old system-zone behavior; callers must supply workspace zones for new financial logic.

`EntityTags` requires strong positive version tags, returns 428 when missing and 412 when stale. The eventual repository update must include the version in its SQL predicate; the helper alone cannot prevent a concurrent update. `CursorCodec` signs a one-hour position token, bound to actor visibility/workspace/filter/sort scope; pages default to 50 and cap at 100. Tokens contain no financial descriptions, and do not promise a snapshot.

Add `@TargetApi` to v1 controllers to use safe Problem Details. Unknown JSON fields fail for target DTOs. Legacy request DTOs explicitly retain their old unknown-field behavior during migration. Responses include sanitized/generated UUID `X-Request-ID`; API responses are `Cache-Control: no-store`. CORS exposes request IDs, ETags, Location and Retry-After to the exact allowed frontend. Validation errors never echo rejected values; unexpected exception/provider/SQL messages never enter target responses.

## Durable work and provider isolation

Queue claims use `FOR UPDATE SKIP LOCKED`. Two-minute leases renew every 30 seconds and carry unique fencing tokens. Expired owners cannot complete, renew or checkpoint a reclaimed job. Each instance admits one heavy and two light jobs; a five-minute deadline interrupts work, and its worker slot remains occupied until the handler actually exits. Handlers must honor interruption/deadlines and checkpoint; an arbitrary blocking handler cannot be made safe by a timer alone.

Retries use approximately 1, 5, 15 and 60 minutes plus up to 15 seconds jitter, with five total attempts. Permanent errors and exhausted leases become FAILED. `JobStore.failures(limit)` provides a bounded identifier/code-only operator view; no arbitrary operator web execution endpoint exists. Unregistered outbox types remain pending. Owners must purge retained job/outbox/receipt identities with the parent data rather than discard deduplication state on a timer. A real PostgreSQL deadlock is retried only inside the command boundary, at most twice.

Storage reserves durable PENDING metadata before upload, keeps uncertain failures discoverable, and authenticates AES-256-GCM ciphertext before returning any plaintext. AAD binds object ID, owner, purpose, expiry and key version; each write uses a random nonce. Decryption is bounded in memory and creates no plaintext temp file. Downloads check expiry even when provider deletion fails. Cleanup marks deletion pending and retries; provider-side 24-hour lifecycle is a second control to configure and verify in M19. Metadata/reservation quota includes pending and failed cleanup until removal succeeds.

S3 uses 3-second connect, 10-second socket/attempt and 15-second total call timeouts, without SDK retries. Resend uses 3-second connect and 10-second read timeouts without automatic resend. Each attempted email consumes durable quota, including failures and retries; optional mail has a smaller independent cap so essential delivery retains capacity. Provider failures never roll back a previously committed finance command.

Readiness includes PostgreSQL. Prometheus exposes aggregate JVM/HTTP/pool metrics plus pending/failed jobs, oldest outbox age and dispatch/job/retention failures; no actor/workspace labels. M19 still owns alert rules and remote monitoring. Database failure produces a safe target 503 and failed readiness rather than an in-memory substitute.

## Current API entry point

`GET /api/v1/service-info` is public. It returns `apiVersion`, actual packaged `backendVersion`, `environment`, `supportedFrontendVersions`, `registrationOpen`, `capabilities`, `limits`, `notice`, `privacyVersion` and `termsVersion`. The current [service controller](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/platform/api/ServiceInfoController.java) advertises frontend versions 0.18.0 and 0.17.0. Its capabilities include [notification and support](notifications.md) and [privacy management](privacy-retention.md). Public launch remains on hold.

The [OpenAPI snapshot](../contracts/openapi.json) covers 148 v1 operations. The legacy API was retired. Regenerate `src/api/generated/schema.ts` through the [contract workflow](api-contracts.md). See the [frontend guide](frontend.md) for integration.

## Verification and primary references

Run `./mvnw.cmd -B -ntp verify` with Docker running. JaCoCo gates the complete platform package at 80% line and branch coverage, and the exact money policy at 90% branch coverage; existing M01 coverage gates remain enabled. `PlatformTypesTest`, `PlatformFailurePathsTest` and `EnvironmentSafetyTest` check exact types, authenticated encryption and unsafe configuration. `PlatformIT` uses a new PostgreSQL database for migration, rollback, replay, concurrency, jobs, quotas, object lifecycle and HTTP contracts. `ProviderIT` uses disposable Mailpit/S3Mock and a loopback Resend protocol server; it sends no real email and uses no cloud credentials. `LegacyMigrationIT` now verifies conversion from preserved fixtures and exports current OpenAPI; the legacy runtime suite was retired in M20. See [M02 verification](m02-verification.md) for actual results and remaining limitations.

Implementation references: [Spring Boot Flyway integration](https://docs.spring.io/spring-boot/how-to/data-initialization.html), [Actuator](https://docs.spring.io/spring-boot/reference/actuator/enabling.html), [AWS SDK S3 endpoint configuration](https://docs.aws.amazon.com/sdk-for-java/latest/developer-guide/endpoint-config.html), [Resend idempotency](https://resend.com/docs/dashboard/emails/idempotency-keys), and [PostgreSQL locking](https://www.postgresql.org/docs/17/sql-select.html).

## M11 integration

V11 added household allocations, obligations and private bridge history. The [household handoff](household.md) describes the original 0.11.0 transition. HOUSEHOLD_CHANGED is an atomic reference-only outbox event. See [notification delivery](notifications.md) for the later integration.

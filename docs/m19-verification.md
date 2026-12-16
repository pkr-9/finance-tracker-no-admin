# M19 verification record

Status: **local container acceptance complete**, updated 10 December 2026. Hosted infrastructure is available but untouched, as explicitly requested by the owner. This is not a production-readiness claim. [PR #32](https://github.com/pkr-9/personal-finance-tracker/pull/32) records final exact-head checks and repository closeout.

## Observed local evidence

| Check | Result |
| --- | --- |
| Restricted SQL roles and real migrations | Passed focused integration test; runtime cannot create tables, assume owner, truncate identities or write Flyway history; backup cannot write |
| HTTPS chain and hostname | Passed against the local Caddy CA without installing OS trust |
| Public delivery boundaries | Deep routes, missing asset 404, runtime no-store, CSP and private management exclusion passed |
| Authentication boundaries | Secure host-only HttpOnly SameSite=Lax cookie, accepted/rejected CORS origins and missing-CSRF rejection passed |
| Real synthetic financial workflow | Opening ₹5,000 + income ₹20,000 − expense ₹750.25 = ₹24,249.75 |
| Encrypted backup | Consistent controls/custom dump, restic integrity check, 340,445-byte dump; snapshot `c69b71213a70ef18aa032ca3cf104e5d2b31b0462cbc77535b74b4a80b21dc17` |
| Actual restore before deletion | Fresh target `finance-m19-f8e659df`; checksum and complete pre-reconciliation controls matched; latest independent manifest suppressed the subsequently deleted identity and its area/events/postings before readiness |
| Local recovery measurement | 184.60 seconds; snapshot age at drill start 404.45 seconds; physical host loss was not tested |
| Retention | A deliberately 36-day-old synthetic snapshot was forgotten/pruned; the recent database snapshot remained readable |
| Alert rules | Pinned promtool accepted 19 operations and 3 privacy rules |
| Alert delivery | Receiver observed backup-retention, private-metrics and API-error firing/resolution pairs; external-service, missing-budget and stale-backup firing receipts |
| Availability history | Separate TLS probe persisted daily successful frontend/API checks; missing coverage and 90-day expiry are tested |
| Operating tests | **18 passed**, including strict expiry, locks, artifact tampering, exact CI selection, schema refusal, failed rollback/monitoring reporting, bounded prior-asset retention/collisions, stopped-log expiry, encrypted ancestry and availability gaps |
| Complete hosted backend suite | **408 tests**: 161 unit/architecture + 247 integration, zero failures/errors/skips; all **15 coverage gates** passed |
| Frontend verification | Pinned local lint, types, 91 unit tests, build and bundle checks passed; full hosted frontend/browser workflow passed |
| Final HTTPS browser | Registration, verification email, sign-in, cross-origin financial entry, exact balance, transactions, reports and actual SVG chart passed; no CSP violations or serious/critical axe findings |
| Independent activation | Frontend and API activated separately from immutable recorded images; fresh encrypted backup taken before API replacement |
| Failed frontend candidate | Unhealthy candidate rejected; previous healthy frontend restored; API container unchanged; no database rollback |
| Failed API candidate | Unhealthy candidate rejected; previous healthy API and monitoring restored; frontend/database containers unchanged; no database downgrade or restore |
| Runtime scans | Final active API and frontend images each have zero HIGH/CRITICAL Trivy findings on 10 December; CycloneDX image SBOMs generated |
| Configuration/security | Production Compose placeholders, both Caddy configurations and pinned Alloy configuration validated; bounded 740-file project secret scan found zero secrets; hosted security checks passed |

Pre-reconciliation backup controls: schema 18, two identities (including one unrelated pending synthetic registration), one workspace, three events/revisions/postings, signed posting total 24,249.75 and absolute posting total 25,750.25. After independent deletion reconciliation: one unrelated pending identity; zero workspaces/events/revisions/postings; zero household imbalance. This is expected deletion, not unexplained financial loss.

Private machine evidence resides under `.local/finance-m19-f0cd1978/` (`smoke.json`, `last-backup.json`, `last-restore.json`, `retention-drill.json`, `rollback-drill.json`, `api-rollback-drill.json`) and ignored `.artifacts/m19-*`. Keys, credentials, raw dumps and private manifests are deliberately absent from committed evidence.

## Verified application revision and runtime identities

All five workflows passed on application revision `a1c1b67a7ac880056a2c918b41cd7ee852b79fd9`: [Backend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48590697292), [Frontend](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48590697217), [Operations](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48590697174), [Contracts/documentation](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48590697209) and [Security](https://github.com/pkr-9/personal-finance-tracker/actions/runs/48590697190). Subsequent operating-helper and documentation corrections receive the same five exact-head checks before merge; use PR #32 for their final results.

The interrupted local backend runs passed all 408 tests across their reports, but their combined coverage file was incomplete. A standalone `jacoco:check` invocation also lacked its named rules. Neither is counted as a coverage pass; the uninterrupted hosted suite supplies all fifteen coverage results.

| Component | Exact active and scanned local image ID |
| --- | --- |
| API | `sha256:0da733f2c8cfc11c4e4b7a30527612e2340681ce6c58bd667f7c32a966e84a7a` |
| Frontend | `sha256:256ffd2eb8ec14b5dd2b00b4db670a4f44ca624c4278af48bbde457e4ddf91b1` |

Initial scans failed on apt/libapt, glibc and Nginx/runtime libraries. Runtime packages were patched and rescanned without advisory suppression. Nginx is 1.30.8-r2 and unused modules are removed. Images remain non-root with read-only container filesystems and restricted writable mounts. These dated results cover the two listed images, not every infrastructure image or future advisories. The manual registry-promotion workflow remains unexecuted and blocks publication when current scans fail.

Later browser fixtures are separate from the recorded pre-deletion snapshot. Rehearsal volumes, keys, backups and manifests are preserved for continuation. Unrelated IDE metadata and both root JSON files are excluded from module commits; preserve their current contents, including the owner-gap change to `.factorypath`.

## Deferred hosted qualification

Real provider endpoints/DNS, public certificates, Pages deployment, external probe/owner alert delivery, off-host backup/key/manifest recovery, encrypted-host reboot/unlock, provider quotas, protected registry release and actual costs are deferred by the explicit local-only scope. **Remote backup transport/scheduling and independent manifest replication are not implemented or proven by the local repository volume.** Implement and qualify them before launch in M21/M22, recover keys without the original host and repeat the restore/expiry drills. The ₹4,000 budget is an envelope, not a measured invoice; missing inputs visibly alert. Current scans for the complete hosted infrastructure remain required. See the [runbook](deployment-operations.md).

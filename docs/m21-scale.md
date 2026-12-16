# M21 scale, recovery and access checks

Local synthetic containers only. **Public release remains blocked.** See the [qualification index](m21-coverage.md) and [first pilot](m21-verification.md). Record results separately when changing a binary, test population, load mix or instrumentation. A local rehearsal never authorizes production data access or registration.

## Initial 20-user run

On 12 December 2026, the initial workload used application `14cef7aef692f4ecc230cf38563692438af46d81`, the [pilot host and contract](m21-verification.md#candidate-and-scope) and fresh schema V20. Project `finance-m19-379c5f50`, release `aac496c9f83340829ca1f6f58bea0e60`, API image `sha256:d75365ebe46652d2bf3b4450bf285df0260164c8ff203d6911a26b7dec4e7d72`, frontend image `sha256:7cc6fd114ceb005757a53c8009ab7d675bd6a0a3eb745d3c612e1970f0a70c5f`. The [synthetic fixture](../scripts/qualification/scale.sql) added 97 adults to the three verified users inside one checked database transaction. This avoided generating mass registration mail during seeding. Subsequent business actions used HTTPS, normal login, browser cookies, CSRF protection and database roles.

- The service reported registration closed at 100 identities. Registration 101 returned 503 `REGISTRATION_CLOSED`. The database remained at 100.
- Two personal areas with 20 accounts and 10,000 events each included 20 openings and 9,980 expenses with repeated descriptions and historical categories. Account 21 and event 10,001 were refused with 409. Both areas still allowed review, correction, search, reporting and export. A correction from 100 to 120 increased spending from 998,000 to 998,020. Reusing the stale version returned 412. A reread showed exactly two revisions and one active effect. Both CSVs had 9,980 distinct event IDs and matched the report. Other-owner history and edits returned 404.
- Twenty simultaneous sessions performed 6,848 actions over 1,800.09 seconds after warmup, averaging 3.80 user actions per second. The mix was 59.9% reads, 25.2% saves, 9.9% household expenses, 5.1% settings. Users paused for 4–6 seconds between actions. This initial run used only household writes for the allocation share. A later runner revision includes partial freelance receipts.
- A parallel 5 MiB, 2,000-row CSV reached preview in 4.67 seconds with zero postings. The commit and matching export finished, 2,000 receipts and 21,990.00 in purchases were recorded, and three scheduled digests were accepted locally. The first failed reconciliation prevented writing the overall completion file. No exact commit duration or HTTP throughput is claimed for this attempt.
- Loopback client timings below include all failures and CSRF retrieval for writes. They measure a complete scripted action. The raw local samples remain in `m21-mixed-samples.json`.

| Action | Attempts | p50 ms | p95 ms | p99 ms | Errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| Read | 4,101 | 176.4 | 581.4 | 1,036.8 | 0 |
| Save | 1,724 | 179.3 | 576.2 | 950.2 | 0 |
| Household expense | 676 | 461.7 | 1,720.2 | 2,759.2 | 1 |
| Settings | 347 | 44.4 | 181.2 | 436.7 | 0 |

The [private Prometheus collector](../scripts/qualify-metrics.py) observed 117 API samples. Monitoring started after the workload began. Both probes were healthy throughout observed samples. Estimated server p50/p95/p99 were 94/536/1,091 ms. Observed peaks were 23.5% process CPU, 186,601,920 bytes heap, 134 ms GC pause, seven active connections, zero queued pool requests, 121 ms acquisition and 1.82 seconds oldest ready job. These samples include local machine contention. The local alert receiver recorded a slow import followed by resolution. Missing budget inputs, unverified retention and missing backup alerts were expected on the fresh project.

### Defects and decisions

1. **A saved household expense returned HTTP 503.** PostgreSQL reported deadlocks involving workspace and notification operations. The database contained 676 expenses for 675 successful responses. For the affected sequential actor, all 98 ordered attempts matched distinct command receipts and events. The [recovery check](../scripts/qualification/workload.py) verified the body digest and replayed attempt 26 with the original key. It returned the same resource and the count stayed at 676. The shared report reconciled to 7,960.00 including the original 1,200 expense. Net obligations remained zero. The initial run remains failed. The service now requests a non-key update lock to serialize workspace mutations while permitting notification foreign-key checks. WorkspaceIT holds a real PostgreSQL key-share lock while a second transaction requires write access.
2. **Retained domain events distorted the queue warning.** The oldest pending outbox age reached 2,099.84 seconds while no jobs had failed. The dispatcher intentionally skips events without consumers. PlatformMaintenance now measures age for registered handler types and reports the remaining row count separately. A missing notification handler fails startup. PlatformIT verifies that retained events remain available to later consumers and that a real aged job crosses the threshold before dispatch.
3. **The import repeatedly scanned processed prefixes.** A PostgreSQL execution plan at row 1,690 read 1,690 preview entries and 1,689 receipt entries. The revised worker selects up to 25 pending rows after its current position. The cursor is local to a worker attempt. Lease, authorization, expiry, command receipt and financial transaction checks still run per row. A restart skips committed receipts. ImportsIT interrupts after row 27 of 53 and verifies exactly 53 different effects after recovery.

## Encrypted backup and deletion recovery

On 12 December, a verified 9,021,553-byte database dump was encrypted in local Restic snapshot `2c0b644be790011554cb65072e853dbe226e26a7e2f44751227a471c3fd09b22`. The synthetic test account with no workspaces was deleted through the application after the snapshot. Its session was revoked immediately. After completion the source had 99 identities. The [restore drill](../scripts/restore-drill.py) used a fresh project `finance-m19-0dbc3401` with the original snapshot and the separately maintained latest deletion manifest.

| Check | Result |
| --- | --- |
| Restoration | Checksum and pre-recovery controls matched. The backup was 428.29 seconds old at the start. Restoration and readiness took 162.84 seconds. |
| Deletion | Snapshot held 100 identities. After recovery 99 remained, the retired username matched zero rows, and no previous session metadata remained. |
| Financial integrity | Both comparisons yielded 24 workspaces, 24,432 events, 24,434 revisions, 23,761 postings, −1,986,104.25 signed posting total, 2,064,504.25 absolute posting total and 2,058,464.25 report total. Unbalanced households remained zero. |
| Invoice integrity | Face value 10,000, allocated cash 9,000 and withholding 1,000 remained unchanged. |

The private `last-backup.json`, `m21-deletion.json` and `last-restore.json` in the original project hold the drill controls. Both projects were stopped. This proves local restoration and deletion suppression. Off-host recovery, independent credentials and actual host loss are still open.

## Revised build and failed limit check

On 12 December, revision `c5c4844` ran in `finance-m19-64cb32bc`, release `a484d5c5ae9e471faf1908784707d3c4`, schema V20. The API image was `sha256:b3fe2912643ffca1d81c0c94e886e4f8cb130047ccb7adfb9aa2f184cc2359ff` and the frontend was `sha256:ec5d9c6c90f52e22f5432c36af8e44bf0b8a3d2a97d33e801890e6e1d8777d17`. Both passed the local high and critical image checks. The frontend passed 77 unit tests, the size budget and 16 desktop and mobile shell checks. The three HTTPS journeys passed. The 100-user population and registration checks passed again.

**Failed** at the first large transaction export. The client reached its 120-second deadline. PostgreSQL recorded three statement timeouts across the worker attempts, and the export was still running when the rehearsal was stopped. The original backend integration fixture had completed a 10,000-event CSV in 36,499 ms on a separate database. That isolated test did not establish reliability with multiple large workspaces. Preserve both results. The next build groups movements, contributions and household obligations per event within the authorized workspace. The 15-second database statement timeout stays in force. Recheck both large exports and filtered totals on a fresh database before running the longer phases.

## Grouped export candidate

On 12 December, application revision `851dec4ac8b26adee9094d2abdc5f14f0baa99d6` ran in the local project `finance-m19-b9865b1e`. It used the [same host and contract](m21-verification.md#candidate-and-scope) with a fresh V20 database. Release `29a949833a614a23866057d8b2c15c2a` contained the following artifacts.

| Artifact | SHA-256 |
| --- | --- |
| Backend JAR | `d93963f2150f9db34d39409c5d0a24bc90326cabe02df766a3ceb96d42706b3d` |
| API image | `0251f0651e62fc6372067ca9fcaa4e2b3eb0daf0d969e4946680313d23f7fa2d` |
| Frontend image | `9a595eeca119aa27f74a0530017641056da0c1340c8269956bbd84bde83351f0` |

Both image IDs matched the local Trivy 0.76.1 reports. The cached database returned zero high or critical findings on both. The three HTTPS journeys passed. All 16 ExportsIT tests passed, including a second workspace, exact category and account filters, the two separate contribution scopes, household data and exports at capacity. The 10,000-row test generated a 19,419,826-byte CSV in 9,297 ms and a 30-file archive in 9,068 ms. Host contention differed between runs. These figures are integration test observations.

### Regression and access evidence

All 312 backend source, resource and build input files matched the isolated verification tree. The clean offline Maven run finished on 12 December at 21:47 IST with 151 unit and architecture tests, 247 integration tests and 15 coverage checks passing. There were no failures, errors, skips or recorded flakes. The offline run skipped Maven's aggregate bill of materials goal. The generated OpenAPI matched all 148 operations after applying the repository's standard normalization for ephemeral servers and schema type ordering. The frontend passed 196 Chromium tests across its desktop and mobile profiles. The project operations suite passed 49 tests.

The [controller observations](m21-api-outcomes.md) show successful responses for 147 operations and at least one 401, 403 or 404 on 68. The remaining operation, `PRIVACY-PREVIEW`, was exercised over HTTPS in the table below. The member success on `REFUND-CREATE` is consistent with author permissions. [HouseholdIT](../finance-tracker-springboot/src/test/java/com/tracker/finance/HouseholdIT.java) checks that a different member receives 403 on the same request. No observed nonmember or former member received a successful controller response. These samples do not exhaust every combination of role, resource ownership, session state and job execution.

### Browser and interruption checks

Chromium 156.0.8078.4 used 150 ms latency, 10 Mbps down and 2 Mbps up with caching disabled. The first attempt recorded two incomplete network byte counts on the desktop accounts page. The measurement now waits up to five seconds after network idle for the separate protocol connection to finish reporting, without changing the recorded time to see the expected money. The following independent rerun completed all 18 samples with no reported automated accessibility violations, overflow or missing counts. Each row includes all three observations. The largest and the nearest-rank p95/p99 are identical at this sample size. These cold navigations do not qualify a physical phone or the full latency objective.

| Profile | Route | Ready times in ms | Maximum transferred bytes |
| --- | --- | --- | ---: |
| Desktop | Accounts | 1966, 1928, 1931 | 167921 |
| Desktop | Household | 1977, 1989, 1977 | 171793 |
| Desktop | Invoice | 2177, 2018, 1954 | 169762 |
| Emulated Pixel 7 | Accounts | 2011, 1884, 1886 | 167989 |
| Emulated Pixel 7 | Household | 1931, 1942, 1926 | 171791 |
| Emulated Pixel 7 | Invoice | 1944, 1952, 1958 | 169603 |

The [browser runner](../scripts/qualification/browser.mjs) dropped a real 201 response after the service had saved an expense. The form offered a retry. Both submissions used the same key and body and the retry opened the original event. The displayed bank balance moved from 21,249.75 to 21,236.18, a single 13.57 debit.

The [failure drills](../scripts/qualify-failures.py) ran on synthetic data only. They check the candidate, population and Docker Compose ownership before interrupting services. The local test providers use the API container's network namespace.

| Condition | Observed result |
| --- | --- |
| Account deletion preview | Signed-out request returned 401. The owner saw all three areas. Both members saw only their household. Transfer instructions were specific to the owner. There were zero deletion requests. |
| Stopped mock object store | Owner download returned 503. A different user received 404 during and after the outage. The same 10,748 bytes were available after restart. |
| Paused SMTP receiver | One recovery job survived a timeout with its encrypted envelope intact. The second attempt succeeded and cleared the envelope. |
| Database restart after save | Service information returned after 15.39 seconds. The same command returned the original event, one matching receipt and exactly one 3.21 debit. An outsider received 404. |
| API killed immediately after save | The API returned after 48.34 seconds including local provider restarts. The prior session received 401. After a fresh login the original command returned its original event. There was exactly one receipt and one 3.21 debit. An outsider received 404. |

### Isolated operations alarms

The [alert rehearsal](../scripts/qualify-alerts.py) used a separate collector, Prometheus and Alertmanager with no external network and a dedicated 4 MiB memory-backed log filesystem. It never wrote pressure data to the database, host logs or backup volumes. The 427.29-second drill raised usage to 90.33% and reduced it to 0.10%. Local receipts included both firing and resolution for the five-minute disk warning, disk critical, two simulated cost thresholds, stale backup, missed recovery point and unverified retention. The collector removed a 31-day-old synthetic log while retaining the recent file. The deliberately detached stack also reported unavailable probe, metrics and collection alerts. These three are outside the seven recovery assertions. The run establishes neither live provider costs nor delivery to an operator.

Repeat with `python scripts/qualify-alerts.py --context $context` on an initialized rehearsal. The monitoring images must already be cached. Run it separately from timed workloads.

### Capacity and pilot

The 100th identity closed registration and the 101st request returned `REGISTRATION_CLOSED`. Both 20-account areas reached 10,000 events. The 21st account and event 10,001 returned 409 in both. Correcting the 100.00 expense to 120.00 kept exactly two revisions. The stale edit returned 412. History and mutation by an outsider returned 404. Both 19,532,945-byte CSVs contained 9,980 distinct expense rows and reconciled to 998,020.00 each.

**A retry was required.** The first export started just after the bulk seed. A statement timed out while PostgreSQL was refreshing statistics on the new ledger. The job finished on attempt two after 108.44 seconds including the retry delay. The next export finished in 12.45 seconds on attempt one. No general cold-start latency claim is made. Future benchmark seeds explicitly analyze the four affected ledger tables before starting the measured workload. Keep the pre-analysis timing above in the record.

The 45.08-second diagnostic pilot used three users while other suites were running. All 49 actions reconciled with zero errors. The 28 reads, eight saves, six household allocations and seven partial receipts reached p95 client latencies of 809, 1,467, 3,840 and 1,517 ms respectively. The household observation exceeds three seconds. The pilot is diagnostic only.

## Interrupted run on 12 December

The first mixed run of the grouped export build on `finance-m19-b9865b1e` stopped before the 30-minute mark. The last persisted checkpoint covered 360 seconds and 1,358 actions with no recorded errors. The 5 MiB CSV reached preview in 5.26 seconds. On 13 December the database contained 2,000 distinct import receipts linked to 2,000 different events, three accepted digests, 108 successful jobs and zero reported deadlocks. The local collector retained 24 API samples during the six-minute window. This is partial evidence only. There is no completed phase report, exact client commit timing or full reconciliation for the interrupted interval. The source data and logs are preserved separately from the next attempt.

### Restoring the interrupted project

On 13 December the encrypted 7,591,690-byte dump in snapshot `05dba874903c02b106aefa2189988efc484ee291deb8e17597dcaf7d321995cd` passed verification. A synthetic adult without areas was deleted through the application after this backup. The account lost session access immediately. The source was then stopped. The restore into `finance-m19-4853eb6e` checked the checksum and recovered the current deletion manifest separately. The backup was 359.55 seconds old at the start. Restore and application readiness took 103.64 seconds.

The snapshot held 100 identities. After recovery, 99 remained. The retired username, session metadata and Spring sessions all had zero matching rows. Both sets of controls reported 31 workspaces, 22,615 events, 22,617 revisions, 22,536 postings, signed posting sum −1,984,039.24, absolute sum 2,063,969.24 and report sum 2,052,009.24. Household obligations summed to zero with no unbalanced households. The restored database contained 2,000 distinct imported events and eight invoices with total face value 710,000.00, cash 9,765.00, withholding 1,085.00 and 699,150.00 outstanding. The replica was stopped. The test used local volumes on the original host. Independent recovery after host loss is still open.

## Endurance failure on 13 December

Project `finance-m19-6fee17ae` used the exact grouped export images with independent credentials and fresh V20 data. Both 10,000-event limit checks passed. The six export jobs through import reconciliation finished on attempt one. The maximum input preview took 3,342 ms. Two submissions with the same key committed exactly 2,000 rows in 241,894 ms. The balance was −21,990.00. The local provider accepted all three digests.

| Phase | Seconds | Actions | HTTP requests/s | Errors | Read p95/p99 ms | Save p95/p99 ms | Household p95/p99 ms | Receipt p95/p99 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Mixed | 1800.21 | 6984 | 5.349 | 0 | 313.1 / 442.0 | 243.5 / 369.2 | 613.6 / 742.5 | 199.8 / 395.4 |
| Burst | 60.13 | 998 | 22.418 | 0 | 462.1 / 722.8 | 372.0 / 436.6 | 797.2 / 1135.3 | 365.2 / 395.3 |
| Endurance | 7204.33 | 19969 | 3.744 | 17 | 370.4 / 3002.8 | 229.6 / 351.3 | 613.4 / 821.3 | 177.1 / 291.1 |

**The endurance run failed.** The 17 HTTP 503 responses came from title searches on the two full personal ledgers, ten for actor 8 and seven for actor 9. No writes needed replay. All three phases reconciled, with 1,395 shared purchases, 21,528.00 allocated cash, 2,392.00 withholding and 686,080.00 outstanding across eight invoices. All 1,435 jobs succeeded and the database recorded no deadlocks. The collector retained 120, four and 480 API samples respectively. Both probes stayed healthy. The maximum server duration reached 15.13 seconds. The aggregate server p99 estimate was 501 ms in the endurance window, so the individual search errors are material even though the overall percentile looks acceptable.

The original prepared search plan estimated a single matching revision, scanned revisions across workspaces and nested a workspace event scan under each match. A common description actually matched 9,979 current events in one area. The revised [transaction query](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/application/TransactionQueries.java) matches the workspace, event and current revision keys. The local PostgreSQL plan used the workspace/date index and event primary key. The corrected generic plan returned the 26-row page including its lookahead in 48.45 ms. A separate custom plan took 0.70 ms. These are read-only SQL measurements on the original population. Keep the failed HTTP results separate from any subsequent application run. The original project is stopped.

## Search correction candidate

The [transaction query change](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/ledger/application/TransactionQueries.java) and the [10,000-event regression](../finance-tracker-springboot/src/test/java/com/tracker/finance/ExportsIT.java) are in `501578c31946fd3c039b28afbea68a92b75c91b0`. The isolated build matched all 312 inputs in the backend source tree. The frontend rebuild matched all 85 packaged assets by hash. The fresh project is `finance-m19-4816866a`, release `f54d58890e294a0780449a6f8372058a`, V20. The host and loopback network are described in the [initial measurements](m21-verification.md#candidate-and-scope).

| Artifact | SHA-256 |
| --- | --- |
| Backend JAR | `a8795f725ea977979b4c1f00e0672fb50e2ccd51b9f95d0b3d89ede9b72ad771` |
| API image | `bbeedd62c669134540aae3d7c4b07b9ca0bbf91cc770c4f5cee2bc48a13e1922` |
| Frontend image | `28dc7a2e8c7049b479163af1a0b3551130048081a9e8bc8391c9d7c4ecb8060a` |

Local Trivy scans using the cached database matched the two image IDs and reported zero high or critical findings. All 77 frontend unit and 196 desktop and mobile regression tests passed. The three HTTPS journeys, 100-user cap, 101st registration refusal and two 10,000-event ledger checks passed. The five initial export jobs succeeded on their first attempts in at most 6.63 seconds. The large-ledger test repeated a common-title query and checked the first two pages for 50 distinct event IDs. Its 10,000-row CSV took 8,229 ms. The archive took 10,278 ms.

The separate browser run used the same network conditions as the grouped export candidate. All 18 route checks passed without detected accessibility violations or overflow. Desktop observations ranged from 1,868 to 1,995 ms and emulated Pixel 7 results from 1,889 to 1,969 ms. The largest transfer was 172,604 bytes. Losing the 201 response and retrying the same expense again left a single 13.57 debit. A physical Android test is outstanding.

### Final local workload on 13 December

**Passed on the corrected candidate.** The 20-user runner started at 10:10 IST. It recorded 27,981 user actions and 37,987 HTTP responses. No unexpected errors, uncertain writes, failed jobs or deadlocks were observed. The two HTTP 404 responses were expected denials during cross-user export checks. All 20 actors participated continuously in each phase. All three sets of end-of-phase controls matched.

| Phase | Duration (s) | Actions | HTTP requests/s | Longest actor gap (s) | API scrapes | Server p50 / p95 / p99 (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| Mixed | 1800.19 | 6991 | 5.359 | 6.737 | 120 | 64 / 303 / 459 |
| Burst | 60.20 | 1005 | 22.541 | 1.943 | 4 | 100 / 365 / 578 |
| Endurance | 7200.51 | 19985 | 3.747 | 10.634 | 480 | 77 / 418 / 689 |

Client figures below are wall-clock milliseconds per scripted action over local HTTPS including CSRF retrieval for writes. Each cell gives the number of actions followed by p50 / p95 / p99. Server values above are estimates from the API histograms. The burst had only four scrapes.

| Action | Mixed | Burst | Endurance |
| --- | --- | --- | --- |
| Read | 4195 · 118 / 314 / 438 | 601 · 212 / 411 / 597 | 11983 · 192 / 520 / 775 |
| Save | 1751 · 140 / 243 / 375 | 253 · 168 / 385 / 530 | 5006 · 149 / 416 / 642 |
| Household split | 349 · 337 / 612 / 746 | 50 · 471 / 783 / 1056 | 997 · 365 / 1066 / 1641 |
| Invoice receipt | 346 · 110 / 184 / 354 | 49 · 134 / 252 / 397 | 995 · 115 / 321 / 503 |
| Settings | 350 · 35 / 64 / 145 | 52 · 41 / 92 / 212 | 1004 · 37 / 106 / 193 |

The two actors reading the largest ledgers ran 494 common-title searches in the endurance interval. Each actor's fourth read and every fourth read thereafter used the original failing search. The observed p50 / p95 / p99 were 221 / 600 / 862 ms, maximum 962 ms, with zero timeouts.

The 5 MiB import preview took 3,865 ms including upload and 2,521 ms after mapping began. Preview left the account at zero. Repeating the same confirmation produced exactly 2,000 receipts for 2,000 distinct events. Completion took 260,447 ms and the exported amounts matched the −21,990.00 balance. The SMTP provider accepted three scheduled digests. The database had 1,436 successful jobs. No work was queued at the final check.

The 7,010 ordinary saves, 1,396 ten-person expenses and 1,390 partial receipts reconciled against the expected changes. Shared consumption reached 15,160.00 including the original 1,200.00. Obligations summed to zero. Eight invoices with total face value 710,000.00 had 21,510.00 allocated cash, 2,390.00 withholding and 686,100.00 outstanding.

Monitoring observed both probes and the API up on every scrape. Across all three phases peak process CPU was 14.64%, peak JVM heap was 133,751,040 bytes, longest observed GC pause was 322 ms and the connection pool peaked at six active with zero queued. Maximum sampled connection acquisition was 158 ms. Oldest ready job and dispatchable event ages reached 1.34 and 3.52 seconds. There were 14,641 retained events without a registered consumer at peak. These figures describe the local run only. The private project contains each phase's samples, controls and metrics. Do not publish the raw files.

### Independent component rollback and reactivation

The [rollout drill](../scripts/qualify-rollout.py) ran after the corrected workload. It checked that both recorded image pairs were available locally, that their migration inventories matched exactly and that the populated test project had only synthetic identities. It backed up before each API change. Each switch preserved the other container's identity, the HTTPS frontend API origin, visibility of the service information, closed registration at 100 users and all 15 database controls.

| Component | Target release | Elapsed seconds including readiness and checks |
| --- | --- | ---: |
| Frontend rollback | `aac496c9f83340829ca1f6f58bea0e60` | 42.46 |
| API rollback | `aac496c9f83340829ca1f6f58bea0e60` | 174.99 |
| API reactivation | `f54d58890e294a0780449a6f8372058a` | 160.85 |
| Frontend reactivation | `f54d58890e294a0780449a6f8372058a` | 39.10 |

The active pair returned to the exact workload image IDs. All 31,836 events, 31,838 revisions, 30,445 postings and eight invoices survived every switch. A fresh member session confirmed the −21,990.00 statement account position. A different user received 404. This drill covered deliberate same-schema switches and local readiness. It does not prove a production migration, automatic failover or all interactions in previously open browser tabs.

To repeat after a successful sustained run, use `python scripts/qualify-rollout.py --context $context --earlier $previous` where the two arguments refer to separate recorded synthetic projects. Keep the earlier stack stopped. Complete this drill before testing deletion.

### Final recovery and retention

After reactivation, snapshot `9e22d1a976df4e86ed6aeab26cc6cc4e11cf1c50637bf47b2090199b9af1fc11` held a verified 13,867,563-byte dump. The 35-day retention check read and verified the repository. All snapshots were recent and none expired. A synthetic user without workspaces was then deleted through the API and immediately lost session access.

The first restore could not allocate another Docker network. The partial replica was stopped. Two empty networks belonging to an earlier stopped replica were released without deleting containers, volumes or backups. The second attempt used `finance-m19-6369983f`. The snapshot was 527.54 seconds old at its start. The successful attempt took 126.37 seconds through readiness, excluding the initial provisioning failure and remediation. Both attempts together took about five minutes. Check local address capacity before another rehearsal. Stopping a Compose project can leave unused subnets reserved.

All 15 controls matched the snapshot before deletion reconciliation. Only the identity count changed afterward, from 100 to 99. The retired username, session metadata and Spring sessions were absent. All 31,836 events, 31,838 revisions, 30,445 postings, 2,000 distinct imported events and eight invoices remained. Net postings were −1,978,893.82, absolute postings 2,082,313.82 and the report control sum 2,083,473.82. Household obligations summed to zero and invoices still had 686,100.00 outstanding. All rehearsal containers were stopped and the empty temporary restore networks released. This recovery used the same physical host.

## Running in separate sessions

Allow about 30 minutes, one minute and two hours respectively, plus startup and reconciliation. The computer, Docker services and workload process must stay active for each timed interval. The workload does not require an open browser. Before stepping away, wait for the completed phase report and process exit. A `-samples.json` file by itself is only a checkpoint.

Run the following commands in order if separate sessions are preferable. Each invocation reuses earlier successful phases from this candidate. When running all three together, use the single `sustained` command in the next section. The combined run reuses the same active logins.

```powershell
python scripts/qualify-scale.py sustained --through mixed --context $context
python scripts/qualify-scale.py sustained --through burst --context $context
python scripts/qualify-scale.py sustained --through soak --context $context
```

Collect each phase's metrics before stopping services. Append `--collect-metrics` to a sustained command to collect the reports for newly completed phases automatically after the timed work. If a monitoring query fails, repeat just the corresponding metrics command using the saved sample timestamps. Resume the original project with the same images and monitoring. Allow the normal login limit to reset between separate launches. A 60-second gap between any actor's actions, a missing actor, a short run or an inconsistent clock prevents qualification. The runner verifies the candidate, duration, errors, actors, sample counts and reconciliation before reusing a completed phase. Never add together fragments of an interrupted endurance test. Keep partial reports and failed results for review.

To repeat with clean data and the same paired images, stop monitoring and the old application, run `python scripts/rehearsal.py fresh --context $context` and set `$context` to the newly printed directory. This initializes fresh volumes and credentials without changing the original database. Run the local start and trust steps before seeding. The new project has a different identifier even when the exact application images are reused.

## Repeat with a new candidate

Start with the [pilot prerequisites and build process](m21-verification.md#reproduction). Use a new project and current verified artifacts. Run the three journeys first, reserving the statement account and the maximum import for the mixed run. The scale fixture refuses an unexpected user count, existing migration or different synthetic identity set. The generated accounts share a random test-only password inside the isolated database. Keep the rehearsal context and all detailed measurements private.

```powershell
python scripts/qualify-local.py --context $context --scenario personal --scenario household --scenario freelance
node scripts/qualification/browser.mjs (Split-Path -Leaf $context) 3 --lost-response
python scripts/qualify-failures.py preview --context $context
python scripts/qualify-failures.py storage --context $context
python scripts/qualify-failures.py mail --context $context
python scripts/qualify-failures.py postgres --context $context
python scripts/qualify-failures.py api --context $context
python scripts/qualify-scale.py seed --context $context
python scripts/qualify-scale.py limits --context $context
python scripts/monitor-local.py start --context $context
python scripts/qualify-scale.py pilot --context $context
python scripts/qualify-scale.py sustained --context $context
python scripts/qualify-metrics.py mixed --context $context
python scripts/qualify-metrics.py burst --context $context
python scripts/qualify-metrics.py soak --context $context
```

Allow the normal login window to clear after the setup and interruption drills. Keep other heavy suites off the host during the sustained measurement. The sustained command retains the 20 sessions through a 30-minute mixed phase, a 60-second burst and a two-hour soak. Only the mixed phase includes the maximum CSV file and digest batch. A separate recovery attempt reuses the original command key for uncertain writes. Any original error still fails the phase. Capture Prometheus data against the end time in the private samples file. The [scale runner](../scripts/qualify-scale.py) also exposes individual phases for diagnostics.

For the deletion test, create the local backup first, then run `python scripts/qualify-scale.py deletion --context $context`. Wait for the deletion to finish. Stop monitoring and the source stack before running the [restore procedure](deployment-operations.md) with the recorded snapshot. Compare controls before and after, check that the synthetic identity ending in `_scale21` and old sessions are absent, then stop the restored project.

For MVC observations, run a clean backend verification with `-Dfinance.observe-api=true`. The [test observer](../finance-tracker-springboot/src/test/java/com/tracker/finance/OperationObserver.java) records the approved operation ID, caller class and response status, without body, principal or path values. From the repository root run `python -m scripts.qualification.observations finance-tracker-springboot/target` against the matching successful run. Retain any missing role checks as open work.

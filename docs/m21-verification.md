# M21 integrated release qualification

**13 December 2026 · In progress · Public launch on hold**

The [qualification index](m21-coverage.md) links all 44 functional and 18 non-functional requirements, 28 financial examples and 148 application operations to the review queue. The 144 planned operations match their OpenAPI IDs, methods, paths and the planned month query. Four additional reads cover receipt listing, receipt detail, business classification and business history. An inventory match establishes contract presence only. Each operation still needs runtime authorization evidence for the relevant roles.

For the corrected build see the [final timings](m21-scale.md#final-local-workload-on-13-december), [rollback](m21-scale.md#independent-component-rollback-and-reactivation), [restore](m21-scale.md#final-recovery-and-retention) and [release decision](m21-release-review.md).

The measurements below describe the initial pilot. Follow the [subsequent candidates, failures and recovery checks](m21-scale.md) and the [observed API outcomes](m21-api-outcomes.md) for the latest results.

## Candidate and scope

| Item | Reproducible identity |
| --- | --- |
| Source | Commit `14cef7aef692f4ecc230cf38563692438af46d81` from M20 merge `fe44d7253644bb6ea81b0b606c9902e3c64ed1a6` with the M21 [Nginx change](../finance-tracker-react/nginx.conf) with file SHA-256 `a48f1d01d010d4e4e70f73e7f111b160d51d7891c6a9a5c6b58732ff9d242b43` |
| Local project and release | `finance-m19-0a30fae4` and `e5ce284d0c8c44d3bd94e1ae0f1d6b24` for both components |
| API image ID | `sha256:5dc07a408ca40f1764fbb3b80a1aa03ab61224235b641945d5485eff278b4f92` |
| Frontend image ID | `sha256:c307d157d259a60e2d4e62e42156f1a82ff567ee07a6f6a268d39bb9f4352476` |
| Application | [M20 verified assets](m20-verification.md), frontend 0.18.0, JAR SHA-256 `c059ca5b877e140d43767c777bcb6f773032fea35ba3ff8e4406a9de280bc0de` |
| Database and API | PostgreSQL schema V20, [OpenAPI](../contracts/openapi.json) SHA-256 `b0bd6c1f3ab9c9d0aa4d51b547503c1953a23e58c36495b59dc92845c3602166` |
| Hardware | Windows 11 Pro 10.0.26300, Ryzen 5 3500U, 8 logical processors, 14,621,516 KiB visible RAM. Docker Desktop engine 29.8.2 x86_64 with 8 CPUs and 7,239,487,488 bytes RAM |
| Environment | Loopback-only HTTPS, separate app and API origins, local CA, Mailpit, S3Mock and isolated volumes. The static environment label is staging. API reports local. No live infrastructure, provider accounts or real records used. |
| Review | Automated checks and local evidence review by Codex. Human acceptance and operating sign-off remain open. |

## Cross-feature results

Three synthetic adults registered and verified local email before signing in. The [runner](../scripts/qualify-local.py) checks a host-only, secure, HttpOnly, SameSite=Lax session cookie and uses separate cookie jars. The [journeys](../scripts/qualification/journeys.py) create data through the public application API. Each export checks delivery headers, visible amounts, row counts and denial of status and download to a different requester.

| Journey | Observed controls in INR | Negative checks |
| --- | --- | --- |
| Personal | 5,000 opening + 20,000 salary − 750.25 groceries = 24,249.75. A 2,000 transfer and 1,000 card purchase and repayment leave 21,249.75 bank, 2,000 wallet, zero card liability. Income 20,000, spending 1,750.25, late budget reached. Five unique events after replay. | Five invalid amounts or currencies rejected with 400. Four unauthorized requests returned 404. |
| Household | Two invited adults joined. A 1,200 grocery expense used 600 from an adult and 600 from joint funds. Joint balance 1,400. Obligations +400/−200/−200 stayed unchanged at proposal and became +200/0/−200 after confirmation and replay. Spending 1,200, two unique events. | Two unauthorized confirmations returned 403. Four membership or export checks returned 404. |
| Freelance | A 10,000 invoice settled with 9,000 cash and 1,000 withheld. Outstanding zero. Replaying the receipt left one cash event, 9,000 in the bank and 9,000 actual income. | Three other-user invoice or export checks returned 404. |

### Maximum import pilot

The [capacity scenario](../scripts/qualification/capacity.py) generated 5,242,880 bytes including a header and 2,000 distinct purchases. Two independent sessions alternated account, summary, list and search requests with 1.5 seconds of think time. Browser checks and refreshed image scans also overlapped part of this run. The time to the first usable page was **5,680 ms including upload** and 4,073 ms from the start of mapping. All 2,000 rows were ready with zero review items and zero change to the account.

The same confirmation was sent twice with one idempotency key. Completion took **241,349 ms** from the first submission. The account ended at −21,990.00 with zero income and 21,990.00 spending. All 2,000 event IDs were unique. Every exported title and amount matched the input. There were no failed rows or unexpected HTTP statuses. The two expected 404 responses protected the export.

| Loopback reader | Successful reads | p50 ms | p95 ms | p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Personal | 145 | 77.3 | 969.3 | 2,003.3 |
| Household | 145 | 72.1 | 964.5 | 1,915.9 |

These nearest-rank timings include a fresh HTTPS connection per request. The run exceeded four minutes for commitment, which merits investigation. The 60-second requirement applies to preview. A two-reader pilot leaves full mixed-load and memory acceptance open.

### Browser observations and delivery defect

The initial household route reported 512,082 same-origin bytes with Chromium Resource Timing. A first attempt enabling gzip in the existing asset location still delivered no gzip and missed the immutable cache policy. The generic Nginx extension rule took precedence. The candidate now matches assets before that rule, after hidden/configuration exclusions. Only static JS and CSS over the configured size threshold need compression. The retest checked gzip, Vary, cache directives and CSP, plus an uncached 404 for a missing chunk.

The build report estimated 139,338 gzip JS bytes, 2,649 CSS bytes and 142,798 initial resource bytes. The largest lazy route was the import page at 32,789 gzip bytes. The [browser checks](../scripts/qualification/browser.mjs) additionally use Chromium protocol totals for both origins through network idle, before accessibility analysis. These figures and Resource Timing use different header accounting. The latter is useful for consistent before/after comparisons.

| Route | Same-origin bytes before → after | Desktop total bytes / ready ms | Emulated phone total bytes / ready ms |
| --- | ---: | ---: | ---: |
| Accounts | 495,349 → 167,803 | 167,975 / 1,965 | 167,951 / 2,253 |
| Invoice | 500,438 → 170,037 | 169,578 / 13,225 | 169,506 / 2,097 |
| Household | 512,082 → 174,185 | 171,872 / 7,117 | 171,826 / 2,036 |

One observation per cell during other local work. All transfer totals were within 500 KiB. Two desktop timings exceeded three seconds. The import and image scans were active during the browser run. Their individual contribution is unknown.

After the import and scans ended, a second browser run measured three samples per route and profile. Maximum transfer was 171,826 bytes. Every follow-up sample was below three seconds.

| Route | Desktop ready ms | Emulated phone ready ms |
| --- | --- | --- |
| Accounts | 1,987 / 2,035 / 1,988 | 1,909 / 1,888 / 1,899 |
| Invoice | 1,918 / 1,983 / 1,943 | 1,868 / 1,894 / 1,922 |
| Household | 1,899 / 1,926 / 1,932 | 1,899 / 1,907 / 1,995 |

Chromium 156.0.8078.4, desktop 1,280 CSS pixels and emulated Pixel 7 at 412 CSS pixels. Network emulation set 10 Mbps down, 2 Mbps up and 150 ms latency. Timings start before navigation and end when financial assertions complete on a signed-in, cache-disabled page. Connections may be reused. These are separate observations, too few to establish launch p95. No physical Android device or actual screen reader was used.

The final two runs produced 24 route observations. All displayed the expected values with no horizontal overflow, automated axe violations under the selected tags, CSP violations or script errors. Both profiles also exercised keyboard movement from identifier to password, Enter to submit, restricted household controls and two-tab sign-out. Detailed observations are in the private reports `m21-browser-1797071025100.json` and `m21-browser-1797071273935.json`. The first browser test initially expected an ASCII minus and was corrected to recognize the UI’s actual minus sign. The measurement code now handles repeated HTTP headers and distinguishes harness errors from completed samples.

### Local regression and security checks

- All 39 Python tests passed, including ten qualification checks for inventory drift, CSV controls, percentiles, loopback restrictions and artifact changes. Operations CI discovers them in [the test directory](../scripts/tests/test_qualification.py).
- Trivy 0.76.1 reported zero high or critical findings for both final image IDs using the refreshed vulnerability database dated 12 December 2026 07:06 UTC and Java database dated 11 December 2026 01:00 UTC. Private reports are `.artifacts/m21-updated-api-scan.json` and `.artifacts/m21-updated-frontend-scan.json`. These checks cover installed packages and identified dependencies. Source, lower-severity dependency review and manual access testing remain separate.
- The final public service preflight waits up to two minutes for a newly started proxy to reach the API after an earlier startup returned 503. No timed business request is retried automatically. Earlier projects `finance-m19-42b17902` and `finance-m19-bf57015e` were separate diagnostic runs before the routing fix. Their import previews took 5,147 and 4,425 ms, with commits of 167,970 and 176,622 ms respectively. Keep their measurements separate from final-candidate results.

## Reproduction

Use a fresh, synthetic [container rehearsal](deployment-operations.md), the pinned tools, installed frontend test dependencies and Chromium. Run from the project root. This run used the retained M20 JAR and the configured M20 web directory directly. For a rebuild, configure a new verified dist using the staging command in the runbook and substitute its path. Record new hashes. In PowerShell the following uses the project paths printed by init.

```powershell
python scripts/qualification/inventory.py
python -m unittest discover -s scripts/tests
node scripts/verify-docs.mjs
$context = (python scripts/rehearsal.py init | Select-Object -Last 1)
$project = Split-Path -Leaf $context
python scripts/rehearsal.py build --context $context --jar .artifacts/m20-final/target/finance-tracker-springboot-0.0.1-SNAPSHOT.jar --frontend .artifacts/m20-web
python scripts/rehearsal.py start --context $context
python scripts/rehearsal.py trust --context $context
python scripts/qualify-local.py --context $context
node scripts/qualification/browser.mjs $project 3
python scripts/rehearsal.py stop --context $context
```

For the overlapping measurement, run the browser once in another terminal while the maximum import is committing. Keep the same project and set `PLAYWRIGHT_BROWSERS_PATH` to the installed browser directory if needed. For the image checks, refresh the scanner database, record the DB timestamp and run `trivy image --skip-version-check --image-src docker --skip-db-update --skip-java-db-update --offline-scan --scanners vuln --severity HIGH,CRITICAL --exit-code 1 --format json --output <private-report-path> <image-id>` on each exact image. Recheck the recorded image ID against the report.

Use `--scenario personal`, `--scenario household` and `--scenario freelance` on separate invocations if needed. Run `--scenario maximum_csv` after personal and household. Successful scenario results are single-use. A failure after financial mutations requires a new rehearsal to repeat the affected sequence safely. Browser observations can be repeated on the same completed fixture. Keep `m21-fixture.json` private because it contains synthetic credentials. Never commit the local context, export contents, operational keys or raw scans. Stop only the project under test, preserving its volumes and evidence.

## Remaining release gates

1. Finish the [financial case and operation review](m21-coverage.md). Prioritize replay after correction, multi-party concurrency, time boundaries, deleted identities, receipts reused across imports and private data in shared histories. For each operation record identity state, workspace role, ownership, expected result, actual result, side effects and test reference. Include unauthenticated, unverified, revoked, removed, other-workspace and stale-session states where relevant. Retest the exact candidate after changes and keep every observed error.
2. The [full local workload](m21-scale.md#final-local-workload-on-13-december) passed on the search correction candidate. Repeat representative traffic on the intended infrastructure when authorized. Record physical Android cold and warm routes, search and save-to-total times, p50/p95/p99, errors and web vitals.
3. Review the [interruption evidence](m21-scale.md#browser-and-interruption-checks), [independent rollback](m21-scale.md#independent-component-rollback-and-reactivation) and [final recovery](m21-scale.md#final-recovery-and-retention) with the worker lease and replay tests. The release environment still needs independent recovery and operational checks. [M19 drills](m19-verification.md) and [M20 migration](m20-verification.md) provide previous evidence. Live data inventory and eligibility remain unresolved.
4. Complete manual security and accessibility review including keyboard-only operation, actual screen readers and a physical mid-range Android device. Verify truthful policy, help, support, limits, notices, monitoring and provider details. The revised [homepage](../finance-tracker-react/src/features/service/HomePage.tsx) describes the implemented tools and identifies the preview. Check the deployed service information before public registration.
5. Obtain real provider and operator evidence covering approved origins, DNS, TLS, encryption, independent key recovery, off-host backups and timed restore, external alerts, uptime accounting, billing and the INR 4,000 monthly ceiling including taxes and reserve. Hosted work is outside the current local-only direction. Keep M22 blocked pending evidence and owner approval.

### Representative trial protocol

No participants have been tested. Use five consenting adults spanning all three segments, for example two individuals, two household users and one freelancer. Supply synthetic amounts and access to a test mailbox. Start each participant at registration. Give the goal and no steps. Count success only when the person completes onboarding and the assigned task without coaching and can identify the resulting amount. Record anonymous participant number, segment, device, result, assistance, elapsed time and blockers. Require at least four of five successes and review failures individually. Do not collect personal financial data.

| Segment | Unassisted task | Evidence of success |
| --- | --- | --- |
| Individual | Record groceries of 750.25 against a 1,000 category budget | Find 249.75 remaining |
| Household | Join the prepared household and record a 600 expense paid by one of two equal participants | Identify who owes 300 and which member must confirm settlement |
| Freelancer | Record 9,000 cash and 1,000 withholding against a 10,000 invoice | Identify zero outstanding and 9,000 received |

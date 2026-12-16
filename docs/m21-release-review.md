# M21 release decision

**Hold public registration.** Review date 13 December 2026. Work is restricted to local containers with synthetic records. The owner has supplied no user-trial, physical-device, live-host or cost evidence. This record covers what was checked, what is still missing and what would change the decision.

Use the [candidate and measurements](m21-scale.md#search-correction-candidate), [44 requirements and 28 financial examples](m21-coverage.md), [API observations](m21-api-outcomes.md), [acceptance criteria](08-verification-and-migration.md) and [operations runbook](deployment-operations.md). The application revision identifies the tested code. Later changes to reporting or documentation do not replace the tested binaries.

## Release gates

| Gate | Local evidence | Evidence still needed for launch |
| --- | --- | --- |
| NFR-01 Money correctness | Personal, household, freelance, correction, receipt and export controls reconciled across representative journeys. | Complete the case-by-case comparison of all 28 fixtures, including history and edge conditions. |
| NFR-02 Isolation | 147 operations observed in controller tests. The deletion preview was exercised separately over HTTPS. Cross-user tests include exports, edits and shared obligations. | Close every applicable role, identity state and resource ownership combination, including jobs and downloads. |
| NFR-03 Sessions | Local TLS origins, revocation after process restart, verification, CSRF and reauthentication tests. | Repeat at the approved production origins with the live browser and proxy configuration. |
| NFR-04 Data protection | Verified loopback TLS, encrypted files, local encrypted backup and synthetic restore. Cached image scans cover high and critical findings. | Current infrastructure scans, release inventory, manual redaction review, host encryption and recovery of keys held independently. |
| NFR-05 Usability | [Trial tasks and scoring](m21-verification.md#representative-trial-protocol) prepared. Zero participants tested. | Five consenting adults covering the three segments. At least four must finish onboarding and their task unaided. |
| NFR-06 Accessibility | Automated desktop and mobile checks, keyboard sign-in and cross-tab checks. | Keyboard-only journeys, real screen readers and manual WCAG 2.2 AA review. |
| NFR-07 End-user latency | Throttled Chromium and emulated phone route observations plus server measurements. | Physical mid-range Android model, OS, browser, cold and warm routes, search and save through refreshed totals. Include failures and p50/p95/p99. |
| NFR-08 Import | Passed the [local load check](m21-scale.md#final-local-workload-on-13-december). The 5 MiB preview took 3.865 seconds. Duplicate confirmation created exactly 2,000 rows with matching exported amounts. | Verify resource limits on the release host. The 60-second objective applies to preview. Full posting took 260.447 seconds. |
| NFR-09 Availability | Local probes, Prometheus and receipt sink. | Independent external probes, notification to the operator, and a 99.5% availability report including maintenance and monitoring gaps. |
| NFR-10 Recovery | [Final local restore](m21-scale.md#final-recovery-and-retention) verified checksums, identity suppression and financial controls. The first attempt needed local network capacity remediation. | Timed restore on another host with independent credentials, manifest and keys. Demonstrate recovery point within 24 hours and restoration within eight hours. |
| NFR-11 Failure recovery | Interrupted save, provider outages, database restart, API kill, stale edits, import interruption and lease tests. The revised search passed the full repeat with zero errors in 27,981 actions. | Repeat relevant operational failure checks with actual providers and confirm operator recovery. |
| NFR-12 Capacity | Registration 101 denied. Two 20-account ledgers each held 10,000 events and remained correctable and exportable. | Qualify sustained performance on release infrastructure and confirm the budget supports the registration cap. |
| NFR-13 Operations | [Disk and alert rehearsal](m21-scale.md#isolated-operations-alarms) observed seven firing and resolution pairs. | Validate actual owner delivery for API, database, job, backup, quota, retention and cost failures. Record responses and escalation contacts privately. |
| NFR-14 Release quality | Regression suites, incident record and traceability index retained. | Resolve and retest remaining failures. Review the account, sharing and privacy boundaries and close unsupported acceptance claims. |
| NFR-15 Deployment | [Independent component rollback and reactivation](m21-scale.md#independent-component-rollback-and-reactivation) verified unchanged controls, service discovery, container isolation and private account access. | Verify prior open tabs, protected registry promotion, rollback and recovery on the actual host. |
| NFR-16 Web performance | Build and transfer limits, compression, cache checks and repeated browser readings. | Review live origin web vitals and physical-device results against the agreed thresholds. |
| NFR-17 Deletion | Old snapshot recovery excluded a subsequently deleted account and invalidated previous sessions. | Check scheduled expiry, shared pseudonymization and manifest replication across real storage and backup locations. |
| NFR-18 Operating cost | Synthetic forecasts exercised alert thresholds. No provider bill or quote is on file. | Verify price, taxes, storage, bandwidth, service quotas and reserve against ₹4,000 per month. |

## M22 handoff

Keep M22 blocked until all release gates have supporting evidence, the operator confirms support coverage and the owner authorizes deployment. Resolve whether any real legacy records must be preserved before selecting a cutover path. Do not connect real financial data to the synthetic rehearsal.

The release record should identify the exact image digests, configuration and migration versions, operator, rollback target, live origins, readiness results and initial registration state. Verify access, a synthetic financial journey, backup scheduling, alert delivery, limits and public policy information before opening registration. Record the first observed scheduled backup, monitoring coverage, quota checks and any rollback. Keep credentials and personal financial data out of the evidence files.

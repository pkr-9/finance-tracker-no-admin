# M01 verification record

Status: implementation and all local verification complete, 30 October 2026. Hosted workflow execution remains unrun; M01 is IN_REVIEW for that acceptance condition. The user subsequently directed development to proceed with M02 while retaining this distinction.

## Baseline and isolation

The parent source baseline was `acf9ce3c67dda021df720d8993435ca8c41035d6`; application gitlink references were frontend `f3b33c3a2e1d09a7b5fa739b28a0447faabe35cb` and backend `299e2f20acad8b1cd6ad1d6f2c67e81e90537f74`. Their nested repositories and `.gitmodules` were absent. M01 converts the existing source folders to tracked files; the gitlink removals are staged and application files have intent-to-add entries. No source file was deleted by that index repair, and no commit or push was made.

Initial installed tools: Node 24.1.0/npm 11.2.0, Temurin Java 25.0.4.1, no Maven executable, Docker Desktop installed but stopped. Verified project-local Node 24.22.2/npm 11.19.1, Maven 3.9.16 and Temurin 21.0.13+9 were obtained from publisher releases and checked against official SHA-256/SHA-512 checksums. Docker Desktop was started; server 29.8.2 runs Linux containers. Download caches/build logs are ignored under `.tools/` and `.artifacts/`.

No live API, existing database, bank data, cloud account or deployed environment was inspected. Whether historical live data exists remains ENV-02. All database evidence uses synthetic data in Testcontainers. Unit/browser requests are intercepted locally.

## Executed results

| Check | Observed result |
| --- | --- |
| Original frontend `npm run build` | PASS with installed Vite 6.4.5; JS 963.12 kB raw / 281.13 kB gzip; CSS 61.34 / 10.17 kB; large-chunk warning |
| Original frontend `npm run lint` | FAIL: 24 errors and one warning; unsafe catch/tooltip types, unused bindings and effect dependency |
| Original backend Maven `clean verify`, before new tests/Boot upgrade | PASS on JDK 21, compiling release 17; no tests existed, so this was build evidence only |
| Legacy backend with new characterization harness, before Boot upgrade | PASS: 7 tests, zero failures/errors/skips, PostgreSQL 17.11; register/login/profile, ownership, transaction dates/money, monthly totals, budget month/spent gap, recurrence calendar and implemented OpenAPI export |
| Upgraded frontend `npm run verify` | PASS: lint with zero warnings, TypeScript, 14 unit/component tests, build; Vitest's two explicitly scoped files have 100% line/branch coverage |
| Upgraded frontend build | JS 903.52 kB raw / 265.44 kB gzip; CSS 61.24 / 10.17 kB; large-chunk warning remains assigned to M03 |
| npm dependency audit after install | Zero reported vulnerabilities at the time of that run |
| Tooling tests | PASS: six tests for canonicalization, missing/duplicate API ownership, dependency inventory validation, advisory mapping and failed/incomplete/network result handling |
| Final frontend clean install / browser tests | PASS: `npm ci`, complete `verify`, and four desktop/mobile Chromium cases on the final supported dependency lockfile |
| Backend clean `verify` | PASS: 16 unit/architecture tests and 7 PostgreSQL integration tests; zero failures/errors/skips; scoped JaCoCo gates pass |
| Backend coverage | Analytics 56/56 lines and 11/12 branches; transaction service 25/25 lines and 6/6 branches; JWT provider 17/17 lines (no conditional branches counted by JaCoCo) |
| Implemented contract/type generation | PASS: 21 OpenAPI 3.1 operations; fresh export matches snapshot; repeated TypeScript generation has identical SHA-256; 142 target operations remain separate |
| Compatibility gate | PASS: pinned oasdiff 1.35.0 accepts unchanged schema and exits 1 when a GET operation is removed from a synthetic copy |
| Workflow validation | PASS: actionlint 1.7.12 validates all four authored workflows |
| Documentation / whitespace | PASS: local file/anchor links, 23 module entries, 142 operation owners, toolchain/image pins and `git diff --check` |
| Frontend container | PASS: independent clean Linux install/build; temporary localhost `/transactions` returns HTTP 200 with SPA shell; test container stopped |
| Backend container | PASS: independent Java 21 wrapper build with 16 tests; runtime user `10001:10001`, readable application JAR and Java 21.0.13 confirmed without starting the app |
| Backend SBOM | PASS: CycloneDX inventory of 107 non-test dependencies; explicit execution output verified at `target/bom.json` after correcting inherited Boot plugin output configuration |
| Backend dependency gate | PASS: OSV batch lookup on 30 October 2026 reports zero known advisories for 107 resolved Maven dependencies; malformed/incomplete/offline responses fail the gate |
| Repository secret scan | PASS: Trivy 0.76.1, zero findings; caches/build output excluded |
| Trivy vulnerability database download | NOT COMPLETED: default mirror stalled; official GHCR download timed out after ten minutes. This is not counted as a passing vulnerability scan. The active dependency gate uses tested OSV lookups instead |
| Hosted GitHub Actions | Not run; no commit/push or remote workflow execution requested |

Baseline commands and verbose logs were captured locally in `.artifacts/backend-original-baseline.log` and `.artifacts/backend-legacy-characterization.log`. Those ignored logs are diagnostic convenience, not durable CI artifact links. This sanitized record and executable fixtures/tests are the durable handoff.

## Scope and interpretation

The deterministic clock seam preserves the original server-default timezone behavior while allowing fixed-date recurrence tests. Boot compatibility changes preserve the legacy API rather than introducing target feature stubs. Lint fixes narrow error handling and tooltip types; API origin defaults to localhost so tests cannot accidentally call the old hosted service.

Coverage is scoped honestly: frontend gates cover the error boundary and transaction adapter; backend gates cover analytics, transaction service and JWT provider. Reports may include other files, but no whole-project coverage target or security certification is claimed. ArchUnit initially checks controller/repository separation and service/controller separation; target module boundary rules grow with M02 onward.

Legacy defects remain assigned to their owning modules: failed transaction fetch leaves loading true (M03), localStorage JWT and incomplete recovery/sign-out flows (M04), numeric money and mutable transactions (M07), monthly expense field mismatch and misleading net-worth label (M08), initial budget spent value (M09), and runtime database/logging settings (M02). Characterization tests make these visible without treating them as launch-ready behavior.

## Final verification and handoff

All local checks required by the authored workflows have passing evidence. The full frontend sequence is recorded in `.artifacts/frontend-final-ci.log`; backend clean verification is in `.artifacts/backend-final-verify.log`; the separately corrected SBOM output check is in `.artifacts/backend-sbom.log`. Both container build logs, positive/negative contract fixtures and scanner results are under `.artifacts/`. These files are ignored, not permanent hosted artifact links.

The M01 source/configuration fingerprint is `5de214e050a7119c3123f05be38b3cc0981c01ced355925a04d93496bc0d1016` (169 files; text line endings normalized). It predates M02 work. No commit, push, production deployment, real-data migration or hosted CI run was performed. The [status handoff](module-status.md) records the pending hosted review and the user-directed transition to M02.

Compatibility fixes verified along the way include the Security 7 provider constructor, JJWT parser/signature calls, Boot 4 MVC/security test starters, explicit MSW 3 unhandled-frame policy, Recharts 3 tooltip types, and form initialization without effects. All ESLint recommended rules remain enabled. Supported frontend versions replace the initially discovered unsupported ESLint 9/Recharts 2 pins.

The Maven wrapper checks the ZIP distribution on both operating systems; the backend builder installs `unzip` so the wrapper cannot silently switch to a tar archive with a different checksum. Both application Dockerfiles and the oasdiff image use verified immutable digests. The runtime backend uses a non-root UID. Production container security assessment remains M19/M21 work.

The initial backend dependency check uses the [OSV batch API](https://google.github.io/osv.dev/post-v1-querybatch/), sending only dependency names/versions from the generated inventory. It fails on any reported advisory rather than silently guessing severity. This is database-specific evidence, not a claim that unknown vulnerabilities do not exist. Trivy remains the repository secret scanner.

Primary compatibility references: [Spring Boot migration guide](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide), [springdoc 3.2 release](https://github.com/springdoc/springdoc-openapi/releases/tag/v3.2.0), [Testcontainers PostgreSQL](https://java.testcontainers.org/modules/databases/postgres/), [Vite migration guide](https://vite.dev/guide/migration). Exact package patches were additionally verified against publisher registries and exercised by the builds.

See [development commands](development.md) for repeatable local validation. Record actual hosted run references before closing M01's remaining review condition; the later user instruction to proceed with M02 does not turn an unrun workflow into a passing result.

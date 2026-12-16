# Repository synchronization and dependency review

Completed 27 November 2026. The user authorized merging compatible PRs, preserving all existing code, and committing/pushing each successfully completed module in future. M16 has not started.

## Preservation and module baseline

Before integration, 581 tracked/untracked working-tree files and the complete Git history were backed up locally under `.artifacts/repository-sync-20261126`. M15 was committed as `c9e81f95a13f7e310b7999c6222d43c651594041` and published through PR #16, including V14.1 and all module tests/documentation.

Hosted clean installation exposed stale lockfile entries for ESLint and its config helpers. Commit `58f53522da2251cf3f709167c66ee1b7ac717127` regenerated the lockfile from the pinned manifest and added an early consistency check. The full hosted frontend suite then passed 88 unit tests and all 156 browser cases in one run. All four M15 workflows passed before merge. M15 is DONE; historical M01–M14 review records were not bulk relabeled.

Compared with the preserved M15 commit, the final application revision `25ea6382248c0ee287b349af97ab2f16a6cf7915` changes only two CI workflow files, the frontend Dockerfile, package manifest/lockfile, backend POM and the lockfile consistency checker. Frontend source/browser tests, backend source/tests/migrations and API contracts are unchanged. No reset, force-push or removal of developed code was performed.

The original local `.classpath`, `.project`, `.factorypath` and `open_prs.json` were checked against the backup's SHA-256 manifest and preserved outside the module/dependency commits. Ignored local secrets, caches and test artifacts were not uploaded.

## Actual merge order and hosted evidence

Every listed PR had all four workflows successful at its inspected head before merging. Merge calls supplied the expected head SHA. Checks listed here are the final PR runs, not stale runs from earlier failing heads.

| PR | Accepted change | Merge commit | Successful hosted workflows |
| --- | --- | --- | --- |
| [#16](https://github.com/pkr-9/personal-finance-tracker/pull/16) | M15 and clean-install baseline | `31e5b89800c798517e0ffc36f1c4f8bbd4a7d4df` | [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854301334), [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854299001), [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854299004), [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854299077) |
| [#15](https://github.com/pkr-9/personal-finance-tracker/pull/15) | setup-java 6.3.0; compiler annotations retained | `4b77da45a0a4c6f1934deeb401e6691b75c9b278` | [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887323500), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887323452), [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887323526), [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887323346) |
| [#6](https://github.com/pkr-9/personal-finance-tracker/pull/6) | Maven Enforcer 3.7.0; toolchain pins retained | `4fdddabaae7b5b3eeeb6f588af96786f533d0d11` | [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854597065), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854596998), [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854597066), [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854597058) |
| [#9](https://github.com/pkr-9/personal-finance-tracker/pull/9) | JaCoCo 0.8.16; twelve gates retained | `a34e3b079b3e8462483e28e158e1d119fd8fc5fb` | [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854631363), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854631577), [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854631652), [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854631560) |
| [#3](https://github.com/pkr-9/personal-finance-tracker/pull/3) | globals 17.14.0; ESLint 10.15.0 preserved | `350cf089b6b164766e34b83d67972a4e550e87da` | [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887483671), [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887483642), [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887483654), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887483686) |
| [#8](https://github.com/pkr-9/personal-finance-tracker/pull/8) | CycloneDX 2.9.3 in POM and security CI | `6b8d5cb630e6eba928e053812a90875da837b369` | [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854790041), [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854789813), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854789730), [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45854789754) |
| [#14](https://github.com/pkr-9/personal-finance-tracker/pull/14) | Patched NGINX stable-alpine digest | `f050fa8f53a9b9a6cd5b48d92c47f9bf262980c1` | [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887954824), [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887954740), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887954776), [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45887954707) |
| [#7](https://github.com/pkr-9/personal-finance-tracker/pull/7) | AWS S3 and URL-connection client 2.57.7 | `25ea6382248c0ee287b349af97ab2f16a6cf7915` | [Initial security checks](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45888378576), [Contracts and documentation CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45888378545), [Frontend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45888378511), [Backend CI](https://github.com/pkr-9/personal-finance-tracker/actions/runs/45888378573) |

The original PR #3 lockfile also carried stale ESLint changes. Its refresh retained ESLint 10.15.0 and changed only globals. PR #8 was amended to update the explicit CycloneDX invocation in security CI. PR #7 was amended to align both SDK modules with one version property; its conflict with JaCoCo was resolved by retaining both changes. Java 21, Node 24.22.2 and Maven 3.9.16 remain pinned.

## Container and packaged acceptance

The original proposed NGINX digest `caf4e1e032a20f9c3c5e28fc7f25ffd768ad8677b4975c54193075997b3a97e3` contained HIGH `CVE-2026-86144` in libxml2 2.13.9-r2 (fixed in r3). PR #14 was amended to official stable-alpine digest `8eb04fe3b385090e9aa02961f77398ad09b6bf33ab07f6669a5bb7acce22c0d3`. Trivy reported zero HIGH/CRITICAL findings for that replacement on 27 November. This is a dated vulnerability result, not a guarantee against future findings.

The full Docker build passed with the pinned Node/npm baseline and patched NGINX runtime. Container acceptance checked direct SPA routes, runtime configuration, no-store/no-cache/immutable cache policies, security headers, JavaScript MIME type, missing-asset 404 and dotfile denial.

A combined backend package containing Enforcer 3.7.0, JaCoCo 0.8.16, CycloneDX 2.9.3 and both AWS SDK modules at 2.57.7 ran against a dedicated synthetic PostgreSQL database, Mailpit and S3Mock. The real browser workflow through the NGINX frontend passed encrypted upload, explicit mapping, asynchronous preview/commit, unchanged balance before confirmation, exact final cash/report totals, source navigation and guarded undo. The final main backend POM/source matched that packaged input exactly. Packaging itself skipped tests; the passing hosted test runs above provide test evidence.

| Local evidence under `.artifacts/` | Result |
| --- | --- |
| `pr14-patched-scan.json` | Zero HIGH/CRITICAL runtime-image findings |
| `pr14-patched-build.log` | Full frontend Docker build and bundle budgets passed |
| `pr-container-smoke.json`, `pr-container-smoke.log` | Seven container behavior checks passed |
| `pr-combined-package.log` | Combined backend package built successfully |
| `pr-packaged-import-smoke.log` | Real encrypted import/undo workflow passed |
| `pr-live-cleanup.log` | Task services stopped, volumes preserved |

Combined JAR SHA-256: `f364df4f3b62ff0f3cff030cec0b39dbd180aebb0db6fadc1bf50e833bde07ba`. Local patched frontend image: `sha256:a88c2afbec8dbf7f452a9fc622777719651f0fdc355dd4fdae582a3e05768ea7`.

## PRs deliberately left open

| PR | Reason |
| --- | --- |
| #1: Java 24 | Conflicts with the Java 21 Enforcer range; requires a coordinated runtime/build migration |
| #2: Node 26 types; #13: Node 26 image | Must align runtime, types, exact engines, Node version file and toolchain together |
| #10: Maven 3.10.0 | Requires wrapper URL/checksum, Enforcer range and toolchain changes together |
| #11: TypeScript 7 | Current typescript-eslint peer range excludes TypeScript 7 |
| #4: resolvers 7; #5: lucide-react 1 | Consumers currently live in the legacy tree; assess alongside retention/removal rather than silently upgrading them |

No public deployment was performed. Production operations, recovery and mixed-load launch qualification remain with their planned modules. The standing repository-update preference is recorded near the start of [module status](module-status.md).

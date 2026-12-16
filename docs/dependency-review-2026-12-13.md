# Dependency pull requests on 13 December 2026

[GitHub listed 11 open pull requests](https://github.com/pkr-9/personal-finance-tracker/pulls?q=is%3Apr+is%3Aopen), all targeting `main`. Its head was [fe44d72](https://github.com/pkr-9/personal-finance-tracker/commit/fe44d7253644bb6ea81b0b606c9902e3c64ed1a6), the M20 merge. The M21 work was on the local branch `codex/m21-release-qualification`. This review changed no remote branch, pull request or dependency. See the [November integration record](repository-sync-2026-11-27.md) for earlier decisions. Use GitHub for the current queue.

The table records the pull request head, workflows returned for that head and GitHub's mergeability flag at review time. A passing workflow on an older base cannot qualify a combination with M21. The [local workload](m21-scale.md#search-correction-candidate) applies to the recorded application images only.

## Recommended order

Keep the tested M21 revision identifiable. Review its application fixes separately from dependency changes. Once the intended integration base is clear, refresh each candidate against that base, check the diff and rerun the applicable checks before merging. Recheck the base after each merge. A confirmed urgent security fix warrants separate prioritization.

| Order | PR and head | Checks passed | Mergeable | Review before integration |
| --- | --- | --- | --- | --- |
| 1 | [#21 axe Playwright 4.14.1](https://github.com/pkr-9/personal-finance-tracker/pull/21) · `c44dd34` | 5/5 | Yes | Test-only patch. Inspect the lockfile and rerun browser accessibility and regression tests. |
| 2 | [#22 springdoc 3.2.1](https://github.com/pkr-9/personal-finance-tracker/pull/22) · `ab91228` | 4/4 | Yes | Compare generated OpenAPI, compatibility report and frontend types. |
| 3 | [#23 Bouncy Castle 1.87](https://github.com/pkr-9/personal-finance-tracker/pull/23) · `de159eb` | 4/4 | Yes | Exercise password verification, login, recovery and migration fixtures with existing hashes. |
| 4 | [#24 AWS SDK 2.59.10](https://github.com/pkr-9/personal-finance-tracker/pull/24) · `58f4616` | 4/4 | Yes | Verify encrypted object round trips, interrupted imports, export downloads, expiry and deletion. |
| 5 | [#31 setup-node 7.2.0](https://github.com/pkr-9/personal-finance-tracker/pull/31) · `d129444` | 5/5 | No | Refresh the pinned action in all five affected workflows. Review permissions and the manual release path before rerunning CI. |

## Separate upgrades

| PR and head | Checks passed | Mergeable | Recommendation |
| --- | --- | --- | --- |
| [#20 Spring Boot 4.2.0](https://github.com/pkr-9/personal-finance-tracker/pull/20) · `13aa371` | 4/4 | Yes | Isolate the framework upgrade. Review the dependency graph, generated API, authentication, database integration, images and workload under the new version. |
| [#19 Maven 3.10.2](https://github.com/pkr-9/personal-finance-tracker/pull/19) · `a134e9c` | 2/4 | Yes | Backend and contracts CI failed. Align wrapper URL and checksum, Maven Enforcer and toolchain pins. Verify both wrapper scripts. |
| [#11 TypeScript 7.0.2](https://github.com/pkr-9/personal-finance-tracker/pull/11) · `e54091b` | 2/4 | Yes | Frontend and contracts CI failed. Check compiler, lint and build compatibility, clean installation, generated types and the browser suite. |
| [#13 Node image 26](https://github.com/pkr-9/personal-finance-tracker/pull/13) · `ef861ea` | 5/5 | No | Coordinate with #27, the Node version file, exact package engines, npm, CI, toolchain and image digest. |
| [#27 Node types 26](https://github.com/pkr-9/personal-finance-tracker/pull/27) · `cc894c6` | 4/4 | Yes | Keep types aligned with the Node 24 runtime until a coordinated change is tested. |
| [#1 Temurin 24](https://github.com/pkr-9/personal-finance-tracker/pull/1) · `feeeb3f` | 4/4 | No | The image-only change conflicts with Java 21 enforcement. Defer or supersede with an explicit JDK migration. |

The normal CI set now covers frontend, backend, contracts and documentation, security, and operations. Four results leave the fifth check unconfirmed. Check [toolchain pins](../toolchain.json), the [backend build](../finance-tracker-springboot/pom.xml) and [frontend engines](../finance-tracker-react/package.json). Never infer production approval from a clean merge or test count. Record the actual new revision, hosted results and any changed artifacts in the next handoff.

# Password blocklist

The backend loads the lists from `finance-tracker-springboot/src/main/resources/security/`. The [upstream list](../finance-tracker-springboot/src/main/resources/security/seclists-10k.txt), [license](../finance-tracker-springboot/src/main/resources/security/SecLists-LICENSE.txt) and [project additions](../finance-tracker-springboot/src/main/resources/security/common-passwords.txt) remain together. See [identity](identity.md) for the account workflow.

`seclists-10k.txt` is the unmodified 10,001-line `Passwords/Common-Credentials/10k-most-common.txt` from [SecLists](https://github.com/danielmiessler/SecLists/blob/master/Passwords/Common-Credentials/10k-most-common.txt), retrieved 3 November 2026 under its bundled MIT license.

SHA-256: `68782d6a4a19a4768d5f15dd66bd534e7a33055cc755411e33f16d18c50fdcce`.

`common-passwords.txt` adds project-specific and common longer phrases. Matching is local, case-insensitive and exact; passwords are never transmitted to a lookup service. The 15-character minimum already excludes most short upstream entries. This list is a baseline, not a complete corpus of every breached password. Review additions quarterly and before each public release; record source, hash, license and test changed decisions. Do not replace it through an unreviewed runtime network download.

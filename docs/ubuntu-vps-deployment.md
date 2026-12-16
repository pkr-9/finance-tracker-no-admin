# Deploy Personal Finance Tracker on one Ubuntu VPS

**Hosted builds paused on 16 December 2026.** Follow the [source-only policy](development.md#source-only-pushes). For routine changes, run local checks and push to the existing origin. Skip repository creation and stop before section 5. A source push produces no new images.

**Task 1 · 15 December 2026 · Starting checkout `codex/m21-release-qualification` at `92eaaad`**

The original deployment procedure assumes a private repository and two verified images published to GitHub Container Registry (GHCR). Send a small configuration archive from Windows over SSH. On the VPS, run Caddy, React served by Nginx, Spring Boot and PostgreSQL using Docker Compose. Run the database migrator once per schema release. You decide when to activate each release.

**The first deployment targets** a restricted HTTPS site, an API reporting `prod` and `registrationOpen: false`, a migrated empty database and a working readiness check. These are instructions for a first hosted test with synthetic data. No VPS deployment or GitHub run is recorded here.

**Upgrading an existing VPS?** Follow the [coordinated release procedure](#upgrade-an-existing-vps-to-this-package) before running the updated API. Routine restarts now preserve sessions and pending links. A [database restore](#restarts-and-restores) requires a separate recovery step.

**Registration is off by default.** Set `REGISTRATION_OPEN=true` in `/etc/finance/production.env` and recreate the API to accept signups. Set it back to `false` to close them. See [the exact commands](#enable-or-disable-user-registration) and the [public launch checklist](#12-before-anyone-uses-real-data). There is no seeded administrator or first-user password.

**Use the current ZIP as a unit.** The tested frontend build changes and proxy configuration are included. Existing installations must follow [the coordinated upgrade](#upgrade-an-existing-vps-to-this-package). Before accepting real data, finish [host operations](#12-before-anyone-uses-real-data).

### How to use this guide

| Where | Work | Sections |
| --- | --- | --- |
| Accounts | Collect the minimum credentials, choose domains and set up providers | [1](#1-credentials-and-where-they-go), [2](#2-domains-and-providers) |
| Windows | Copy clean source, check frontend delivery, create and push the new repository | [3](#3-copy-the-project-on-windows), [4](#4-add-frontend-delivery-in-the-new-copy) |
| GitHub | Run the five checks and publish two verified images | [5](#5-build-and-publish-on-github) |
| Ubuntu | Prepare the host, transfer the release, configure and start it | [6](#6-prepare-ubuntu-and-docker), [7](#7-transfer-only-the-release-files), [8](#8-configure-the-release-and-pull-images), [9](#9-create-first-install-secrets-and-database-tls), [10](#10-initialize-migrate-and-start) |
| Operator | Check HTTPS, plan backups, launch, updates and rollback | [11](#11-verify-from-the-allowed-computer), [12](#12-before-anyone-uses-real-data), [13](#13-updates-rollback-and-troubleshooting) |

The [original hosting plan](07-delivery-and-operations.md) uses Cloudflare Pages for React. This guide uses the existing [frontend release image](../finance-tracker-react/Dockerfile.release) on the VPS to meet the single-server Docker goal. The supplied [production Compose file](../infra/compose.prod.yml) only includes the database, migrator, API and API proxy. The supplied VPS overlay adds the frontend and its hostname. Neither `compose.dev.yml` nor `compose.rehearsal.yml` is suitable for an internet-facing deployment.

### Shortcut using the prepared source ZIP

If you have the accompanying `finance-vps-source-2026-12-15.zip`, it already contains the clean copy **and** the section 4 changes. The ZIP is an optional local handoff outside Git. It contains no Git history. If you prefer to build your own copy or have changed the source since this handoff, use sections 3 and 4 instead.

From the original project directory in PowerShell, extract to a new sibling directory. Adjust `$zip` if you saved the archive elsewhere. Check its hash against the handoff before extracting.

```powershell
$ErrorActionPreference = 'Stop'
$zip = Join-Path (Get-Location).Path '.artifacts\finance-vps-source-2026-12-15.zip'
Get-FileHash -Algorithm SHA256 -LiteralPath $zip
```

```powershell
$dst = Join-Path (Split-Path (Get-Location).Path -Parent) 'finance-vps'
if (Test-Path -LiteralPath $dst) { throw "Choose an unused directory" }
Expand-Archive -LiteralPath $zip -DestinationPath $dst
Set-Location -LiteralPath $dst
git init -b main
if ($LASTEXITCODE -ne 0) { throw "Git init failed" }
$files = @(git ls-files --others --exclude-standard)
if ($files.Count -ne 699 -or !(Test-Path 'infra/compose.vps.yml')) { throw "Review extraction and ignore rules" }
```

Continue at [Review, commit and push](#review-commit-and-push) in the same shell. The staged set should have 699 files including the Compose overlay. Use the SHA of **your own new commit** for GitHub promotion. The ZIP is source code for your computer. Send only the section 7 archive to the VPS.

### Files you create or change

| Location | Changes |
| --- | --- |
| New source directory | Keep the included overlays, frontend Dockerfiles, Caddyfile and six workflows together. |
| Windows, outside the repo | SSH key pair if needed, one `finance-<SHA>.tar` transfer file and private release evidence. |
| GitHub | Empty private repo, `release` environment and two GHCR packages produced by Actions. No custom deployment workflow is necessary. |
| Ubuntu | Docker APT source/key and systemd mount dependency, `/opt/finance/releases/<SHA>/`, `/etc/finance/production.env`, encrypted data and secret directories, separate deletion manifest. Sections 6–10 create the files after you provision storage. |
| Before public launch | Hosted backup, manifest replication, recovery and monitoring configuration plus a review of who can register. Section 12 identifies the gaps. |

## 1. Credentials and where they go

**For the first deployment you obtain a Resend sending key and one R2 S3 credential pair for the application.** You also need control of the domain, GitHub access, VPS SSH access and permission to pull the images. Generate the remaining secrets yourself. Never send private values to a chat, commit them, put them in the React build or pass them as Actions inputs.

| Item | Obtain or generate | Exact destination for this guide |
| --- | --- | --- |
| Local GitHub authentication | Your GitHub account with permission to create a repo and push workflows | Git Credential Manager on Windows for HTTPS, or your local GitHub SSH key. No token in the remote URL. |
| GitHub Actions publishing | GitHub issues `GITHUB_TOKEN` per job | Existing workflow requests `packages: write`. **Zero custom Actions secrets** for this approach. |
| Private GHCR pulls | GitHub personal access token **classic** with `read:packages` for an account with read access to both packages. Authorize organization SSO if applicable. | Store in your password manager. Enter at the hidden VPS login prompt in section 8. Skip for public images. [GHCR authentication](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry) |
| VPS login | Provider IP, SSH username with sudo and a dedicated SSH key | Private key on Windows, public key in the VPS user's `~/.ssh/authorized_keys`. Keep recovery console access. No GitHub-to-VPS SSH key or server Git deploy key is needed. |
| DNS and TLS | Registrar/DNS dashboard access, two owned names and a contact email | Dashboard only. Caddy uses `ACME_EMAIL` and stores its public-site certificates under `/srv/finance/data/caddy-data`. No DNS API token in this setup. |
| Resend | Verified sender and domain-scoped sending key | Address in `MAIL_FROM`. Raw API key in `/srv/finance/secrets/runtime/mail-api.key`. |
| Cloudflare R2 | Private temporary bucket, account ID, S3 Access Key ID and Secret Access Key | Endpoint and bucket in `/etc/finance/production.env`. Pair in `/srv/finance/secrets/runtime/storage.properties`. |
| PostgreSQL | Four distinct generated passwords for `postgres`, `finance_migrator`, `finance_runtime` and `finance_backup` | Section 9 writes them under `/srv/finance/secrets/{database,migration,runtime,backup}`. `finance_owner` cannot log in. |
| App cryptography | Four independent random 32-byte values | `runtime/hmac.key`, `runtime/object-keys.properties`, `runtime/deletion-keys.properties` and `runtime/support-keys.properties` under the secrets root. |
| Internal DB TLS | Dedicated CA and server certificate for Docker hostname `postgres` | `db-certificates/server.key` and `server.crt` for PostgreSQL. `db-trust/ca.crt` for API and migration. Keep the CA private key separately. |
| Disk and recovery | Encryption unlock/recovery material from host setup | Keep an independent encrypted copy off the VPS. Never in Compose or the Git repo. |
| Before real data | Separate private backup storage credentials, restic password, independent manifest replication access, monitoring credentials and alert recipient | Restricted backup/monitoring services only. Keep recovery credentials separately off-host. These services still need hosted integration in section 12. |

You do **not** need a managed database account, JWT secret, SMTP password, OAuth client, bank API key, Cloudflare global key, Pages token, Docker Hub publishing account or application admin password. The API uses server-side sessions. The production profile selects Resend and an R2 endpoint explicitly. See [application-prod.yml](../finance-tracker-springboot/src/main/resources/application-prod.yml) and [provider configuration](../finance-tracker-springboot/src/main/java/com/tracker/finance/config/ProviderConfiguration.java).

## 2. Domains and providers

1. Replace `example.com` everywhere with your domain. Use `app.example.com` and `api.example.com` under the same parent domain for the secure session cookie. Set both DNS **A** records to the VPS IPv4 address. Start with DNS-only records, including in Cloudflare. Omit AAAA for this IPv4-only example. A proxy in front of Caddy changes which client address Caddy sees.
2. Pick a stable, trusted public egress IPv4 for your testing computer or VPN. Section 4 limits both sites to that address. `203.0.113.10` represents your **computer's public IP**, `203.0.113.20` the **VPS IP**. Both are documentation placeholders. Anyone sharing an allowed network can reach the site. Keep real records out.
3. In Resend, add a dedicated sending domain such as `mail.example.com`, publish the DNS records Resend supplies and wait for verification. Create a **Sending access** key restricted to that domain. Use a matching sender such as `finance@mail.example.com`. Check actual quotas before accepting the defaults. [Resend domains](https://resend.com/docs/dashboard/domains/introduction) and [key permissions](https://resend.com/changelog/new-api-key-permissions).
4. In Cloudflare R2 create a **private** bucket such as `finance-temp-test`. Leave public access disabled. Create S3 credentials with **Object Read & Write** scoped to this bucket only. Save both values when shown. The production check requires exactly `https://ACCOUNTID.r2.cloudflarestorage.com` with a lowercase alphanumeric account ID, no trailing slash, bucket path, custom domain or jurisdiction suffix. Region is `auto`. Check storage location requirements before choosing a bucket. [R2 S3 setup](https://developers.cloudflare.com/r2/get-started/s3/) and [token scopes](https://developers.cloudflare.com/r2/api/tokens/).
5. Use separate provider credentials, storage and domains for subsequent live use. A successful API startup alone does not prove email delivery or object read/write/delete. Keep Resend link tracking disabled for account links and confirm fragments survive email delivery.

## 3. Copy the project on Windows

### Exact source selection

Copy **the tracked files plus the specific handoff additions below** in these seven directories and three root files. Include tests and hidden files. This is the source required for the current CI and future development. The smaller server selection comes in section 7.

| Include | Why |
| --- | --- |
| `.github/` | Six workflow files including manual promotion, plus Dependabot |
| `contracts/` | API inventory, snapshots and frontend type generation |
| `docs/` | CI checks the index, internal links, implementation plan and API ownership |
| `finance-tracker-react/` | React source, tests, public assets, scripts, lockfile, `.npmrc`, `.node-version`, `.env.example`, both Dockerfiles and Nginx files |
| `finance-tracker-springboot/` | Source, tests, database SQL, `pom.xml`, `.mvn/`, `mvnw`, `mvnw.cmd` and Dockerfiles. Omit `.project` and `.classpath`. |
| `infra/` | Compose files, Caddy, database configuration, image pins, helper files and monitoring definitions |
| `scripts/` | CI, release packaging, tests, operational helpers and host checks |
| `.gitattributes`, `.gitignore`, `toolchain.json` | Line endings, exclusions and pinned tools |

**Leave behind** the old `.git/`, `.artifacts/`, `.local/`, `.settings/`, `.tools/`, root `.project`, `open_prs.json`, any `financetracker.json`, `.factorypath`, IDE files, `node_modules/`, `dist/`, `target/`, coverage, test results, logs, databases, exports, archives, private keys and real environment files. The two tracked environment **examples** are safe templates. Keep the old checkout intact.

Run the following in Windows PowerShell from the **original project root**. It copies the current contents of tracked paths, including any local edits. Inspect `git status` and `git diff` first. If you have new source files beyond this guide, review them individually before including them. Keep the bundled .gitignore and verify all six workflows before committing.

```powershell
git status --short --branch
git diff --stat
git rev-parse HEAD
```

```powershell
$ErrorActionPreference = 'Stop'
$src = (Get-Location).Path
$dst = Join-Path (Split-Path $src -Parent) 'finance-vps'
if (Test-Path -LiteralPath $dst) { throw "Choose an unused directory" }
$keep = @('.github','contracts','docs','finance-tracker-react',
  'finance-tracker-springboot','infra','scripts',
  '.gitattributes','.gitignore','toolchain.json')
$files = git ls-files -- $keep
if ($LASTEXITCODE -ne 0 -or !$files) { throw "Check the source Git repository" }
$files = @($files | Where-Object {
  $_ -notin @('finance-tracker-springboot/.project','finance-tracker-springboot/.classpath')
})
# Explicit source additions, including files that may still be untracked.
$included = @(
  'docs/ubuntu-vps-deployment.md',
  'finance-tracker-react/src/features/identity/policy.ts',
  'finance-tracker-springboot/src/main/resources/db/migration/V21__access_epoch.sql',
  'infra/compose.ops.yml',
  'infra/compose.vps.yml',
  'scripts/tests/test_vps.py',
  'scripts/vps.py',
  'scripts/vps_watch.py',
  'infra/host/finance@.service',
  'infra/host/finance-probe.service',
  'infra/host/finance-logs',
  'infra/host/finance-backup.timer',
  'infra/host/finance-manifest.timer',
  'infra/host/finance-watch.timer',
  'infra/host/finance-prune.timer',
  'infra/host/finance-probe.timer'
)
$files = @(($files + $included) | Sort-Object -Unique)
New-Item -ItemType Directory -Path $dst | Out-Null
foreach ($file in $files) {
  $to = Join-Path $dst $file
  New-Item -ItemType Directory -Force -Path (Split-Path $to -Parent) | Out-Null
  Copy-Item -LiteralPath (Join-Path $src $file) -Destination $to
}
Set-Location -LiteralPath $dst
git init -b main
if ($LASTEXITCODE -ne 0) { throw "Git init failed" }
```

This creates new history. Old commit IDs and PR links inside the historical documents still refer to the original project. Keep a private record of the original SHA. The tested M21 candidate predates later dependency merges. Use the pinned versions in [toolchain.json](../toolchain.json) for full local builds. The VPS only needs the compiled images.

## 4. Add frontend delivery in the new copy

The current source already includes the frontend and proxy files. Do not reapply a Dockerfile edit from an older guide. Both frontend Dockerfiles use the same Nginx package. If an upstream package disappears, review the replacement, build again and require a clean image scan.

Check that the new copy contains [the VPS overlay](../infra/compose.vps.yml), [operations overlay](../infra/compose.ops.yml), [Caddy configuration](../infra/Caddyfile.prod) and [Nginx routes](../finance-tracker-react/nginx.conf). Caddy alone publishes ports. The first two sites both restrict traffic to `TESTER_IP`. Keep DNS direct to the VPS. Requests to the API outside `/api/v1/*` stay private. Closed registration alone does not restrict public support requests.

**Network prerequisite.** Check the VPS, Docker and VPN routes before deployment. The edge network uses `172.30.251.0/24`. Docker allocates dynamic addresses from the upper half. Caddy alone has `172.30.251.2` and Tomcat trusts exactly that address. If the subnet overlaps another route, change the subnet, dynamic range, proxy address and trusted /32 together, adjust the network test and publish a reviewed release. Do not enable blanket forwarded-header trust. See [Caddy proxy headers](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy#defaults) and [Tomcat Remote IP Valve](https://tomcat.apache.org/tomcat-11.0-doc/config/valve.html).

**Public policy before promotion.** For a private trial keep the supplied null operator and use synthetic data only. Before a real launch review the [policy text](../finance-tracker-react/src/features/identity/PolicyPage.tsx). In [policy.ts](../finance-tracker-react/src/features/identity/policy.ts) replace `operator: null` in the **value** with an object containing the public `name`, `email`, `hosting` and `backup` provider strings. Update the effective date and set a new policy version there and in both defaults in [IdentityService.java](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/identity/application/IdentityService.java). Update matching test fixtures in `IdentityIT.java` and `e2e/identity.spec.ts`, including the homepage assertion in `e2e/shell.spec.ts` for the approved live copy. The operator details are public. Never embed secrets. Promote the two components together with registration closed. Registration requires both API versions to match the displayed policy version. Test mismatches before reopening. Setting operator details does not publish the site.

### Review, commit and push

Create a new **empty private** repository on GitHub, for example `finance-vps`. Leave README, license and Git ignore initialization unchecked. This project's docs check expects every tracked Markdown file directly under `docs/`. Disable Actions in the new repository before the first push. From the new directory in the same PowerShell session run the following.

```powershell
git add -- .github contracts docs finance-tracker-react finance-tracker-springboot infra scripts .gitattributes .gitignore toolchain.json
if ($LASTEXITCODE -ne 0) { throw "Review Git exclusions" }
git update-index --chmod=+x finance-tracker-springboot/mvnw
$actual = @(git ls-files)
$expected = @($files)
$delta = Compare-Object $expected $actual
if ($delta) { $delta; throw "Review missing or unexpected paths" }
git ls-files .github/workflows
git diff --cached --stat
git diff --cached -- .gitignore infra/compose.vps.yml infra/Caddyfile.prod finance-tracker-react/Dockerfile.release finance-tracker-react/Dockerfile
git status --short
```

Expect six workflow YAMLs. Review all staged paths and sensitive-looking files, especially hidden configuration and docs. Run the following checks with Node and Python 3.11+ if installed. Hosted checks are paused. Resolve any failures before release.

```powershell
node scripts/verify-docs.mjs
python scripts/qualification/inventory.py
python -m unittest discover -s scripts/tests
```

Replace `YOUR_GITHUB_NAME` with your user or organization. Use your GitHub login through the local credential manager.

```powershell
git commit -m "Import finance tracker and configure private VPS delivery"
git remote add origin https://github.com/YOUR_GITHUB_NAME/finance-vps.git
git remote -v
git push -u origin main
git rev-parse HEAD
```

## 5. Build and publish on GitHub

**Paused.** The following procedure is for a future owner-approved resumption of Actions. Existing workflow logs cannot replace deleted release artifacts. Keep the release blocked until a fresh build passes all checks.

1. Confirm `main` is the default branch. Under **Settings → Environments**, configure `release` for `main` only. Use required review where available. Check [private-repository plan support](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments) early. If your account cannot configure the protected environment, resolve the plan or deployment controls before promotion. Keep the repository private.
2. Wait for **Backend CI**, **Frontend CI**, **Contracts and documentation CI**, **Initial security checks** and **Operations CI** to pass on the same **push to main**. A PR run or results copied from the previous repo will not satisfy [the selector](../scripts/select-release-run.py). CI packages tested outputs for 14 days. If they expire, create a fresh reviewed main push and use its new SHA.
3. In **Actions → Promote verified component → Run workflow** select `main`. Run the existing [promotion workflow](../.github/workflows/release-image.yml) twice. Enter the full 40-character **new repository** SHA from `git rev-parse HEAD` both times.

| Run | `component` | `commit` | `api_url` |
| --- | --- | --- | --- |
| First | `backend` | Full main SHA | Leave empty |
| Second | `frontend` | Same SHA | `https://api.example.com/api/v1` |

4. Approve the runs where configured. The workflow verifies the artifact inventory, builds each release image, scans it, generates a software bill of materials and pushes to GHCR. Check both packages' visibility and read permissions. Download `release-evidence-backend` and `release-evidence-frontend`. Save each `image-digests.json`, SBOM and release metadata privately. Copy the complete matching `ghcr.io/owner/finance-vps/backend@sha256:…` and `…/frontend@sha256:…` values without JSON brackets or quotes. Use immutable digests, including the repository path.
5. Promotion configures the frontend API URL, CSP and origin metadata **inside the published image**. The intermediate CI frontend artifact points to localhost. Changing only a server variable cannot correct a misconfigured frontend image. Re-promote the frontend with the correct HTTPS URL.

The workflow stops at publishing images. No server login, database password or provider key goes to GitHub. A failed check, unavailable pinned package, failed image scan or missing artifact needs investigation and a new verified release. The release Dockerfiles consume packaged artifacts. Building either one directly against the raw source tree skips required preparation.

## 6. Prepare Ubuntu and Docker

Use a fresh **Ubuntu Server 24.04 LTS amd64** VPS with at least **2 vCPU and 4 GiB RAM** as a starting point. Budget space for PostgreSQL growth, logs, images, encrypted backup staging and free headroom. The [capacity and cost plan](07-delivery-and-operations.md) sets a ₹4,000 monthly envelope including other services. Check current pricing and measure the actual host. This size is a starting estimate.

1. Provision a sudo-capable user, shown as `ubuntu` here. If you need a new key, use Windows PowerShell below, choose a passphrase and upload only the `.pub` file through your provider. Never overwrite an existing key. Verify the SSH host fingerprint against your provider's console before accepting it. Confirm key login and sudo in a second session before changing login policy. See [Ubuntu OpenSSH guidance](https://documentation.ubuntu.com/server/how-to/security/openssh-server/).
2. Use the provider firewall to allow TCP 22 from your trusted IP and TCP 80/443 for Caddy. Apply equivalent IPv6 policy if enabled. Allow outbound DNS, time synchronization, package downloads, GHCR, ACME, Resend and R2 over the required protocols. Keep ports 5432, 8080, 9090 and Docker management private. [Docker-published ports can bypass UFW rules](https://docs.docker.com/engine/network/packet-filtering-firewalls/). The IP rules in section 4 restrict the web content while allowing [Caddy's automated certificate checks](https://caddyserver.com/docs/automatic-https).
3. Use the VPS provider's console to confirm disk layout and recovery access. This guide assumes an empty installation and **two mounted, LUKS-backed filesystems** at `/srv/finance` and `/srv/finance-manifest`. This is one way to meet the project's encrypted storage check. Arrange independent off-host recovery of the latter before real data. If you have existing user data or an old database to keep, stop the fresh-install path and follow the [migration guide](legacy-migration.md).

```powershell
# Skip the next two lines if you already provisioned an SSH key.
ssh-keygen -t ed25519 -f "$HOME\.ssh\finance_vps"
Get-Content "$HOME\.ssh\finance_vps.pub"
# After provisioning, substitute your actual username, key path and IP.
ssh -i "$HOME\.ssh\finance_vps" ubuntu@203.0.113.20
```

### Install Docker from its Ubuntu repository

On the VPS, use Bash. Apply Ubuntu updates first and reboot if required. On an image with Docker or containerd already installed, review [Docker's Ubuntu instructions](https://docs.docker.com/engine/install/ubuntu/) for conflicts before installing. Use sudo for Docker. [Docker group membership grants root-level privileges](https://docs.docker.com/engine/install/linux-postinstall/).

```bash
sudo apt-get update
sudo apt-get upgrade -y
sudo apt-get install -y ca-certificates curl openssl python3 jq cryptsetup nano restic logrotate acl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}")
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
EOF
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo systemctl enable --now docker
sudo docker version
sudo docker compose version
sudo docker run --rm hello-world
lsblk -o NAME,PATH,TYPE,SIZE,FSTYPE,MOUNTPOINTS
```

On a fresh VPS, check `getent passwd 10001`, `getent group 10001`, `getent passwd financelog` and `getent group financelog` before creating data. Each should return no entry. If a local account already uses the stack's UID, GID or service name, resolve the conflict before proceeding. Section 12 creates the locked log rotation account.

### Provision encrypted storage before writing files

Identify your actual devices by size and stable ID with your provider. Have the provider or administrator provision LUKS and filesystems on **confirmed unused storage**, configure boot unlock/mount and verify a recovery key independently. Disk creation and formatting commands depend on that inventory and can destroy the OS or existing data. Provider-level encryption alone may be invisible to the project's `lsblk` check. Verify **both** mounts with `findmnt` and look for `crypt` ancestors. Stop if either path falls through to an unencrypted root volume.

```bash
findmnt --mountpoint /srv/finance
findmnt --mountpoint /srv/finance-manifest
lsblk -o NAME,TYPE,FSTYPE,MOUNTPOINTS
```

On this **dedicated VPS** with both mounts defined in `/etc/fstab`, make Docker wait for them. The existing services use `restart: unless-stopped`. Starting Docker without the mounts could create unintended empty bind directories. This change affects the entire Docker daemon. Install it before creating containers. Test reboot and unlock while the server is empty. If the provider uses a different mount manager, arrange equivalent ordering there. See the [systemd unit reference](https://www.freedesktop.org/software/systemd/man/latest/systemd.unit.html) for mount requirements and conditions.

```bash
sudo install -d /etc/systemd/system/docker.service.d
sudo tee /etc/systemd/system/docker.service.d/finance-mounts.conf >/dev/null <<'EOF'
[Unit]
RequiresMountsFor=/srv/finance /srv/finance-manifest
ConditionPathIsMountPoint=/srv/finance
ConditionPathIsMountPoint=/srv/finance-manifest
EOF
sudo systemctl daemon-reload
sudo systemctl restart docker
sudo systemctl is-active docker
```

## 7. Transfer only the release files

Use a **second Windows PowerShell** window at the new repo root. Replace the IP and SSH key path. The new repo must still be at the exact SHA used in section 5. This archive contains the 28 versioned infrastructure, operations and SQL files shown below. No application source build, Git checkout, JDK, Maven or Node is needed on Ubuntu.

```powershell
$sha = git rev-parse HEAD
if ($LASTEXITCODE -ne 0 -or $sha -notmatch '^[0-9a-f]{40}$') { throw "No release commit" }
$bundle = Join-Path $env:TEMP "finance-$sha.tar"
$serverFiles = @('infra/compose.prod.yml','infra/compose.vps.yml',
  'infra/Caddyfile.prod','infra/images.json','infra/production.env.example',
  'infra/database/pg_hba.conf','infra/database/postgresql.conf',
  'infra/rehearsal-init-database.sh','infra/host/journald-finance.conf',
  'scripts/host-preflight.py',
  'infra/compose.ops.yml',
  'infra/support-operator-role.sql',
  'infra/database/control-totals.sql',
  'scripts/ops/retention.py',
  'scripts/ops/__init__.py',
  'infra/monitoring/agent.py',
  'scripts/vps.py',
  'scripts/vps_watch.py',
  'infra/host/finance@.service',
  'infra/host/finance-probe.service',
  'infra/host/finance-logs',
  'infra/host/finance-backup.timer',
  'infra/host/finance-manifest.timer',
  'infra/host/finance-watch.timer',
  'infra/host/finance-prune.timer',
  'infra/host/finance-probe.timer',
  'finance-tracker-springboot/src/main/resources/db/operations/roles.sql',
  'finance-tracker-springboot/src/main/resources/db/operations/runtime-grants.sql')
git archive --format=tar --output="$bundle" $sha -- $serverFiles
if ($LASTEXITCODE -ne 0) { throw "Archive failed" }
tar -tf $bundle
Get-FileHash -Algorithm SHA256 -LiteralPath $bundle
$sha
scp -i "$HOME\.ssh\finance_vps" $bundle ubuntu@203.0.113.20:
```

Back in the VPS SSH session, open a root Bash shell with `sudo -i`. The following steps assume that shell. Substitute the **new** SHA and archive hash from Windows. Run blocks in order. Stop at the first unexpected error. The variables and `dc` function last only for this shell.

```bash
set -euo pipefail
umask 077
SHA='REPLACE_WITH_40_CHARACTER_SHA'
HASH='REPLACE_WITH_ARCHIVE_SHA256'
[[ "$SHA" =~ ^[0-9a-f]{40}$ && "$HASH" =~ ^[0-9a-fA-F]{64}$ ]]
BUNDLE="/home/ubuntu/finance-$SHA.tar"
R="/opt/finance/releases/$SHA"
install -d -m 0700 /etc/finance /opt/finance/releases
mkdir -m 0700 "$R"
cd "$R"
install -m 0600 "$BUNDLE" release.tar
printf '%s  release.tar\n' "$HASH" | sha256sum -c -
tar --no-same-owner -xf release.tar
chmod 0644 infra/Caddyfile.prod infra/database/*.conf infra/rehearsal-init-database.sh
mountpoint -q /srv/finance
mountpoint -q /srv/finance-manifest
D=/srv/finance/data
S=/srv/finance/secrets
M=/srv/finance-manifest/current
# Preserve directory ownership and log traversal permissions on upgrades.
for dir in "$D" "$M"; do
  test ! -L "$dir"
  if [ ! -e "$dir" ]; then
    install -d -m 0700 "$dir"
  fi
  test -d "$dir"
done
python3 scripts/host-preflight.py --data-root "$D" --manifest-root "$M"
```

Expected output includes `Encrypted mount ancestry verified`. This [read-only check](../scripts/host-preflight.py) cannot prove off-host replication or successful recovery. If it fails, resolve storage setup before proceeding.

## 8. Configure the release and pull images

Create `/etc/finance/production.env` on the VPS **outside the repo**. The following fills the two infrastructure image references from the transferred [image lock](../infra/images.json). It adds `FRONTEND_IMAGE`, `APP_HOST` and `TESTER_IP` to the fields in [production.env.example](../infra/production.env.example). Replace all example values in the editor before continuing. This file holds configuration only. Never put passwords in it.

```bash
E=/etc/finance/production.env
test ! -e "$E"
cat > "$E" <<EOF
POSTGRES_IMAGE=$(jq -er .postgres infra/images.json)
CADDY_IMAGE=$(jq -er .caddy infra/images.json)
API_IMAGE=ghcr.io/owner/finance-vps/backend@sha256:REPLACE
FRONTEND_IMAGE=ghcr.io/owner/finance-vps/frontend@sha256:REPLACE
DATA_ROOT=$D
SECRETS_ROOT=$S
MANIFEST_ROOT=$M
APP_HOST=app.example.com
FRONTEND_ORIGIN=https://app.example.com
API_HOST=api.example.com
TESTER_IP=203.0.113.10
ACME_EMAIL=ops@example.com
MAIL_FROM=finance@mail.example.com
STORAGE_ENDPOINT=https://replaceaccountid.r2.cloudflarestorage.com
STORAGE_BUCKET=finance-temp-test
MAIL_DAILY_CAP=90
OPTIONAL_MAIL_DAILY_CAP=40
MAIL_RECOVERY_RESERVE=10
SUPPORT_DB_USER=finance_support_yourname
REGISTRATION_OPEN=false
EOF
chmod 0600 "$E"
nano "$E"
```

In nano, save with Ctrl+O, Enter and exit with Ctrl+X. `APP_HOST` and `API_HOST` are bare names. `FRONTEND_ORIGIN` has HTTPS and no path or trailing slash. Compose generates `APP_API_PUBLIC_URL=https://api.example.com`. Only the frontend promotion URL ends with `/api/v1`. Leave the three storage paths unchanged when following the commands verbatim.

**Mail capacity.** Use a total from 1 to 10,000 attempts per UTC day within your verified provider allowance. Keep the optional cap and recovery reserve nonnegative, each below the total, with their sum no higher than the total. The default of 90 attempts reserves the last 10 for password resets. Optional messages have a second ceiling of 40. Retries consume attempts. Raising the site limit does not change provider quotas or the 100-account registration cap. Plan staged onboarding. Check that the provider also has sufficient monthly capacity.

### Shell setup for first run and later logins

If reconnecting, run `sudo -i`, set `SHA` to the deployed commit, then repeat this block. Do not repeat the first-install sections to fix a failed start. Avoid exported variables with matching Compose names, which can override `--env-file` values.

```bash
set -euo pipefail
umask 077
R="/opt/finance/releases/${SHA:?Set the release SHA}"
cd "$R"
D=/srv/finance/data
S=/srv/finance/secrets
M=/srv/finance-manifest/current
E=/etc/finance/production.env
SQL="$R/finance-tracker-springboot/src/main/resources/db/operations"
PG_IMAGE=$(jq -er .postgres infra/images.json)
dc() { docker compose --env-file "$E" -f "$R/infra/compose.prod.yml" -f "$R/infra/compose.vps.yml" "$@"; }
mountpoint -q /srv/finance
mountpoint -q /srv/finance-manifest
python3 scripts/host-preflight.py --data-root "$D" --manifest-root "$M"
dc --profile tools config --quiet
dc --profile tools config --services
dc --profile tools config --images
```

Verify `postgres`, `migrate`, `api`, `frontend` and `proxy`. Confirm all four distinct image digests against the release evidence and image lock. The API and migrator use the same backend image. Validate actual image availability and current scan results before proceeding.

For private GHCR packages, use a short-lived Docker config under `/run` and a hidden prompt. Substitute your GitHub username. This block uses a subshell so cleanup runs on exit. For public packages run just `dc pull postgres api frontend proxy`. [Docker login documentation](https://docs.docker.com/reference/cli/docker/login/).

```bash
(
  export DOCKER_CONFIG
  DOCKER_CONFIG=$(mktemp -d /run/finance-login.XXXXXXXX)
  trap 'docker logout ghcr.io >/dev/null 2>&1 || true; rm -f "$DOCKER_CONFIG/config.json"; rmdir "$DOCKER_CONFIG" 2>/dev/null || true' EXIT
  read -rsp 'GHCR read token: ' token
  printf '\n'
  printf '%s' "$token" | docker login ghcr.io -u YOUR_GITHUB_NAME --password-stdin
  unset token
  dc pull postgres api frontend proxy
)
docker run --rm --entrypoint id "$PG_IMAGE" postgres
```

The pinned PostgreSQL image should report UID and GID `70`. Stop and review the Compose user and permissions if they differ. For the remaining steps use the pulled images. A future pull needs a fresh login.

## 9. Create first-install secrets and database TLS

**Fresh installation only.** For recovery on a new destination use the [separate instructions](#recover-on-a-separate-isolated-host). Never run these initializers against a previous deployment, surviving data disk, restored database or recovered manifest. Check that `$D` and `$M` are empty, and `$S` does not exist. An interrupted setup needs inspection of what already succeeded. Keep copies of all keys in an independent encrypted recovery location before accepting data.

### Directories, roles and keys

The commands assume standard rootful Docker on Ubuntu without user namespace remapping. The API and Caddy run as 10001, PostgreSQL as 70 and Nginx as 101. Only the API gets `runtime/` as `/run/secrets`. Spring reads the **literal dotted filenames** below through its configuration tree. The separate migration mount appears at `/run/migration`. The backup folder is reserved for a separate backup process.

```bash
test ! -e "$S"
test -z "$(find "$D" -mindepth 1 -print -quit)"
test -z "$(find "$M" -mindepth 1 -print -quit)"
install -d -m 0755 "$D/previous"
install -d -m 0700 "$S" "$S/backup" "$S/ca-private"
install -d -o 70 -g 70 -m 0700 "$D/postgres" "$S/database" "$S/db-certificates"
install -d -o 10001 -g 10001 -m 0700 "$S/runtime" "$S/migration" "$S/db-trust" \
  "$D/logs" "$D/caddy-data" "$D/caddy-config" "$M"
python3 - "$S" "$M" <<'PY'
from pathlib import Path
import base64, os, secrets, sys
s, m = map(Path, sys.argv[1:])
def put(path, text, uid):
    with path.open("x", encoding="utf-8", newline="\n") as f:
        f.write(text)
    os.chmod(path, 0o600)
    os.chown(path, uid, uid)
def key():
    return base64.b64encode(secrets.token_bytes(32)).decode("ascii")
admin, migrator, runtime, backup = [secrets.token_urlsafe(32) for _ in range(4)]
put(s/"database/admin.password", admin + "\n", 70)
put(s/"database/admin.pgpass", "*:*:*:postgres:" + admin + "\n", 70)
put(s/"database/migrator.pgpass", "*:*:*:finance_migrator:" + migrator + "\n", 70)
put(s/"backup/backup.pgpass", "*:*:*:finance_backup:" + backup + "\n", 0)
put(s/"backup/restic.password", secrets.token_urlsafe(48) + "\n", 0)
put(s/"migration/username", "finance_migrator", 10001)
put(s/"migration/password", migrator, 10001)
put(s/"runtime/spring.datasource.username", "finance_runtime", 10001)
put(s/"runtime/spring.datasource.password", runtime, 10001)
put(s/"runtime/hmac.key", key(), 10001)
for purpose in ("object", "support", "deletion"):
    put(s/"runtime"/(purpose + "-keys.properties"), "active=v1\nv1=" + key() + "\n", 10001)
put(m/"manifest-v1", "finance-deletion-manifest-v1:NEW", 10001)
PY
```

The three properties files each contain `active=v1` and `v1=` followed by a **different** Base64 key. Keep prior versions until no retained ciphertext depends on them. The new manifest marker is initialized once. On startup, [FileDeletionManifest](../finance-tracker-springboot/src/main/java/com/tracker/finance/modules/privacy/infrastructure/FileDeletionManifest.java) builds and verifies a catalog. Never recreate the marker to bypass an error. Recover the **entire current manifest** independently of the database.

### Enter the provider secrets

Paste one value at each hidden prompt in the SSH terminal. Keep shell tracing off. The mail file is the raw key without `Bearer`. Storage uses Java properties named exactly `accessKey` and `secretKey`. For a provider rotation, provision replacement files separately, verify their ownership, restart the API in a maintenance window, test, then revoke the superseded key.

```bash
set +x
python3 - "$S/runtime" <<'PY'
from getpass import getpass
from pathlib import Path
import os, sys
root = Path(sys.argv[1])
def ask(label):
    value = getpass(label).strip()
    if not value or any(c.isspace() for c in value):
        raise SystemExit("Missing or malformed value")
    return value
mail = ask("Resend sending API key: ")
access = ask("R2 Access Key ID: ")
secret = ask("R2 Secret Access Key: ")
for name, value in [("mail-api.key", mail),
                    ("storage.properties", f"accessKey={access}\nsecretKey={secret}\n")]:
    path = root/name
    with path.open("x", encoding="utf-8") as f:
        f.write(value)
    os.chmod(path, 0o600)
    os.chown(path, 10001, 10001)
PY
```

### Issue the private PostgreSQL certificate

Caddy manages the external HTTPS certificates. PostgreSQL separately needs a server certificate with `DNS:postgres`. The JDBC URL checks both chain and name using `sslmode=verify-full`. Use your internal CA if available. Otherwise this example generates an encrypted CA key outside the mounts and a PostgreSQL server key that starts unattended. Save the CA passphrase separately. Enter a new CA passphrase, confirm it, then supply it again when signing. [PostgreSQL key permissions](https://www.postgresql.org/docs/current/ssl-tcp.html).

```bash
CA="$S/ca-private"
CERT="$S/db-certificates"
test ! -e "$CA/ca.key"
test ! -e "$CERT/server.key"
openssl req -x509 -newkey rsa:3072 -sha256 -days 3650 \
  -keyout "$CA/ca.key" -out "$CA/ca.crt" -subj '/CN=Finance private DB CA' \
  -addext 'basicConstraints=critical,CA:TRUE' \
  -addext 'keyUsage=critical,keyCertSign,cRLSign'
openssl req -new -newkey rsa:3072 -noenc -keyout "$CERT/server.key" \
  -out "$CA/server.csr" -subj '/CN=postgres'
printf '%s\n' 'subjectAltName=DNS:postgres' 'extendedKeyUsage=serverAuth' \
  'basicConstraints=CA:FALSE' > "$CA/server.ext"
openssl x509 -req -in "$CA/server.csr" -CA "$CA/ca.crt" -CAkey "$CA/ca.key" \
  -CAcreateserial -out "$CERT/server.crt" -days 365 -sha256 -extfile "$CA/server.ext"
openssl verify -CAfile "$CA/ca.crt" -verify_hostname postgres "$CERT/server.crt"
chown 70:70 "$CERT/server.crt" "$CERT/server.key"
chmod 0600 "$CERT/server.key"
chmod 0644 "$CERT/server.crt"
install -o 10001 -g 10001 -m 0644 "$CA/ca.crt" "$S/db-trust/ca.crt"
openssl x509 -in "$CERT/server.crt" -noout -enddate
```

Escrow the CA key off-host, verify recovery and keep it out of all container mounts. Schedule renewal at least 30 days before expiry. Monitor the CA lifetime too. Only the public CA certificate goes to the application and migrator.

## 10. Initialize, migrate and start

### First installation only

Production Compose starts `postgres` directly. That bypasses the image's automatic initialization. Setting `POSTGRES_PASSWORD` or running `docker compose up` on an empty data directory will not create the cluster, roles or grants.

After initialization the script moves the administrator files to the root-only `$S/admin/` directory. The running database retains the migrator password file for the post-migration grants. The one-shot command below reuses [the repository's initdb shell script](../infra/rehearsal-init-database.sh) with **your new files** and [roles.sql](../finance-tracker-springboot/src/main/resources/db/operations/roles.sql). This specific helper creates the database over a local Unix socket. It does not start the rehearsal stack. It needs `admin.password` and a temporary `roles.initial.sql`. The latter is removed on exit. Avoid debug tracing or printing that SQL. See [initdb](https://www.postgresql.org/docs/current/app-initdb.html) and [PostgreSQL password files](https://www.postgresql.org/docs/current/libpq-pgpass.html).

```bash
test -z "$(find "$D/postgres" -mindepth 1 -print -quit)"
test ! -e "$S/database/roles.initial.sql"
(
  trap 'rm -f "$S/database/roles.initial.sql"' EXIT
  python3 - "$S" "$SQL/roles.sql" <<'PY'
from pathlib import Path
import os, re, sys
s, template = map(Path, sys.argv[1:])
passwords = {
    "migrator": (s/"migration/password").read_text().strip(),
    "runtime": (s/"runtime/spring.datasource.password").read_text().strip(),
    "backup": (s/"backup/backup.pgpass").read_text().strip().rsplit(":", 1)[1]
}
if not all(re.fullmatch(r"[A-Za-z0-9_-]{40,}", p) for p in passwords.values()):
    raise SystemExit("Unexpected generated password format")
out = s/"database/roles.initial.sql"
with out.open("x", encoding="utf-8") as f:
    for role, value in passwords.items():
        f.write(f"\\set {role}_password '{value}'\n")
    f.write(template.read_text(encoding="utf-8"))
os.chmod(out, 0o600)
os.chown(out, 70, 70)
PY
  docker run --rm --network none --user 70:70 \
    --mount "type=bind,src=$D/postgres,dst=/var/lib/postgresql/data" \
    --mount "type=bind,src=$S/database,dst=/run/bootstrap,readonly" \
    --mount "type=bind,src=$R/infra/rehearsal-init-database.sh,dst=/init.sh,readonly" \
    --entrypoint bash "$PG_IMAGE" /init.sh
)
test -s "$D/postgres/PG_VERSION"
test ! -e "$S/database/roles.initial.sql"
# Keep the bootstrap administrator files out of the running DB mount.
install -d -m 0700 "$S/admin"
mv "$S/database/admin.password" "$S/database/admin.pgpass" "$S/admin/"
chown 0:0 "$S/admin/admin.password" "$S/admin/admin.pgpass"
```

If initialization failed after writing `PG_VERSION`, inspect the failure privately. A partial cluster may be missing roles. Never delete the database or rerun initialization over it to repair a migration error.

### Start in dependency order

Validate the **production** proxy and mounts explicitly. While Actions is paused, validate both proxy configurations locally. Start PostgreSQL, run [Flyway as the migrator](../finance-tracker-springboot/src/main/java/com/tracker/finance/config/DatabaseMigrations.java), then apply [runtime grants](../finance-tracker-springboot/src/main/resources/db/operations/runtime-grants.sql) through PostgreSQL's private socket. The web process has Flyway disabled. Do not proceed after any failing command.

```bash
dc run --rm --no-deps --entrypoint caddy proxy validate --config /etc/caddy/Caddyfile --adapter caddyfile
dc up -d --wait --wait-timeout 240 postgres
dc --profile tools run --rm --no-deps migrate
dc exec -T -e PGPASSFILE=/run/secrets/migrator.pgpass postgres \
  psql -X -v ON_ERROR_STOP=1 -U finance_migrator -d finance < "$SQL/runtime-grants.sql"
dc exec -T -e PGPASSFILE=/run/secrets/migrator.pgpass postgres \
  psql -X -v ON_ERROR_STOP=1 -U finance_migrator -d finance \
  -c "SET ROLE finance_owner; SELECT version, success FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 3;"
dc up -d --wait --wait-timeout 300 api frontend
dc exec -T api bash /app/healthcheck.sh
dc up -d proxy
dc ps
```

Expect successful migration rows, healthy `postgres`, `api` and `frontend`, and a running `proxy`. The migrator exits after completing its task. The API health script checks the private readiness endpoint on `127.0.0.1:9090` inside the API container, including database and privacy recovery. Do not publish it. Allow time for Caddy to obtain certificates.

## 11. Verify from the allowed computer

In Windows PowerShell, use `curl.exe` explicitly. Replace the sample hosts. Do not disable certificate verification.

```powershell
$app = 'https://app.example.com'
$api = 'https://api.example.com'
curl.exe -fsSI "$app/"
curl.exe -fsS -i "$app/runtime-config.json"
curl.exe -fsS -i -H "Origin: $app" "$api/api/v1/service-info"
curl.exe -sS -o NUL -w "%{http_code}" "$api/actuator/health"
curl.exe -sS -o NUL -w "%{http_code}" "$app/assets/missing-test-file.js"
```

| Check | Expected result |
| --- | --- |
| App home and browser reload | Valid public certificate, HTML and working JS. Browser console shows no blocked API request or mixed content. |
| `runtime-config.json` | HTTP 200, `no-store`, `environmentLabel` equals `production`, `apiBaseUrl` equals `https://api.example.com/api/v1`. |
| `service-info` | HTTP 200, `environment` equals `prod`, `registrationOpen` equals `false`, allowed origin equals the app URL. Verify the displayed policy version against both API versions. |
| Management route and missing JS | Both HTTP 404. An HTML fallback for missing JS is a failure. |
| Same sites from a second, unapproved network | HTTPS works and both home and API service-info return 404. A 200 means access restriction failed. Stop the proxy and investigate. |
| Restart and recovery | After a controlled reboot, verify encrypted mounts, manifest, `dc ps`, readiness and the two HTTPS hosts again. Record which steps require manual intervention. |

Record the source SHA, image digests, chosen DNS names, migration version, test time and operator privately. Keep tokens, cookies, logs containing sensitive content and financial data out of GitHub. **This is the end of the closed deployment.** A clean database has no account for a signed-in smoke test.

### Enable or disable user registration

**Use one line in `/etc/finance/production.env` on the VPS.** This setting takes effect when the API container is created. [Compose](../infra/compose.prod.yml) passes `REGISTRATION_OPEN` to the container as `APP_REGISTRATION_OPEN`. The [production profile](../finance-tracker-springboot/src/main/resources/application-prod.yml) maps that to `app.registration-open`. If you run the production JAR directly, use `APP_REGISTRATION_OPEN`. The frontend reads the effective status from the API.

| VPS setting | Result |
| --- | --- |
| `REGISTRATION_OPEN=false` | New signups are closed. Existing accounts can sign in. This is the recommended initial state. |
| `REGISTRATION_OPEN=true` | New signups are allowed while fewer than 100 accounts exist. Email verification, policy acceptance, rate limits and browser protections still apply. |
| Missing or empty Compose setting | Compose supplies `false`. |
| Any other non-empty value | Production startup fails with `APP_REGISTRATION_OPEN must be true or false`. Use the literal values above. |

If you are upgrading an existing VPS, complete [the coordinated upgrade](#upgrade-an-existing-vps-to-this-package) first. After that, changing registration requires only these steps.

1. Keep the Caddy tester IP restrictions for private testing. This switch applies to **everyone who can reach the API**. It does not change who can reach the site. Allow for a brief API interruption. Valid sessions and unexpired links remain usable after the API is ready again.
2. In the VPS root shell, use the deployed commit and [section 8 shell setup](#shell-setup-for-first-run-and-later-logins) to define `dc`. Clear any shell override. Edit the existing line to either `REGISTRATION_OPEN=true` or `REGISTRATION_OPEN=false`. Keep only one such line, save and exit.

```bash
unset REGISTRATION_OPEN
nano /etc/finance/production.env
dc config --quiet
dc config --format json | jq -er '.services.api.environment.APP_REGISTRATION_OPEN | select(. == "true" or . == "false")'
```

3. Confirm that the printed value matches your choice before continuing. Recreate **only the API**. A simple `docker compose restart` reuses its old environment. No image build, volume removal or database initialization is needed.

```bash
dc up -d --no-deps --force-recreate --wait --wait-timeout 300 api
dc exec -T api bash /app/healthcheck.sh
```

4. On the **allowed Windows computer**, check the live value, then refresh `https://app.example.com/register`. Replace the sample domain. The UI disables the Create account button when closed. A valid signup request while closed receives HTTP 503 with `REGISTRATION_CLOSED`. The API still enforces the setting for an already-open browser tab.

```powershell
$service = Invoke-RestMethod 'https://api.example.com/api/v1/service-info'
$service | Select-Object environment, registrationOpen
```

5. For the first private test, enable registration, create one synthetic account using a controlled inbox and verify its email. Disable registration again using steps 2–4. Confirm a new signup is blocked and the existing account can still sign in. At the 100-account limit, `registrationOpen` reports `false` even with the switch enabled. If startup fails, restore `REGISTRATION_OPEN=false` and repeat the recreation command. Keep public access restricted until the launch checklist is complete.

## 12. Before anyone uses real data

The [release decision](m21-release-review.md) and [deployment runbook](deployment-operations.md) describe local evidence and pending hosted checks. These are separate pieces of work. A green Actions run and healthy containers do not complete them.

- [ ] **Controlled registration.** Test [both settings](#enable-or-disable-user-registration) behind the tester IP restriction. Keep registration closed between tests. Complete the operator details and policy review in section 4. Verify that stale policy versions block signup. Do not seed a user with direct SQL or expose the local profile.
- [ ] **Prove user workflows on a restricted test host.** With an approved test release, use a new synthetic account and controlled inbox. Check verification, sign-in, `__Host-PFT_SESSION` cookie flags, CSRF, password recovery, a saved transaction and its totals after reload, export, import, object expiry, support and deletion. Test provider failures and quotas. Use separate live credentials and a deliberate fresh deployment or reviewed migration for cutover.
- [ ] **Recovery.** Complete the procedures below and the [isolated recovery drill](#recover-on-a-separate-isolated-host). Verify storage encryption, separate key custody, fresh manifest recovery, financial totals and prior deletions. Prove a recovery point within 24 hours and recovery time under eight hours.
- [ ] **Operations.** Verify scheduled successes, retention, real notification delivery and resolution, support coverage, monitored provider capacity, cost limits and incident response.
- [ ] **Release decision.** Gate launch on the outstanding [M21 evidence](m21-release-review.md), including accuracy, isolation, accessibility, user trials, physical devices, host capacity, cost, operations and rollback. Confirm any real legacy records have a preservation decision. Review the [M22 plan](implementation-plan.md#m22--controlled-launch-and-operational-handoff). Only after approval, remove the two tester restrictions in a reviewed change, retain the API path restriction and retest. Do not expose unrestricted registration by editing Caddy alone.

Keep the original rehearsal-only helpers separate. For a production VPS use only the operator tooling below. The admin panel is a separate development task.

### Support, alerts and independent recovery

Complete these steps on the restricted host with synthetic records before accepting real data. Work in the root Bash session from section 8. The tools read the release containing the script and the fixed paths in this guide. Keep the directory names unchanged. Store credentials outside the release. Keep an independent encrypted copy of all key versions, both restic passwords, the private CA, disk recovery keys and provider recovery credentials.

#### Support operator

Choose one named operator for this VPS. Set `SUPPORT_DB_USER=finance_support_yourname` in `/etc/finance/production.env`. Use a lowercase suffix of 2 to 41 letters, digits or underscores starting with a letter. The helper refuses to overwrite the login password. The bootstrap administrator provisions the [restricted group](../infra/support-operator-role.sql) and login. The API never receives this password. The [one-shot CLI](../infra/compose.ops.yml) reads the password in `$S/support/password` and the separate support key. Keep the database private. Only authorized operators should invoke the fixed commands. Do not grant general Docker privileges to a help desk.

```bash
dco() { docker compose --env-file "$E" -f "$R/infra/compose.prod.yml" -f "$R/infra/compose.vps.yml" -f "$R/infra/compose.ops.yml" --profile tools "$@"; }
dco config --quiet
dco run --rm -T --no-deps backup-client psql -XAtc 'SELECT current_user'
# One time per new database, after all migrations and grants
python3 scripts/vps.py provision-support
dco run --rm -T --no-deps support list
```

Expect `finance_backup` from the first check. Submit a synthetic ticket, list it again and substitute its ID below. Read the [operator procedure](support-operations.md) first. Do not save decrypted requests in logs. Acknowledge after sending the actual reply, and resolve only after completing the work.

```bash
ticket='REPLACE_WITH_REQUEST_UUID'
dco run --rm -T --no-deps support show "$ticket"
dco run --rm -T --no-deps support ack "$ticket"
dco run --rm -T --no-deps support resolve "$ticket"
```

Check the administrator password file remains in the encrypted admin directory. After an interrupted setup, check the login and password file together before retrying. A new logical restore needs fresh operator provisioning. A physical copy can include the old login and needs credential rotation. Never share the operator login.

#### Backups and deletion manifest

Use **two independent private S3-compatible repositories**, each with its own scoped credentials. Use separate accounts or failure domains where available. Keep both separate from the temporary R2 bucket. These jobs need list, read, write and deletion for restic locks and pruning. Protect an independent recovery copy with separately controlled credentials and compatible retention. Never set blanket bucket expiry rules on restic's shared data. Arrange alerts for storage use and billing.

The following one-time setup creates two root-only JSON files under `$S/backup`. For each prompt supply the full repository location such as `s3:https://s3.example.net/finance-db` or `s3:https://s3.example.net/finance-manifest`, an access key ID and its secret. Use the exact S3 endpoint and bucket from your backup provider. Keep tracing disabled. The database repository password was generated in section 9. Never generate a replacement for a repository you need to recover.

```bash
set +x
python3 - "$S/backup" <<'PY'
from pathlib import Path
from getpass import getpass
import json, secrets, sys
folder = Path(sys.argv[1])
with (folder / 'manifest.password').open('x') as f:
    f.write(secrets.token_urlsafe(48) + '\n')
locations = set()
for kind in ('database', 'manifest'):
    values = {key: getpass(kind + ' ' + key + ': ').strip()
              for key in ('RESTIC_REPOSITORY', 'AWS_ACCESS_KEY_ID', 'AWS_SECRET_ACCESS_KEY')}
    url = values['RESTIC_REPOSITORY']
    if not all(values.values()) or not url.startswith('s3:https://') or url in locations:
        raise SystemExit('Use two distinct HTTPS S3 repositories')
    locations.add(url)
    with (folder / (kind + '.json')).open('x') as f:
        json.dump(values, f)
PY
# Only for new empty repositories, after escrow and verification
python3 - <<'PY'
import sys
sys.path.insert(0, 'scripts')
from vps import repository
for kind in ('database', 'manifest'):
    repository(kind, 'init')
PY
python3 scripts/vps.py manifest
python3 scripts/vps.py backup
python3 scripts/vps.py snapshots
python3 scripts/vps.py prune
```

The [VPS operator script](../scripts/vps.py) exports a consistent read-only PostgreSQL snapshot. It records financial totals and a SHA-256 checksum and omits the live access marker. Database staging uses `$D/.backup-stage` on the encrypted disk. Allow at least the size of the full dump plus free headroom. Inspect leftover staging after interruption before restarting. The manifest process locks the current catalog only while copying it. It uploads the encrypted entries into the second repository. Replication is asynchronous. If an outage could have lost a recent deletion, keep recovery closed until the most recent suppression state is independently established.

#### Timers and real alerts

Use an HTTPS webhook receiver that accepts JSON with `service`, `source`, `state` and `checks`. Route firing and resolution events to an attended channel. Use an adapter if your alerting system expects another format. The URL may contain a secret. Keep it in a 0600 file. Test delivery and document escalation. Notifications contain check names only.

```bash
set +x
read -rsp 'HTTPS alert webhook URL: ' hook
printf '\n'
printf '%s\n' "$hook" > /etc/finance/webhook.url
unset hook
chmod 0600 /etc/finance/webhook.url
python3 scripts/vps.py test-alert
python3 scripts/vps.py watch
# Point the scheduled services at this verified release
ln -sfnT "$R" /opt/finance/current
install -m 0644 infra/host/finance@.service /etc/systemd/system/
for job in backup manifest prune watch; do
  install -m 0644 "infra/host/finance-$job.timer" /etc/systemd/system/
done
systemctl daemon-reload
systemctl enable --now finance-{backup,manifest,prune,watch}.timer
systemctl list-timers 'finance-*'
```

Timers run on server time. Database backup runs at 00:10 and 12:10, manifest replication every ten minutes, pruning at 03:30 and monitoring every five minutes. The daily prune starts database expiry at 34 days for a 35-day ceiling. Only recent manifest snapshots are kept, with pruning starting at one day. Always use the latest independently verified manifest. An expired last backup is still expired. Check each service after a scheduled run with `journalctl -u finance@backup.service` and the corresponding other names. Alert thresholds include stale backup, manifest and prune results, unhealthy containers, overdue or failed jobs, 80% mail usage, 15% remaining disk space and private database certificate expiry within 30 days. Configure a separate check for missing host heartbeats and failed systemd units, since a failed host or broken webhook cannot alert about itself.

On this dedicated host, review the impact of the system-wide journal policy. Install the following only after confirming compatibility with your other logs. Keep the existing Caddy and application rotation settings. The watch job removes expired allowlisted logs. Test with disposable files and inspect actual retention after a reboot.

Ubuntu 24.04 logrotate needs an account name. Reserve host UID and GID 10001 for this stack before creating data. Stop if either ID or the name `financelog` is already in unrelated use. The locked account has no login shell. It shares Caddy's file ownership and receives traversal permission on the two parent directories so it can reach the log directory. Do not grant anyone access to this account. On upgrades install `acl` and `logrotate` first. Run in the root release shell with error handling enabled.

```bash
set -eu
mountpoint -q /srv/finance
test "$D" = /srv/finance/data
if ! getent group financelog >/dev/null; then
  groupadd --gid 10001 financelog
fi
test "$(getent group financelog | cut -d: -f3)" = 10001
if ! getent passwd financelog >/dev/null; then
  useradd --uid 10001 --gid 10001 --no-create-home --no-log-init \
    --home-dir /nonexistent --shell /usr/sbin/nologin financelog
fi
test "$(getent passwd financelog | cut -d: -f3-4,6-7)" = '10001:10001:/nonexistent:/usr/sbin/nologin'
test "$(passwd -S financelog | awk '{print $2}')" = L
setfacl -m u:financelog:--x /srv/finance "$D"
runuser -u financelog -- test -w "$D/logs"
install -d /etc/systemd/journald.conf.d
install -m 0644 infra/host/journald-finance.conf /etc/systemd/journald.conf.d/finance.conf
install -m 0644 infra/host/finance-logs /etc/logrotate.d/finance
logrotate --debug /etc/logrotate.d/finance
systemctl restart systemd-journald
systemctl enable --now logrotate.timer
```

**Independent probe.** On a second Ubuntu host outside the VPS failure domain, install Python 3 and CA certificates. Copy just `scripts/vps_watch.py`, `infra/host/finance-probe.service` and `infra/host/finance-probe.timer` from the reviewed release to a private directory. From there as root run the following. Supply your domains and a separate alert URL. The probe needs access from an approved egress IP during restricted testing. Keep the tester restrictions in place.

```bash
umask 077
install -d -m 0700 /etc/finance /opt/finance
install -m 0600 vps_watch.py /opt/finance/
install -m 0644 finance-probe.service finance-probe.timer /etc/systemd/system/
printf '%s\n' '{"app":"app.example.com","api":"api.example.com"}' > /etc/finance/probe.json
read -rsp 'Probe webhook URL: ' hook
printf '\n'
printf '%s\n' "$hook" > /etc/finance/webhook.url
unset hook
systemctl daemon-reload
systemctl start finance-probe.service
systemctl enable --now finance-probe.timer
```

The probe checks both HTTPS origins, public certificate expiry within 14 days, frontend configuration and API environment every two minutes. Test a controlled outage and recovery with a human recipient. Check that the monitoring system independently detects a stopped probe.

## 13. Updates, rollback and troubleshooting

### Upgrade an existing VPS to this package

Use this procedure for either an existing V20 database or a previous V21 installation. **Fresh installations use sections 6–11 instead.** V20 needs the [V21 migration](../finance-tracker-springboot/src/main/resources/db/migration/V21__access_epoch.sql). It preserves valid sessions during an in-place upgrade. Already revoked access cannot be recovered.

This release changes the frontend, API, database access rules, Caddy configuration and Docker network together. Schedule downtime. Back up the database and the independent current manifest first. Preserve data directories, all keys, hostnames and existing PostgreSQL major version. Use the new release tar, both promoted digests and [section 8 shell setup](#shell-setup-for-first-run-and-later-logins). Save the previous environment and release directory. Update the existing file with the new values including `SUPPORT_DB_USER`, `MAIL_RECOVERY_RESERVE` and `REGISTRATION_OPEN=false`. Pull the images. Do not regenerate secrets or run initialization. Pause ingress and any operations timers and wait for active jobs to finish.

```bash
install -d -m 0755 "$D/previous"
# With the current frontend still running, retain its assets
python3 scripts/vps.py assets
# Required once to replace the old network. Preserve all volumes and host data.
dc down
dc up -d --wait --wait-timeout 240 postgres
dc --profile tools run --rm --no-deps migrate
dc exec -T -e PGPASSFILE=/run/secrets/migrator.pgpass postgres \
  psql -X -v ON_ERROR_STOP=1 -U finance_migrator -d finance < "$SQL/runtime-grants.sql"
dc up -d --no-deps --wait --wait-timeout 300 api frontend
dc exec -T api bash /app/healthcheck.sh
dc up -d proxy
```

Verify an existing session, an unexpired link and an older frontend tab. Recheck the tester restriction. Configure the new services in section 12, update the scheduled release link and recheck backups. Never clear the marker for this upgrade.

### Restarts and restores

**Ordinary restarts** preserve live sessions, pending verification and password-reset links, invitations and pending delivery jobs. This includes API container replacement when changing `REGISTRATION_OPEN`. Normal expiry and explicit revocation still apply. Time spent offline counts toward expiry. Password resets and email verification continue to invalidate the affected user's previous sessions. The API still verifies the independent manifest, reapplies deletions and runs expiry checks before it becomes ready.

**Database recovery is different.** The [VPS backup command](../scripts/vps.py) includes the schema of `public.access_epoch` and excludes its row using [pg_dump's table data exclusion](https://www.postgresql.org/docs/17/app-pgdump.html). Preserve `--exclude-table-data=public.access_epoch` when adapting the backup job. The VPS recovery helper clears the destination marker before startup and checks restored access. The API records a new epoch and revokes restored sessions, outstanding tokens, invitations and stale deliveries together in one transaction. A failure rolls back that transaction and keeps readiness closed.

**Prefer the [automated recovery steps](#recover-on-a-separate-isolated-host).** The SQL below describes the manual fallback. Use only one procedure.

**Manual restore only, including a disk snapshot, point-in-time recovery or an older backup.** A full copy may include the old marker. The app cannot distinguish that copy from the running database automatically. Keep the destination isolated with every API and worker stopped, restore the current independent manifest and keys, apply migrations through V21 and reapply grants. Confirm the destination before running the following command. It is deliberately destructive to outstanding access on the restored database. **Never run this for a restart, a registration change or a normal upgrade.**

```bash
dc exec -T -e PGPASSFILE=/run/secrets/migrator.pgpass postgres \
  psql -X -v ON_ERROR_STOP=1 -U finance_migrator -d finance \
  -c 'SET ROLE finance_owner; DELETE FROM public.access_epoch;'
```

Start the API with ingress still closed. Check readiness and run the following read-only check before signing in. The expected result is `1 | 0 | 0 | 0 | 0` in column order. Keep traffic closed if it differs.

```bash
dc up -d --no-deps --wait --wait-timeout 300 api
dc exec -T -e PGPASSFILE=/run/secrets/migrator.pgpass postgres \
  psql -X -v ON_ERROR_STOP=1 -U finance_migrator -d finance <<'SQL'
SET ROLE finance_owner;
SELECT (SELECT count(*) FROM public.access_epoch) AS markers,
       (SELECT count(*) FROM public.spring_session) AS sessions,
       (SELECT count(*) FROM public.session_metadata) AS session_records,
       (SELECT count(*) FROM public.identity_tokens WHERE consumed_at IS NULL) AS unused_tokens,
       (SELECT count(*) FROM public.invitations WHERE state='PENDING') AS pending_invitations;
SQL
```

Verify deletion suppression and financial totals before reopening. Do not restore the epoch row or create one by hand. Follow the [privacy recovery procedure](privacy-retention.md#independent-manifest-and-restore-procedure).

### Recover on a separate isolated host

Never test recovery against the live database. Stop all writers, workers, scheduled publishers and ingress on the recovery target. Use a fresh project on another host. For a planned cutover, quiesce the source API, take a final backup and independently replicate the current manifest. Fence the old host before moving traffic.

1. Install the reviewed release, same PostgreSQL major version, encrypted mounts and Docker prerequisites. Set `REGISTRATION_OPEN=false`. In the root release shell, create `/etc/finance/recovery-only` with `touch`. Never enable the production timers on a recovery host. Keep both ingress ports blocked.
2. For a **logical restore to an empty host**, use sections 9 and 10 only through first-time cluster initialization to generate fresh database credentials and private TLS. Do not migrate, start the API or create a fresh manifest on the recovery target. In the section 9 generator omit the line that creates `manifest-v1` and the generation of the HMAC key, object, support, deletion and restic keys. Supply the preserved keys from escrow instead. Keep `$M` empty, mode 0700 and owned by 10001. Restore both repository configurations with read/recovery access including restic lock operations, both restic passwords, required API secrets and all historical encryption key versions. Verify ownership and permissions. Do not reuse the original host's database passwords in a fresh logical restore.
3. Start PostgreSQL alone. Confirm the new database is empty. Check the most recent manifest snapshot time and identity against independent source evidence. Do not assume a stale catalog is acceptable. Use the full 64-character IDs. On this host use the keys from the selected database release plus any newer versions used by the current independent manifest. Choose the database snapshot by recovery point and use the **latest** manifest. Recovery commands require both the sentinel file and the explicit flag.

```bash
dc up -d --no-deps --wait --wait-timeout 240 postgres
python3 scripts/vps.py snapshots
manifest_id='REPLACE_WITH_CURRENT_MANIFEST_ID'
db_id='REPLACE_WITH_DATABASE_SNAPSHOT_ID'
python3 scripts/vps.py restore-manifest --isolated-recovery --snapshot "$manifest_id"
python3 scripts/vps.py restore-db --isolated-recovery --snapshot "$db_id"
python3 scripts/vps.py start-recovered --isolated-recovery
```

The database helper accepts the new VPS backup format. It checks the digest, imports in one transaction, compares financial totals, migrates, grants access and clears the restored marker. The final step refuses a populated marker, starts only the API and checks old access and household balances. The proxy stays stopped. Inspect application readiness, re-applied deletions, storage dependencies and reconciled financial totals. A failed check requires investigation on the isolated host. Do not bypass it by manually inserting a marker. A brand-new database needs operator provisioning after restore.

**For physical snapshots, point-in-time recovery or external imports**, restore the database through its own trusted procedure instead of initializing a cluster over existing data. Keep restored containers from automatically starting. Restore matching DB credentials, the current independent manifest and keys, then start PostgreSQL only. Skip `restore-db`. Run `python3 scripts/vps.py prepare-copy --isolated-recovery` followed by `python3 scripts/vps.py start-recovered --isolated-recovery`. Do not use the manual SQL above in addition to this workflow.

Keep drills isolated permanently. Before an approved cutover, record recovery time, confirm the latest deletion and financial evidence, confirm the old host cannot write, archive the recovery sentinel outside `/etc/finance`, configure the new writer credentials and verify backup and monitoring success. Only then start the frontend and restricted proxy. Check both domains before reopening normal access.

### Repeatable releases

1. Push reviewed changes, pass all checks, promote the changed component and save release evidence. Keep previous images, deployment files, public configuration and migration inventory. Before replacing a running frontend, run `python3 scripts/vps.py assets` from the new release shell. It copies the running frontend’s hashed assets into `$D/previous/assets`. Nginx tries the current build first, then the read-only fallback. Test an already-open tab on a lazy route. Monitor disk growth and retire only bundles outside your supported rollback and open-tab window.
2. Serialize deployments. Use a new SHA-specific directory and a new archive from section 7. Preserve `/srv/finance`, `/srv/finance-manifest` and `/etc/finance`. **Skip all first-install initializers.** Re-enter the section 8 shell setup with the new SHA, save a dated copy of `production.env`, edit only the intended image references and review `dc config`. Treat PostgreSQL major upgrades as a separate planned migration.
3. Pull the new image using the section 8 login procedure. For frontend-only changes, use `dc up -d --no-deps --wait frontend`. For API changes, first verify a fresh recoverable backup. Pause traffic and stop the old API if needed. Review the migration inventory. Run the migration and grants commands in section 10 before starting the new API. Review [restart and recovery behavior](#restarts-and-restores) before replacing the database or restoring a snapshot.
4. If Caddy configuration or its mounted file changed, validate it again and run `dc up -d --force-recreate proxy`. Recheck readiness and HTTPS after every change. After validation, update `/opt/finance/current` to the approved release, review any host unit changes and repeat monitoring checks. Keep the previous release available until rollout checks pass.
5. **Rollback** by restoring the last compatible image digest and configuration for that component, selecting the matching release directory, recreating the service and checking it. Only revert API images when the schema is unchanged or compatibility has been explicitly tested. If a schema change fails, keep writes closed and assess a forward fix or a rehearsed recovery. Never automatically downgrade a database or restore an old deletion manifest. Avoid destructive volume cleanup.

### Local checks for this package

The updated build passed 154 backend unit and architecture tests, 65 Docker integration tests, 77 frontend unit tests, 30 desktop and mobile Chromium checks and 61 Python operations tests. The private Docker exercise used the production profile with synthetic credentials, local TLS, disposable volumes and no public ports.

| Exercise | Result |
| --- | --- |
| Proxy and registration | Two clients produced distinct IP quota entries. Registration was closed. The UI rejected mismatched policy versions. |
| Frontend | Previous hashed asset returned 200. Unknown asset and direct fallback URL returned 404. Capturing the prior build succeeded. |
| Support | Dedicated CLI listed, viewed, acknowledged and resolved a synthetic ticket. Three audit records were present. |
| Database | Restricted backup client used verified TLS. A local encrypted restic dump passed checksum verification, restored into a fresh database and matched the source totals. Recovery reset the access marker, passed startup checks and retained two synthetic support records. |
| Manifest | A Linux container exercised the independent catalog lock, local encrypted snapshot, restore, retention and repository check. |
| Ubuntu 24.04 | `systemd-analyze` accepted the service files and all five timer schedules. Logrotate ran with the locked account, truncated the active sample log and preserved its contents in a compressed archive. |
| Alerts | A separate HTTPS client detected the two short-lived local certificates. Notification and resolution were recorded with a simulated recipient. |

This exercise used local repository adapters and an isolated Docker network. It did not test remote S3 permissions, real webhook recipients, hosted Linux timers, actual LUKS devices, real Resend or R2 credentials, GitHub promotion or live DNS. Verify those on the restricted host before launch.

### Earlier local Docker checks for V21

The isolated Docker run used PostgreSQL 17.11 with 23 Flyway migrations through V21, the restricted database roles, Caddy HTTPS, disposable volumes and synthetic accounts. A private Mailpit inbox received the links under the rehearsal profile. The checks then used the production profile with the same database, keys and HTTPS origins.

| Check | Result |
| --- | --- |
| Replace the API with the production container | The original session returned the same user profile over HTTPS. |
| Recreate the production API with registration closed | The same user stayed signed in. The recipient accepted the existing invitation, the pending user verified their email, and the recovery user reset their password and signed in with the new one. |
| Restore a PostgreSQL dump taken before using the links | The dump contained the marker table with no row. On first startup the API created one row. PostgreSQL showed all three old sessions removed, no usable account links and the invitation marked revoked. |
| Verify another account after recovery | A newly issued verification link survived another API replacement. With registration closed, the user verified the email address and signed in. |
| Run `docker compose restart api` in production mode | Both users stayed signed in. The first user's ID and original authentication timestamp were unchanged. |

All 154 backend unit and architecture tests, 43 targeted Docker integration tests and 52 Python operations tests passed. The integration tests covered deployment roles, legacy migration, platform behavior and privacy recovery. The legacy migration test passed on a separate rerun after its OpenAPI request timed out during the combined run.

This exercise covered a local logical dump and restore. It did not exercise a hosted VPS, live email delivery, physical snapshot recovery or off-site backup transport.

### Previous registration test results (V20)

The earlier registration update was tested on 15 December 2026 before the V21 change. All 153 unit and architecture tests, 21 Docker-backed identity integration tests and 52 operations tests passed. The identity suite covered concurrent registration at the 100-account limit, verification through Mailpit and sign-in with registration closed.

The local Docker exercise used the Spring `prod` profile, a fresh PostgreSQL database with 22 migrations and a restricted Caddy HTTPS endpoint. The same backend image and database were used throughout, with only the API container recreated between settings. The Compose configuration used local image names, disposable volumes, internal networks, a local TLS issuer and synthetic provider credentials.

| Setting | `registrationOpen` | Signup response | Accounts after request |
| --- | --- | --- | --- |
| Unset | `false` | HTTP 503 `REGISTRATION_CLOSED` | 0 |
| `true` | `true` | HTTP 202 accepted | 1 |
| `false` | `false` | HTTP 503 `REGISTRATION_CLOSED` | 1 |

The new account could sign in after closure (HTTP 200). A separate container rejected `tru` at startup with the expected message. This test did not use live Resend or R2 credentials, send real mail, publish images or deploy to a VPS.

### Earlier deployment checks

On 15 December 2026 a disposable Windows copy retained the six workflows, passed the docs and inventory checks plus all 52 Python operations tests, and produced the 12-file VPS archive. Docker Desktop validated the merged Compose configuration and the proposed public Caddyfile. The runtime exercise used previously packaged CI outputs from `b9328d32` with verified file inventories, a production API URL for a test domain and the Nginx pin change in section 4. The old JAR in the original `target/` directory lacked current production settings. Never copy it to the server.

Using disposable Linux volumes, synthetic credentials, internal-only networks, local certificates and Docker-local logging, PostgreSQL 17.11 initialized and Flyway applied 22 migrations through V20 over verified TLS. The grants ran, all three health checks passed and the API became ready again after restart. HTTPS returned 200 for the app, runtime JSON and API service info with the expected CORS origin and closed registration. Unapproved clients, a missing asset and the management URL received 404.

The earlier deployment exercise did not run a new GitHub promotion, release scan, real DNS/ACME, Ubuntu disk and reboot checks, external providers or off-host recovery. Do not reuse these test artifacts or interpret local results as verification of your new commit.

### Where to look first

From the release shell, use `dc ps -a` and `dc logs --tail=80 postgres api frontend proxy`. Production also writes `$D/logs/application.log` and `$D/logs/caddy.log`. Inspect locally with restricted access. Redact sensitive information before sharing diagnostics.

| Symptom | First check |
| --- | --- |
| No Actions runs | `git ls-files .github/workflows` shows six files, Actions is enabled and the push went to the new repo's `main`. |
| Promotion refuses the SHA | All five successful push runs belong to the same main SHA, artifacts are available and release environment rules are satisfied. |
| GHCR rejects a pull | Check package access, token scope/expiry, SSO, lowercase image path and the user running Docker. |
| DB reports missing files or permission denied | Mounted encrypted path, empty versus initialized cluster, numeric UID 70, certificate modes, config files and bootstrap completion. |
| Migration or API TLS error | `postgres` SAN, correct `db-trust/ca.crt`, validity dates and `verify-full`. Keep TLS verification enabled. |
| API fails safety checks | Check explicit HTTPS origins, exact R2 endpoint format, a valid `REGISTRATION_OPEN` boolean, provider files and Spring's literal dotted DB filenames. |
| API never becomes ready | Check grants, private DB access, log permissions and the authenticated current deletion catalog. Never reset that catalog. |
| Signup state looks wrong | Verify the running backend digest, check the effective Compose value in section 11, recreate the API, refresh the browser and check whether 100 accounts already exist. |
| Caddy cannot issue certificates | Inspect DNS A/AAAA, proxy status, inbound TCP 80/443, port conflicts and writable Caddy mounts. |
| Tester sees 404 or 502 | For 404 check actual client egress IP and DNS-only routing. For 502 check upstream health and Compose network membership. Recreate proxy after changing its environment. |
| UI loads but API fails | Compare frontend runtime JSON, HTML origin metadata, CSP and CORS. Re-promote if the frontend points to localhost or the wrong domain. |

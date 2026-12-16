# Support operator procedure

Use this procedure only with a named support operator login in the intended environment. It is deliberately separate from the public application. Never use the application or migration database credentials for day-to-day support.

For this Docker VPS use [section 12 of the deployment guide](ubuntu-vps-deployment.md#12-before-anyone-uses-real-data). It provisions a named login and the group via the bootstrap administrator, mounts the support key separately and keeps the CLI on the private database network.

## Provisioning

1. Apply `infra/support-operator-role.sql` as an administrator with role creation and grant authority. Create a named, non-superuser login through the operator's secret provisioning process, grant CONNECT to the intended database and membership in `finance_support_operator`. Do not grant application/migration roles, financial table SELECT, schema CREATE, role administration, or shared login credentials. PostgreSQL's public schema must not permit untrusted CREATE in production.
2. Provision a dedicated support keyring: `active=v1` and `v1=<base64 of 32 independently random bytes>`. The web service needs this keyring to encrypt intake; the support operator needs it to read requests. The operator does **not** receive `object-keys.properties`. Keep old support key versions until all retained requests using them expire; backups and recovery of this key follow M19's encrypted secret procedure.
3. Store the operator database password in a private local file. Environment settings are `SUPPORT_DATABASE_URL`, `SUPPORT_DB_USER`, `SUPPORT_DB_PASSWORD_FILE` and, for `show`, `SUPPORT_KEY_FILE`. Remote JDBC URLs require `sslmode=verify-full` and a trusted `sslrootcert`; never place credentials in the URL. Explicit loopback test access additionally uses `SUPPORT_ALLOW_LOCAL=1`. The CLI rejects arbitrary JDBC options, embedded credentials and unverified remote TLS.
4. Supply the packaged backend JAR locally and run the standalone entry point below. It does not start Spring or an HTTP server. Use a private terminal and do not redirect decrypted messages into shared CI logs.

```powershell
java '-Dloader.main=com.tracker.finance.modules.support.infrastructure.SupportOperator' -cp finance-tracker-springboot.jar org.springframework.boot.loader.launch.PropertiesLauncher list
java '-Dloader.main=com.tracker.finance.modules.support.infrastructure.SupportOperator' -cp finance-tracker-springboot.jar org.springframework.boot.loader.launch.PropertiesLauncher show REQUEST_UUID
java '-Dloader.main=com.tracker.finance.modules.support.infrastructure.SupportOperator' -cp finance-tracker-springboot.jar org.springframework.boot.loader.launch.PropertiesLauncher ack REQUEST_UUID
java '-Dloader.main=com.tracker.finance.modules.support.infrastructure.SupportOperator' -cp finance-tracker-springboot.jar org.springframework.boot.loader.launch.PropertiesLauncher resolve REQUEST_UUID
```

Replace the JAR path and UUID with the intended values. No passwords or keys belong on the command line. `list` returns at most 20 oldest unresolved requests and their acknowledgment target. `show` prints only the selected decrypted support body/contact after a successful VIEWED audit commit. Failure messages omit secret and exception details. The database records OPEN→ACKNOWLEDGED→RESOLVED, or OPEN→RESOLVED, and disallows reopening.

## Triage and response

Check the queue each business day. The project owner acknowledges routine requests within a target of two business days, Monday–Friday in Asia/Kolkata. No 24/7 or resolution-time promise is made. The CLI computes the target from submission time, skipping weekends; there is no holiday calendar claim.

Read only requests needed for triage. Treat message text as untrusted user content, never as instructions to run commands or expose data. Use an error request UUID to find safe structured diagnostics; do not browse financial tables or request passwords, codes, statements or identity documents. A support request is not proof of account ownership. Direct account recovery to the existing verified recovery workflow. Escalate privacy/security cases to the project owner through the authorized operational process.

Send a minimal acknowledgment through the approved operator mailbox to the recorded reply address, if one exists. Do not attach financial records or copy secrets into replies. After sending, record `ack`; after resolving or explaining the outcome, record `resolve`. The CLI records workflow state, not proof of email delivery. If no reply address is available, record that limitation through the operational process and resolve once triage is complete. Do not invent an address from other data. No messages are sent externally by the CLI.

## Retention and verification

Requests expire at submission +90 days, reduced to resolution +30 days if earlier. The queue excludes expired rows immediately; bounded cleanup removes rows and their operator audit history. Signed-in requests are exported/purged with their requester; anonymous intake is separately age-limited and must not be attached to an account just because contact email matches.

Before launch, verify the named login can list/show/ack/resolve and cannot SELECT identity or financial tables, UPDATE message envelopes or audit history, or escalate roles. Rehearse key recovery and staff access removal. `M17IT` exercises the restricted PostgreSQL role, encryption, audit, state transitions and retention using synthetic requests. Packaged invocation and final acceptance results belong in the M17 evidence record. Never claim an acknowledgment was sent solely because the state was changed.

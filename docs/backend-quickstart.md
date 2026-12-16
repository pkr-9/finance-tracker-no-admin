# Finance Tracker backend

Independent Java 21 / Spring Boot 4.2 application with a checksum-pinned Maven 3.10.2 wrapper.

Run these commands from `finance-tracker-springboot/`. On Windows use `./mvnw.cmd` in place of `bash ./mvnw`. The full verification also uses Python 3.12 or later for the migration rehearsal.

```sh
bash ./mvnw --version
bash ./mvnw -B -ntp test
bash ./mvnw -B -ntp verify
```

`test` runs unit and architecture checks. `verify` also runs real PostgreSQL integration tests, enforces coverage, exports implemented OpenAPI and generates a CycloneDX dependency inventory. Docker with Linux containers must be running; missing Docker is a failed verification, not a skipped test.

Integration tests use dedicated configuration, fresh synthetic PostgreSQL, Mailpit and S3Mock. M02 supplies safe profiles, Flyway, durable commands/jobs and encrypted providers. Follow the [platform startup and handoff](platform.md); never automatically baseline an unknown existing database. [Server sessions](identity.md) replaced legacy JWT authentication. M20 removed the old runtime.

The Dockerfile builds independently and runs unit tests. Database integration must pass in CI before release. No frontend artifacts are required to build the backend.

See the [development guide](development.md), [current module status](module-status.md), [verification results](m21-api-outcomes.md), and [synthetic legacy fixtures](legacy-fixtures.md).

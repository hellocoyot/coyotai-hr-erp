# Development operations and recovery

## Migrations

Flyway executes versioned SQL using the migration login before JPA schema validation. Hibernate never creates or updates the schema. Do not edit an applied migration: add a new version with a forward correction. Startup must fail on a checksum or schema mismatch. There is intentionally no destructive automatic rollback or `clean` command.

Before applying production migrations, take a verified PostgreSQL backup using a controlled administrative identity so RLS does not silently omit tenant rows. Test restoration to a separate database. For a failed transactional migration, inspect PostgreSQL/Flyway history and error logs, correct the unapplied migration, and retry only after verifying rollback. Never run Flyway repair to hide an unexplained checksum difference. For an already committed bad migration, prefer a forward fix; restore a backup only with an explicit recovery plan and reconciliation of subsequent writes.

## Database roles

The initialization script creates separate non-superuser migration and application accounts. The migration login owns the tables and grants the runtime only explicitly needed operations. Use managed credentials and rotation in deployed environments. PostgreSQL's bootstrap administrator is only for local setup/test fixtures, never application runtime.

Do not delete development volumes as a routine fix. They contain database and Keycloak state. Bootstrap scripts and realm import apply only when initializing new state. Use new migrations and deliberate administrative changes for existing state.

## Health and observability

`/actuator/health` is public and exposes only a summary. Liveness/readiness endpoints are available. A server-generated UUID appears in `X-Correlation-ID`, application errors and log context; client-supplied correlation strings are not trusted. Standard logs go to stdout for collection by the deployment's logging system. SQL binding logging is not enabled. No secrets, token payloads or passwords are logged by application code.

## Production prerequisites remaining

- The included Nginx image serves the built frontend and proxies `/api`, `/oauth2` and `/login` through one origin. Adapt and validate its external host/TLS configuration for deployment.
- TLS, secure cookies, correct external redirect URIs and a fixed trusted identity issuer.
- Persisted production Keycloak or another configured standards-based provider; SMTP, MFA and recovery policies.
- Do not ship development realm fixtures, development passwords, `start-dev`, or the Vite dev server.
- Configure trusted reverse proxies explicitly before enabling forwarded-header processing.
- Separate dedicated-deployment infrastructure and restrict tenant ID as documented.
- Implement and validate the remaining Phase 0 services and permissions before production use.

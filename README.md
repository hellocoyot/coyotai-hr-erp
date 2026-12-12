# HR Management ERP

Current development checkpoint (6 December 2026): [Master audit and ordered backlog](docs/MASTER_DEVELOPMENT_AUDIT.md), [completed Stage 0 stabilization evidence](docs/MASTER_DEVELOPMENT_PROGRESS.md), and [master requirements](docs/MASTER_DEVELOPMENT_REQUIREMENTS.md). The local recruitment-through-selection release is verified; offers and later lifecycle modules remain pending as tracked there.

Modular monolith: Java 21, Spring Boot 4.2, React 19 / TypeScript / Vite, PostgreSQL 17 and Flyway. The application includes the tenant-isolated foundation, Employee Management core, ESS/onboarding, and integrated time/attendance, shared approvals, leave accounting and overtime/comp-off core workflows. The complete Phase 0–3 acceptance checklists remain unfinished. See [Phase 3 verification](docs/PHASE_3_DEVELOPMENT.md) and [the remaining backlog](docs/PENDING_WORK.md), alongside the earlier [Phase 0](docs/DEVELOPMENT.md), [Phase 1](docs/PHASE_1_DEVELOPMENT.md) and [Phase 2](docs/PHASE_2_DEVELOPMENT.md) reports.

## Local setup

Prerequisites: Java 21, Maven 3.9+, Node 24, and a running Docker engine. No existing application or Git repository was present when implementation began.

From the repository root, in PowerShell:

```powershell
Copy-Item .env.example .env
docker compose up -d --build
```

The Compose file is **for local development**. It binds services only to loopback, uses Keycloak development mode, and disables secure cookies for local HTTP. `.env` is ignored; do not commit real secrets. Database bootstrap runs only for a new Postgres volume. Changing `.env` does not rotate existing database passwords.

Compose builds and serves the frontend through Nginx on port 5273. For frontend development with hot reload, stop that container (`docker compose stop frontend`) and run in another terminal:

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open [the local workspace](http://localhost:5273). API health is [available here](http://localhost:8280/actuator/health). Local OpenAPI UI is [available here after authentication](http://localhost:8280/swagger-ui/index.html). API docs are disabled by default outside Compose. Swagger's bearer authorization supports tokens with issuer and `hrerp-api` audience.

Keycloak is [at localhost:8180](http://localhost:8180). The bootstrap administrator is `admin` with the password from `.env`. Password recovery and MFA are identity-provider capabilities; configure SMTP and the authentication flow in Keycloak before enabling them for users. Invitations, ERP role assignment and user lifecycle screens arrive in Stage 3.

### Optional development workspaces

After the backend has migrated the database:

```powershell
Get-Content -Raw infrastructure/dev/seed.sql | docker compose exec -T postgres psql -U postgres -d hrerp -v ON_ERROR_STOP=1
```

This is repeatable and creates two explicitly labeled development clients and memberships, never employee records. The imported realm contains local fixture accounts `dev.admin` and `academy.admin`, with initial password `Development-only-123!`. The first can switch between both clients; the second has only Academy access. These fixture accounts and the SQL must never be loaded into a production identity provider or database. The local realm is imported only on initial startup; existing realms are not overwritten.

To create the Phase 1 Employee Management fixture roles and organization masters, run this opt-in local fixture after migration:

```powershell
Get-Content -Raw infrastructure/dev/seed-employee-foundation.sql | docker compose exec -T postgres psql -U postgres -d hrerp -v ON_ERROR_STOP=1
```

This explicitly grants HR permissions to the named local fixture identities and creates organization/classification masters. It does not seed employees or private personal information. Migrations never automatically grant employee permissions. Sign in again, then use **Employees** or **Organization masters**. Roles/scopes currently require controlled database administration; the full administration UI is still outstanding.

The employee core supports a scoped directory/summary, registration, persistent drafts, public/private profile edits, dated assignments, reporting managers, controlled record/lifecycle/probation states, immutable history, organization/classification masters, and scoped CSV master export. Authorized HR can link existing tenant memberships to published employee records. The employee portal derives its own record from that link, supports configurable direct contact edits, and shows real onboarding tasks and in-app notifications. Onboarding templates publish immutable versions; instances retain frozen tasks, owner assignments, due dates and action history. See [employee design](docs/EMPLOYEE_ARCHITECTURE.md) and [self-service/onboarding design](docs/SELF_SERVICE_ONBOARDING_ARCHITECTURE.md).

Documents/photos, custom fields, invitations, CSV/Excel import, TEAM/direct-report scopes, HR requests, generated letters, policies/announcements, email/reminders and the full reports suite remain outstanding. An `OWN` membership scope is supported for linked self-service; it does not authorize HR assignment changes. Migrations never expand existing user role grants automatically. The foundation fixture is now limited to Phase 1 rights.

Phase 2–3 local demo permissions require a separate, explicit access change. Review `infrastructure/dev/seed-phase2-phase3-permissions.sql` before running it as the local database administrator. It adds only the listed permissions to the existing fixture HR roles for `dev.admin` (Northstar/Academy) and `academy.admin` (Academy), refusing unexpected role recipients/scopes. The user explicitly approved this bounded script during browser QA, and it has been applied locally. These roles are combined demo HR/ESS roles; pure employee and branch roles are tested separately in disposable databases.

The Time configuration, Shift schedule, Daily attendance, Approval inbox, Leave configuration, Leave applications, Overtime and Reports screens use actual APIs. The employee portal adds My schedule, attendance/punches, leave/balances and overtime. Calendars, policies and resolved work dates retain immutable versions; raw events and leave ledger entries cannot be updated by the runtime role. See [time and leave design](docs/TIME_LEAVE_ARCHITECTURE.md) for rules, permissions and limitations. No attendance, leave or payroll records are seeded in production screens.

The recruitment core adds versioned sources/reasons/pipelines, independently approved manpower, approved-capacity vacancies, separate candidate profiles, applications, stage history, board view and scoped dashboard totals. The explicitly approved local script `infrastructure/dev/seed-phase5-recruitment-permissions.sql` has granted its 13 listed rights to the existing Academy fixture HR role used by both demo accounts; it does not change accounts or membership scopes. Select **Future Academy** to use the recruitment navigation. Interviews, offers/conversion and later employee lifecycle workflows remain pending; see [Phase 5 status and browser evidence](docs/PHASE_5_DEVELOPMENT.md).

### Run the backend without a container

Start just the dependencies with `docker compose up -d postgres identity`. Load the local environment into the current PowerShell process (the checked-in values contain no expressions):

```powershell
Get-Content .env | Where-Object { $_ -match '^[A-Z_]+=' } | ForEach-Object {
  $entry = $_ -split '=', 2
  [Environment]::SetEnvironmentVariable($entry[0], $entry[1], 'Process')
}
$env:SESSION_COOKIE_SECURE = 'false'
$env:SERVER_PORT = '8280'
Set-Location backend
mvn spring-boot:run
```

## Checks

```powershell
# Requires Docker: real PostgreSQL + HTTP requests + signed JWTs.
mvn -f backend/pom.xml verify
npm --prefix frontend run build
```

Integration tests create disposable PostgreSQL containers with separate migration and runtime roles. They do not use H2 or bypass RLS. Tests intentionally fail when Docker is unavailable. GitHub Actions runs both checks.

## Architecture and deployment

See [security and database design](docs/ARCHITECTURE.md), [time/leave architecture](docs/TIME_LEAVE_ARCHITECTURE.md), [payroll development status](docs/PHASE_4_DEVELOPMENT.md) and [operations and recovery](docs/OPERATIONS.md). Payroll now has a partially implemented monthly configuration/calculation/approval core. Statutory adapters, monetary overtime pricing, payments, revisions/arrears, loans, settlements, full reports and acceptance remain incomplete. Payslip APIs exist; their UI is pending. No existing demo role receives payroll rights automatically. Employee, attendance and leave values come from real scoped APIs. Advanced time/leave policies, ingestion adapters, scheduled jobs and production acceptance remain in the backlog.

The frontend image serves the production bundle and proxies API/authentication requests through the same origin. Vite provides the equivalent proxy during frontend development. Production TLS/proxy trust configuration, object storage and a production identity-provider deployment remain future integration work. Compose is not a production deployment template.

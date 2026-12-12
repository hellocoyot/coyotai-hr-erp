# Phase 1 — Employee Management work log

## Stage 1: Existing project analysis

The Phase 1 brief assumes a completed Phase 0. Inspection found a smaller verified foundation: OIDC browser sessions/JWT validation, membership-aware tenant selection, transaction-local PostgreSQL RLS, a read-only organization profile, React Query/routing/shared states, Docker Compose, and 21 security integration tests.

Missing prerequisites: organization masters, permission/role assignments, branch/entity scope resolution, usable audit writes, document storage, custom-field definitions, invitations/notifications and workflow services. These must not be represented as existing functionality or replaced with duplicate employee-specific frameworks.

Reuse the current package boundaries, TenantTransactions, identity mapping, API errors, correlation IDs, frontend API client, and shared UI. Keep the tenant ID in the existing `/api/v1/tenant/{tenantId}/...` route convention. Applied V1 remains unchanged.

## Implementation checklist

- [x] Inspect existing backend, frontend, schema, security and shared services.
- [x] Establish permission catalog, database-backed role assignments and core organization prerequisites.
- [x] Extend tenant execution with explicit branch/entity scopes while preserving the original fail-closed profile access.
- [x] Stage 2 core: normalized employee, employment, effective assignment, private/contact, classification, code-generation and immutable history models.
- [x] Stage 3 core: permission-aware APIs, validated assignment/status/manager changes, tenant isolation and audit writes.
- [x] Stage 4 core: API-backed directory, summary, filters, sorting and pagination, preserving filters on profile return.
- [x] Stage 5 core: validated four-step registration and persistent, recoverable drafts. The complete six-step document/custom-field flow remains pending shared services.
- [x] Stage 6–7 core: public/private/employment profile views, controlled edits, manager selection and visible employment history.
- [ ] Stage 8: reuse shared document/custom-field/identity services after their missing prerequisites are implemented.
- [ ] Stage 9: validated, reviewable and retry-safe CSV/Excel imports.
- [ ] Stage 10: scoped reports/exports, remaining widgets, complete regression and browser QA.

Do not claim Phase 0 or Phase 1 complete until their actual acceptance checks pass. Do not expose unavailable document, invitation, import or custom-field actions as working features. No attendance, leave or payroll calculations are in scope.

## Verification

Final `mvn verify`: BUILD SUCCESS, **37 tests passed, 0 failures/errors/skipped**, including all original 21 security tests. The added cases cover registration, private-field separation, explicit permissions, branch/legal-entity scope, cross-tenant references, concurrent code generation, duplicate/manual codes, draft recovery/publication, dated assignments, stale updates, circular managers, independent record status, master cycles/dependencies and safe CSV export. TypeScript/Vite production build also passed. Local Flyway history reports V1–V5 applied successfully; existing V1 was not modified.

## Stage reports

### Stage 1 — Analysis

Completed: inspected existing modules and documented the gap between the brief and checkout. Reused existing security/transactions/API/UI infrastructure. Files: this log and the preserved `PHASE_1_REQUIREMENTS.md`. No database changes at analysis stage.

### Prerequisites and Stage 2 — Models

Completed: permission/role assignment tables, branch/legal-entity scopes, canonical organization/classification masters, employee/public/private/contact models, dated employment/assignment snapshots, code policy/counters, append-only history and recoverable registration drafts.

Migrations: V2 permissions/organization; V3 employee core; V4 narrowly scoped write policies; V5 incomplete-employment draft persistence. V1 is unchanged. All applied successfully to disposable test databases and the existing local database. Runtime roles remain separate from migration roles.

Files: new migrations under `backend/src/main/resources/db/migration/`; `identity/authorization/AccessService` and `AccessController`; `organization/master/MasterService` and `MasterController`; `employee/EmployeeDtos`; `shared/audit/AuditService`; extended `TenantTransactions`. Optional development fixtures are in `infrastructure/dev/seed-employee-foundation.sql`; they create roles/masters, not employees.

### Stage 3 — Core APIs

Completed: scoped employee directory/detail/summary, idempotent registration, independent private details, basic edits, draft recovery/publication, dated employment changes, record status, history, code settings, and scoped master-report/CSV endpoints. DTOs, validation, authorization, optimistic versions and audit writes are connected. Files: `employee/EmployeeRepository`, `EmployeeService`, `EmployeeController`; extended `TenantIsolationTest` with real PostgreSQL and signed-token HTTP cases. See `EMPLOYEE_ARCHITECTURE.md` for exact endpoints, relationships and limitations.

### Stages 4–7 — Core UI

Completed: People navigation gated by effective backend permissions; directory filters/search/sorting/pagination/summary/export; four-step core registration; save/recover/publish draft; profile/private/contact edits; effective-dated employment/status/manager forms; history; organization/classification master add/edit/activate/deactivate. Tenant switches remount forms and clear People record routes. Documents and Access tabs are hidden because their services do not exist.

Files: `frontend/src/people/` types/API/forms/directory/wizard/profile/master components and styles; modified `App.tsx`, `api.ts` and `main.tsx`. TypeScript/Vite production builds passed. No new runtime libraries were needed.

Browser checks observed against the local Docker application: login; required-name validation; draft saving and recovery after refresh; publication; initial history; a dated NOTICE_PERIOD change with reason while retaining joining history; independent record deactivation; live directory counts/search; preserved search on the profile's return link; classification master creation/deactivation; tenant switching to Northstar with an empty independent directory; and the mobile directory at 390 × 844. The temporary viewport was reset. The synthetic `QA Verification` employee and `QA_TEST` classification created by browser QA remain INACTIVE in the local Academy fixture only. Automated employee fixtures live in disposable test containers.

Final local deployment: both application images built and restarted successfully. PostgreSQL and Keycloak remain running. The employee workspace is served through the same-origin Nginx proxy at `http://localhost:5273/people/employees`. No external deployment was performed.

### Subsequent Phase 2 increment

The Phase 2 increment adds existing-membership account linking/revocation and OWN self-service authorization. Its Account access tab is now available to authorized HR users. Invitations, documents and custom fields remain pending. See `PHASE_2_DEVELOPMENT.md` for the current scope and verification; earlier stage descriptions above record the Phase 1 state at that time.

### Remaining work and next stage

Phase 1 is not complete or production-ready. Next: implement the missing shared document/custom-field/identity/invitation services, then integrate Stage 8 employee documents and optional accounts, Stage 9 import, and the rest of Stage 10 reports/QA. Also pending: OWN/DIRECT_REPORTS/TEAM scopes, role/scope administration UI/APIs, module/subscription entitlements, reference-data completeness, configurable mandatory fields, branch-owned drafts, future-dated/same-day employment corrections, complete master/history pagination, and full dedicated/customer deployment validation. No attendance, leave or payroll business logic was added.

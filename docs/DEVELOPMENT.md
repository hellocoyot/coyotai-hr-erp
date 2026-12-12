# Phase 0 development checklist

## Initial inspection

- [x] Inspect project: the directory was empty, with no frontend, backend, migrations, AGENTS.md, dependencies or Git metadata.
- [x] Confirm installed Java 21, Maven, Node and Docker.
- [x] Select module structure and security architecture before domain expansion.
- [x] Use local repository development for the explicitly required Spring Boot/PostgreSQL stack.

## Stage 1 — Project foundation

- [x] Maven / Java 21 modular monolith.
- [x] PostgreSQL, separate migration/runtime credentials, Flyway versioned migration.
- [x] API DTOs, stable application/security errors, correlation IDs, health endpoint.
- [x] React/TypeScript application, shared API client, query cache, routing, loading/error/empty states.
- [x] Docker Compose development dependencies, Dockerfile and CI configuration.
- [x] Built frontend container with same-origin Nginx API/authentication proxy.
- [x] Backend/frontend builds, migrations, startup and health checks verified (see verification record).

Files: `backend/pom.xml`, `backend/src/main/resources/application.yml`, `backend/src/main/java/com/company/hrerp/`, `frontend/`, `compose.yml`, `infrastructure/`, `.github/workflows/ci.yml`.

Database: `V1__tenant_foundation.sql` creates tenants, global identities, tenant memberships, organization profiles and the foundation for append-only audit records. No speculative future-module tables are created.

## Stage 2 — Multi-tenant foundation

- [x] OIDC issuer/subject identity mapping; validated JWT issuer, audience, signature and expiry.
- [x] Membership-authorized tenant selection, active/trial status handling.
- [x] Transaction-local tenant/identity settings; no ThreadLocal, request-level or pool-session tenant state.
- [x] Forced PostgreSQL RLS and a runtime-role startup guard.
- [x] Authenticated tenant directory and read-only organization profile API/UI.
- [x] Dedicated-deployment tenant restriction with invalid configuration rejected at startup.
- [x] Real PostgreSQL tests with two isolated clients, multi-membership user, disabled users/memberships and suspended tenant.
- [x] 21 PostgreSQL integration tests passed, including isolation and dedicated tenant restriction.

Scope: authenticated tenant selection is implemented; verified custom-domain resolution is deferred. Branch and legal-entity scope resolution is deliberately denied until Stage 3. Profile writes are not exposed before permissions exist. The generic background-job mechanism, imports, exports, documents and workflows are not implemented; their isolation tests must be added with those services. No claim is made that future tables automatically inherit RLS.

## Stage 3 — Identity and permissions (next)

- [ ] User directory, invitations with hashed expiring tokens and notification delivery.
- [ ] Permission catalog, tenant-owned roles and assignments, platform assignments.
- [ ] Branch/legal-entity scope resolution and anti-escalation checks.
- [ ] Identity-provider invitation/recovery/MFA configuration and lifecycle integration.
- [ ] Authorization, last-admin protection, scoped record access and security-event tests.

## Stage 4 — Platform administration

- [ ] Retry-safe provisioning and lifecycle, separate platform interface.
- [ ] API-backed platform dashboard and paginated client directory/wizard/details.
- [ ] Subscriptions, entitlements, deployment registry and provisioning audit.

## Stage 5 — Organization management

- [ ] Complete profile editing and legal entities/branches/departments/designations/grades/locations.
- [ ] Hierarchical department cycle prevention, multi-branch applicability and dependency checks.
- [ ] Reusable validated forms, table/filter/sort/pagination components and audit views.

## Stage 6 — Configuration engine

- [ ] Typed setting definitions, scoped effective overrides, module configuration.
- [ ] Policies with immutable versions and custom field definitions/order.

## Stage 7 — Workflows

- [ ] Immutable published versions, sequential generic requests/tasks, authorized actions and history.
- [ ] Cancellation, rejection, reassignment, concurrency and cross-tenant tests.

## Stage 8 — Shared services

- [ ] Audit write integration and authorized search.
- [ ] In-app/email notification outbox, retries and templates.
- [ ] Private S3-compatible documents, metadata validation and authorized download.
- [ ] Reference catalogs, document templates and explicitly tenant-bound background jobs.

## Stage 9 — Integration and QA

- [ ] Full SaaS and dedicated deployment validation; production TLS and infrastructure configuration.
- [ ] Tenant-bound imports/exports/jobs; branch restrictions; cross-tenant documents/workflows.
- [ ] Provisioning retries/failures, migration recovery and final acceptance checklist.

## Verification record

On 27 November 2026:

- `mvn verify`: BUILD SUCCESS; 21 tests, 0 failures, 0 errors, 0 skipped. Tests use real PostgreSQL 17 in disposable containers, the actual restricted runtime role, Flyway, HTTP endpoints and signed JWTs.
- Isolation checks passed for unauthorized tenant selection, raw cross-tenant object reads, updates, deletes and inserts, and transaction context cleanup after commit/rollback with a single pooled connection.
- Invalid JWT issuer, audience, expiry and signature were rejected. Disabled users/memberships and suspended tenants were rejected. Unsupported branch scopes failed closed. Tenant users were denied platform access. Unrelated Authorization headers did not bypass CSRF.
- Dedicated mode filtered memberships and denied a different authorized tenant; malformed deployment configuration was rejected. This verifies the application restriction, not complete dedicated infrastructure provisioning.
- `npm run build`: TypeScript and Vite production build passed. npm dependency audit at installation reported 0 vulnerabilities.
- Backend Docker image built and started against the Compose PostgreSQL and Keycloak services. Flyway applied V1 on the new local database and validated the existing migration on container restart.
- Frontend Docker image built and started on port 5273, replacing the temporary Vite server. HTTP checks passed for the root page, SPA organization route, proxied session and health APIs, and the OIDC redirect. All four application/dependency containers are running locally.
- Development fixture SQL applied twice: the second pass inserted 0 rows across all four statements.
- Browser checks passed: OIDC authorization-code sign-in using the local fixture, API-backed membership listing, live health, organization profile, authorized tenant switching and CSRF-protected logout. Mobile sign-in layout was checked at 390 × 844; the desktop viewport was restored.

This record describes the original foundation increment. Subsequent Employee Management work adds core tenant role/permission assignments, branch/legal-entity scopes, organization/classification masters, transactional audit writes and scoped CSV master export; see [the Phase 1 work log](PHASE_1_DEVELOPMENT.md). These additions do not complete Phase 0's platform provisioning, subscriptions, shared documents, configuration, invitations or workflows. Neither phase is production-ready.

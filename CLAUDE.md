# CLAUDE.md

Guidance for Claude Code in this repository.

## Project
Multi-tenant **HR ERP SaaS**, sold by subscription to outside client companies.
- **Platform admin** (the product owner) manages all client companies, plans, modules and country rules.
- **Client company** admins, HR and payroll staff run HR for their own company only.
- **Managers and employees** use approvals and self-service (phone-friendly web app).

Product name: **Jolimate** (keep it in configuration and translations, not in code identifiers). Original requirements: `H R requirements.docx` (20 modules, written with Indian statutory terms). `PLAN.md` lists every requirement item mapped to a phase and step — use it instead of re-reading the .docx.

## Every session
- **Start:** read `STATUS.md` (current phase, next step, blockers). Before building a step, read its section in `PLAN.md` and its spec in `docs/specs/` if one exists.
- **End:** update `STATUS.md` — step statuses, a session-log row, new dated decisions, new questions for the owner. If scope changed, update `PLAN.md` too.
- Mark a step ✅ only when its "Done when" in PLAN.md is met and all tests pass. Don't start a new phase until the owner agrees the current one is done.

## Working with the project owner
- They build this alone with Claude (no developer team). Explain what you are doing and why in plain, simple English; define technical terms the first time you use them.
- HR, leave, attendance, payroll, approval and letter rules are **their** decisions. Don't guess: write them as questions in the module spec and ask. Choose technical details yourself and log notable choices in STATUS.md.
- Keep operations simple: prefer managed services and fewer moving parts.
- **Build only what `H R requirements.docx` and PLAN.md list.** If something extra seems needed (a feature, option or screen not in either), write it as a question to the owner first and build it only after they say yes. Features already built are kept but not extended without asking (owner's decision, 2026-12-18).
- Ask first before: deleting files or data, changing a logged decision, adding a paid service, pushing to git, deploying or publishing anything.

## Stack (decided — change only with the owner's agreement)
- **Backend:** Java 21, Spring Boot 4.x (pin the exact version), Maven wrapper, Spring Web, Spring Security, Spring Session (JDBC), Spring Data JPA / Hibernate, Flyway, Bean Validation, springdoc-openapi.
- **Database:** PostgreSQL 18.
- **Frontend:** React + TypeScript, Vite, React Router, TanStack Query, TanStack Table, React Hook Form + Zod, shadcn/ui + Tailwind CSS, react-i18next; installable PWA.
- **Local dev:** Docker Compose — PostgreSQL, S3-compatible file storage, mail catcher.
- **Tests:** JUnit 5, Spring Boot Test, Testcontainers (real PostgreSQL), Vitest + Testing Library, Playwright.
- **Hosting:** not decided (chosen in step 2.10, before the pilot go-live). Keep everything Docker-deployable and configured through environment variables.

## Layout (created in step 0.1)
```
backend/            Spring Boot modular monolith
frontend/           React app
docs/specs/         one spec per module, written before building it
docker-compose.yml  local services
PLAN.md  STATUS.md  CLAUDE.md
```

## Architecture rules

### Modules
- One Spring Boot app. One top-level package per module under `ai.coyot.hr`. Module list: PLAN.md §3.
- Modules talk only through public service classes or application events — never through another module's repositories, entities or internals.
- Inside a module: `api` (controllers, DTOs) · `application` (services) · `domain` (entities, rules) · `infrastructure` (repositories, adapters). Controllers never return JPA entities.

### Multi-tenancy — data isolation is rule #1
- Hierarchy: `tenant` (client company) → `legal_entity` (country, currency, payroll rules) → `location` (branch: time zone, holidays, weekly offs, geofence) → `department`. An employee belongs to one legal entity and one location at a time.
- Every tenant-owned table: `tenant_id uuid not null`, indexes that start with `tenant_id`, row-level security enabled **and forced**, with a policy on `tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid` (unset → no rows).
- Set `app.tenant_id` per transaction with `set_config('app.tenant_id', ?, true)` from the signed-in user's active tenant. Hibernate's `@TenantId` discriminator is the second lock.
- The runtime database user owns no tables and has no `BYPASSRLS`; Flyway runs as a separate owner user.
- Cross-tenant work happens only in the `platform` module, through explicit, audited services.
- **Every new tenant table gets isolation tests**: tenant A cannot read, change or delete tenant B's rows through the API or the repositories.
- Users are global (one email login) with per-tenant memberships; more than one membership → company switcher.

### Data, money, time
- Primary keys: UUID v7. snake_case names; plural table names (`employees`, `leave_requests`).
- Business tables carry `id, tenant_id, created_at, created_by, updated_at, updated_by, version` (optimistic locking).
- Money: `BigDecimal` + ISO 4217 currency code; database `numeric(19,4)`; round only at defined points, using the currency's minor units (some currencies have 3). Never `double` or `float`.
- Time: instants as `timestamptz` (UTC). Business dates (attendance day, leave day, payroll period) are `date` values worked out in the **location's** time zone. Use `java.time` only.
- Anything set by law or by country (statutory rates, slabs, limits, leave-law defaults, holidays) is **data with `effective_from` / `effective_to`**, never a constant in code.
- **Old records keep their old rule (owner's decision, 2026-12-24):** every company setting that changes how a day, leave or pay is worked out counts from a date (empty = today). A change must never rewrite earlier days unless the user picks an earlier date, and locked months never change. Apply this to every new module.
- Deactivate or archive business records instead of deleting them; hard delete only for tenant data-deletion requests.
- Schema changes only through Flyway: `backend/src/main/resources/db/migration/V<yyyyMMddHHmm>__<what>.sql`. Never edit an applied migration; add a new one.

### Security and privacy
- Every endpoint checks a permission `<module>.<action>` (e.g. `leave.approve`) and a data scope (own · team · department · location · legal entity · all). The UI hides what the backend forbids, but the backend is the real check.
- Sensitive fields (government ID numbers, bank accounts, salary, health, biometric/face data) are encrypted at rest, masked in API responses unless the caller has the permission, and access to them is logged.
- Audit-log every create/update/delete of business data (actor, tenant, entity, before/after), every login, and every platform "view as".
- Login: email + password (Argon2id or bcrypt), email verification, reset by email, lockout after failed attempts, server-side sessions in secure httpOnly cookies with CSRF protection. TOTP two-step login is required for platform admins and offered to company admins and payroll users (not built yet; needed before real client data).
- No secrets in git: configuration through environment variables; local secret files are git-ignored.
- Dependencies must allow a closed-source paid SaaS (Apache-2.0, MIT, BSD, EPL, LGPL are fine). **No AGPL/GPL** — e.g. not iText Core (AGPL). Check the licence before adding anything.

### Shared engines — reuse, don't rebuild
- Approvals → `workflow` engine. Never hand-code an approval chain inside a module.
- Letters and PDFs → `letters` template engine.
- Files → shared file storage (S3-compatible API).
- Email and in-app messages → `notification`.
- Scheduled jobs → shared scheduler with cluster-safe locking.
- Excel import/export, reports, dashboard widgets → the shared frameworks.

### API and frontend
- REST/JSON: company APIs under `/api/v1/...`, platform APIs under `/api/platform/v1/...`. Errors as RFC 9457 Problem Details. Paginate lists.
- OpenAPI is generated from the backend; the frontend uses a generated typed client — no hand-written request types.
- Frontend code by module under `frontend/src/modules/`. All visible text through i18n keys. RTL-safe styling (logical utilities such as `ms-*`, `me-*`, `ps-*`, `pe-*`, `start-*`, `end-*`). Self-service and attendance screens are mobile-first; check every screen at phone width.
- Show only the modules the tenant's plan enables and the user's permissions allow.

## Building a module
1. Write `docs/specs/<step>-<module>.md` from PLAN.md: screens, fields, rules, permissions, notifications, reports, edge cases, **questions for the owner**.
2. Get the answers; record them in the spec.
3. Build: migration (+ RLS + isolation tests) → domain and services (+ unit tests) → API (+ integration tests) → frontend.
4. Run all tests; show the owner with sample data; fix.
5. Update STATUS.md (and PLAN.md if scope changed).

**Done means:** spec questions answered and the spec met · RLS + isolation tests · unit tests for every rule and calculation (known-answer tests for attendance, leave and payroll) · integration tests on real PostgreSQL · permissions and data scopes enforced · audit entries written · sensitive fields masked · all text translatable · works at phone width · STATUS.md updated.

## Commands
Run from the repository root unless a folder is shown. The app: http://localhost:5173

| What | Command |
|---|---|
| Start local services | `docker compose up -d --wait` |
| Run backend (port 8080) | `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local` |
| Run frontend (port 5173) | `cd frontend && npm install && npm run dev` |
| Backend tests (Docker must be running) | `cd backend && ./mvnw test` |
| Frontend tests, lint, build | `cd frontend && npm test && npm run lint && npm run build` |
| Regenerate API types (backend running, `local` profile) | `cd frontend && npm run api:generate` |
| Browser test (app running; resets the sample admin's password, then deletes the test records it made) | `cd frontend && npm run e2e` |
| Test emails | http://localhost:8025 |
| First sign-in (local) | open the app, "Forgot password", `admin@example.test`, then use the link in the test mailbox |
| API documentation (`local` profile) | http://localhost:8080/swagger-ui.html |
| Stop services (data is kept) | `docker compose down` |

Local database: port 5433 (a PostgreSQL on this Mac already uses 5432).

## Git
- Remote: `origin` on GitHub (hellocoyot/coyotai-hr-erp), branch `main`. A separate, unrelated `master` branch also exists there; leave it alone.
- Commit locally, without asking, whenever something important is done and its tests pass: a finished step or feature, a bug fix, a rule or decision change, a meaningful update to STATUS.md or PLAN.md (owner's standing OK, 2026-12-18). Small commits with clear messages; STATUS.md updated first, in the same commit.
- Never commit when tests fail, and never commit just to save half-done work.
- Never push unless asked.
- Commit messages carry no "Co-Authored-By: Claude" line (owner's decision, 2026-12-19).
- Never commit `.env*` files, credentials, real employee data or uploaded files.

## Sample and test data
Never put real people's personal data in the repo, tests, logs or screenshots; use generated data. Files the owner shares are anonymised before anything from them is copied into the repo.

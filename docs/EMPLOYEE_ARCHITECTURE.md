# Employee core architecture and API

## Integration and security

The employee domain extends the existing modular monolith and reuses OIDC, membership lookup, dedicated-tenant restriction, transaction management, API errors and correlation IDs. New packages are `employee`, `organization.master`, `identity.authorization` and `shared.audit`. React People features reuse the shell, API client, query cache and shared states.

`TenantTransactions.inTenant` preserves the legacy TENANT-only profile restriction. `inScopedTenant` allows employee services to resolve ASSIGNED_BRANCHES and LEGAL_ENTITY scope. Every employee detail, directory, summary, report and export uses the same repository scope predicate. Assignment changes must remain in the actor's authorized scope. Unknown employee references return 404; unauthorized tenant selection returns 403.

Permissions come from active tenant-owned roles/assignments, never JWT role claims. Migrations assign no user roles. Runtime cannot grant roles or change memberships. Local role fixtures are explicit administrator-controlled development setup, not automatic customer provisioning. A complete role/scope administration interface remains outstanding.

Every new tenant-owned table has forced RLS and tenant-aware keys. PostgreSQL enforces tenant/permission boundaries. Branch/entity row scope is enforced in the repository/service; it is not claimed as a PostgreSQL branch policy. Private details/addresses/contacts require separate permissions. Public DTOs never contain those rows. Directory-only responses redact detailed probation, confirmation, grade and category fields. The employment endpoint requires its separate permission. Audit events do not copy private values, tokens or credentials.

## Relationships

```mermaid
erDiagram
 TENANTS ||--o{ EMPLOYEES : owns
 EMPLOYEES ||--o{ EMPLOYEE_EMPLOYMENTS : versions
 EMPLOYEE_EMPLOYMENTS ||--|| EMPLOYEE_ASSIGNMENTS : assigns
 EMPLOYEES ||--o| EMPLOYEE_PERSONAL_DETAILS : restricts
 EMPLOYEES ||--o{ EMPLOYEE_ADDRESSES : owns
 EMPLOYEES ||--o{ EMPLOYEE_EMERGENCY_CONTACTS : owns
 EMPLOYEES ||--o{ EMPLOYEE_HISTORY : records
 EMPLOYEES ||--o| EMPLOYEE_REGISTRATION_DRAFTS : recovers
 LEGAL_ENTITIES ||--o{ BRANCHES : contains
 BRANCHES ||--o{ WORK_LOCATIONS : contains
 LEGAL_ENTITIES ||--o{ EMPLOYEE_EMPLOYMENTS : employs
 EMPLOYMENT_TYPES ||--o{ EMPLOYEE_EMPLOYMENTS : classifies
 EMPLOYEE_CATEGORIES ||--o{ EMPLOYEE_EMPLOYMENTS : groups
 BRANCHES ||--o{ EMPLOYEE_ASSIGNMENTS : assigns
 DEPARTMENTS ||--o{ EMPLOYEE_ASSIGNMENTS : assigns
 DESIGNATIONS ||--o{ EMPLOYEE_ASSIGNMENTS : assigns
 JOB_GRADES ||--o{ EMPLOYEE_ASSIGNMENTS : grades
 WORK_LOCATIONS ||--o{ EMPLOYEE_ASSIGNMENTS : locates
 EMPLOYEES ||--o{ EMPLOYEE_ASSIGNMENTS : manages
 ROLES ||--o{ ROLE_PERMISSIONS : grants
 ROLES ||--o{ USER_ROLE_ASSIGNMENTS : assigns
 TENANT_MEMBERSHIPS ||--o{ USER_ROLE_ASSIGNMENTS : authorizes
 TENANT_MEMBERSHIPS ||--o{ USER_ACCESS_SCOPES : restricts
```

Major IDs are UUIDs; employee codes are tenant-unique and immutable. Employment/assignment foreign keys include tenant_id; assignments reference both employment and employee. Work-location/branch integrity has a composite FK. The service also validates branch/legal-entity consistency, active masters and department applicability.

## Transactions, drafts and lifecycle

Employee writes, code settings and master hierarchy mutations use a transaction-scoped advisory lock per tenant. This correctness-first baseline serializes writes to prevent manager-cycle, code and deactivation/reference races; measure contention before narrowing locks. Codes use an atomic counter update, never MAX+1. Prefix, padding and manual-code permission are tenant settings. Drafts reserve codes; gaps are allowed.

Registration accepts a UUID request key. Repeating the same key returns the original record without inserting or overwriting another; a different registration needs a new key. Draft basic/private information is saved in normal tables. Bounded draft JSON stores only incomplete employment inputs, which must pass full validation on publication. Drafts require TENANT scope and are excluded from active totals.

Record status, employment lifecycle, probation and login access remain independent. Transitions are controlled. Active reports must be reassigned before deactivation/exit. Manager checks cover authorized scope, active employment, same legal entity, self-reference and cycles. Employee records have no hard-delete API.

Employment changes close the previous snapshot on the day before the effective date and insert a new one. Partial unique indexes enforce one open employment and assignment. Changes must take effect after the current snapshot and no later than today's UTC date. Future scheduling, same-day corrections, rehire, and reversal of finalized confirmation are not implemented. Optimistic versions reject stale edits. Runtime can append history but cannot update/delete it; snapshots store previous/new values, reason, effective date and actor without private personal fields.

## APIs

Base: `/api/v1/tenant/{tenantId}`. Existing membership validation remains mandatory. Local Springdoc documents actual controllers/DTOs.

- `GET /access/permissions`: effective current-user permissions.
- `GET|POST /organization/masters/{kind}`, `PUT .../{id}`: allowlisted organization/classification masters. Kinds: legal-entities, branches, departments, designations, job-grades, work-locations, employment-types, employee-categories.
- `GET|POST /employees`: scoped directory / idempotent registration.
- `GET /employees/summary`: scoped total, active, probation, notice, inactive/exited and draft counts.
- `GET|PATCH /employees/{id}`: public profile / basic edit.
- `GET|PATCH /employees/{id}/personal`: restricted details, addresses, contacts.
- `GET|PATCH /employees/{id}/employment`: employment details / effective-dated change.
- `GET /employees/{id}/history`: authorized history, currently capped at 500 entries.
- `GET /employees/{id}/draft-employment`, `POST .../{id}/publish`: draft recovery/publication.
- `PATCH /employees/{id}/record-status`: independent non-draft activation/deactivation.
- `GET|PUT /employees/code-settings`: creation policy / authorized configuration change.
- `GET /employees/report`, `GET /employees/export`: scoped paginated master report and audited CSV export. Export excludes private fields, neutralizes formula prefixes, and requires narrowing above 10,000 records.

Directory/report query parameters: search, legalEntityId, branchId, departmentId, designationId, employmentTypeId, status, recordStatus, joinedFrom, joinedTo, page, size, sort, direction. Pages are zero-based, sizes capped at 100, sorts allowlisted with stable ID tie-breaking. Directory filters survive profile navigation. Tenant switching remounts forms and returns People pages to the new tenant's directory.

## Remaining limits

This is a core increment, not complete Phase 1. Remaining: shared S3 document/photo storage and verification; custom fields; user-account linking/invitations/notifications; OWN/direct-report/team scopes; CSV/Excel import preview/confirmation/jobs; grouped/new-joining/probation reports UI; role/scope administration; subscription/module entitlements. Master lookups cap at 1,000 and need server pagination for larger catalogs. Tenant-configured mandatory personal fields are not implemented. Drafts do not yet support branch ownership. History needs pagination beyond its 500-entry cap.

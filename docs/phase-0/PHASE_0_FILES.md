# Phase 0 files and functions

Java paths are under `backend/src/main/java/com/company/hrerp/`. The number after a function is its line.

### Login and who you are

| File | Functions | Job |
|---|---|---|
| `infrastructure/security/SecurityConfiguration` | Settings for the whole class | Login, logout, which addresses need sign-in |
| `infrastructure/security/CurrentIdentity` | `required` 14 | Who is signed in |
| `infrastructure/security/SecurityProblem` | `write` 9 | Error answer for blocked requests |
| `identity/authentication/SessionController` | `session` 13 | Tells the browser if you are signed in |

### Companies and data separation

| File | Functions | Job |
|---|---|---|
| `platform/tenant/MembershipController` | `memberships` 14 | Lists your companies |
| `platform/tenant/TenantMembershipRepository` | `available` 13 | Reads that list from the database |
| `infrastructure/tenancy/TenantTransactions` | `memberships` 36, `inTenant` 45, `inScopedTenant` 49, `execute` 53, `bindIdentity` 69, `setLocal` 74 | Keeps companies apart |
| `infrastructure/persistence/RuntimeRoleGuard` | Runs at startup | Stops the app if the database user is too powerful |

### Permissions and users

| File | Functions | Job |
|---|---|---|
| `identity/authorization/AccessController` | `permissions` 13 | Sends your permissions to the screen |
| `identity/authorization/AccessService` | `permissions` 14, `require` 18, `has` 23, `allows` 26, `requireScope` 37 | Checks permission and branch scope |
| `identity/user/MembershipDirectory` | `ownMembership` 19, `entries` 20, `requireAssignable` 31, `requirePermission` 32 | Lists a company's users |

### Company profile and organization lists

| File | Functions | Job |
|---|---|---|
| `organization/profile/OrganizationProfileService` | `get` 17 | Shows the company profile (view only) |
| `organization/master/MasterService` | `list` 33, `save` 42, `preventDeactivation` 101 | Legal entities, branches, departments, designations, job grades, work locations, employment types, employee categories |

Each has a matching `...Controller` that receives the request.

### Audit, approvals, notifications, errors

| File | Functions | Job |
|---|---|---|
| `shared/audit/AuditService` | `record` 13 | Records who did what |
| `shared/workflow/WorkflowService` | `publish` 36, `open` 45, `inbox` 53, `history` 54, `decide` 60 | Approval steps |
| `shared/notification/NotificationService` | `create` 18, `own` 23, `read` 29 | In-app notifications |
| `shared/exception/ApiErrors` | `application` 15, `invalid` 19, `conflict` 24, `timeout` 28 | Turns errors into answers |
| `infrastructure/observability/CorrelationFilter` | Runs on every request | Gives each request an ID |

### Screens and database

| File | Job |
|---|---|
| `frontend/src/App.tsx` | Sign in and out, company selector, menu, company profile |
| `frontend/src/people/OrganizationMasters.tsx` | Organization lists screen |
| `frontend/src/api.ts` | Sends requests to the backend |
| `backend/src/main/resources/db/migration/V1__tenant_foundation.sql` | Companies, users, memberships, audit log |
| `infrastructure/keycloak/hrerp-realm.json` | Local login settings and test accounts |
| `infrastructure/dev/seed*.sql` | Demo companies and permissions |

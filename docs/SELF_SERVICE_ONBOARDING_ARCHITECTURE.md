# Self-service and onboarding core

This increment implements the core of Phase 2 Stages 2–3 on the existing employee module. It is not the complete Phase 2 release. The original brief is preserved in `PHASE_2_REQUIREMENTS.md`; scope and verification are recorded in `PHASE_2_DEVELOPMENT.md`.

## Identity and data boundaries

An active `employee_user_links` row connects one published employee to one existing tenant membership. Partial unique indexes allow only one active link per employee and per membership. Linking neither provisions an identity nor changes roles, membership status or employee lifecycle. Revocation removes self-service access through that link. Authentication remains in the existing OIDC/BFF/bearer pipeline.

`/me` profile and dashboard endpoints accept no employee selector. They resolve the verified issuer/subject through the active tenant membership and link, then use the existing employee repository with OWN scope. Personal data and contact persistence reuse the existing employee personal-data service. Shared React presentation components render employee identity and employment facts in both HR and ESS. When the manager's record is outside own-record RLS, the portal shows “Assigned by HR” instead of disclosing another employee's name.

Runtime RLS checks the same membership/link for employees, employment, assignments and private/contact rows. ESS permissions grant no directory access or HR mutation rights. Existing TENANT, LEGAL_ENTITY and ASSIGNED_BRANCHES scopes continue to constrain HR operations. Suspended/inactive tenancy is rejected by the shared tenant transaction boundary.

The member picker returns only membership IDs, display names and active status. A restricted SECURITY DEFINER function is necessary because the runtime identity tables deliberately expose only the caller's identity. It independently verifies the original request issuer/subject and current tenant membership, active role grants and allowed permission. It has a fixed search path and no PUBLIC execute grant. V10 restricts the original own-identity policies to `hrerp_app`; bounded directory policies apply to the migration/function-owner role, avoiding recursive account/membership policies. Runtime cannot use this function to browse arbitrary tenants. Branch/entity callers receive an additional employee-scope filter. Another restricted function checks assignee module permissions before task assignment.

## Contact changes

The configurable fields are mobile number, alternate mobile, personal email, addresses and emergency contacts. Policies default to READ_ONLY. DIRECT_EDIT validates the selected field set, checks optimistic employee version, preserves noneditable personal fields, writes through the shared persistence routine, and records changed field names/audit metadata. APPROVAL_REQUIRED returns a conflict until the shared request/approval engine exists; it does not change data or fabricate a request. Employment assignments, codes and lifecycle fields cannot be changed through this API.

## Checklist publication and execution

```mermaid
flowchart LR
  M[Tenant membership] --> L[Active employee link]
  L --> E[Existing employee]
  T[Template header] --> V[Immutable published version]
  V --> I[Employee onboarding instance]
  E --> I
  I --> F[Frozen task and owner snapshots]
  F --> H[Append-only task actions]
  H --> N[Recipient-owned in-app notifications]
```

Templates support organization applicability and ordered tasks with owner type EMPLOYEE, HR, REPORTING_MANAGER or SPECIFIC_USER. Publishing adds a version; it never edits published tasks. Deactivation prevents new starts while preserving existing instances. Owners are resolved when starting an instance and must be active authorized members. Start has a caller request key for retry safety and allows only one in-progress instance per employee. Published employees in exited/cancelled lifecycle or inactive record state cannot start onboarding.

Instances copy the task text, requirements, resolved owner and due dates. Task actions use optimistic versions and an existing tenant advisory transaction lock. Only the assigned owner can start/submit/complete/skip. Employee tasks additionally require the caller's active own-record link. Required acknowledgement gates submission; verification-required tasks enter PENDING_VERIFICATION. A verifier needs HR scope and verification permission, and cannot verify their own submission. Rejection requires a reason. Mandatory tasks cannot be skipped. Finalization requires all mandatory tasks completed and records unfinished optional tasks as skipped. Cancellation requires a reason and closes unfinished tasks. Neither operation changes employment, employee record status or login access.

Document-category tasks return DOCUMENT_SERVICE_REQUIRED until private storage and document verification exist. Unknown task/template properties, including unsupported document requirement flags, are rejected rather than discarded. This task state machine is not a substitute for the requested shared workflow/approval service.

## Notifications

The canonical `notifications` table stores actual onboarding events and exposes recipient-only read and mark-read operations. Event keys have a tenant-local uniqueness constraint. Producer commands use request keys or optimistic versions; plain INSERT preserves recipient-only SELECT policies when the producer is a different user. Any unexpected duplicate event rolls back the command. No email delivery, background retry, scheduler or reminder SLA is implemented.

## APIs

All business routes are under `/api/v1/tenant/{tenantId}` and use the existing authentication, tenant resolution, permission checks, CSRF handling and error format.

- `GET /identity/memberships`: authorized, scoped account/assignee picker.
- `GET/POST /employees/{employeeId}/account-links`; `POST /employees/{employeeId}/account-links/{linkId}/revoke`.
- `GET /me/dashboard`; `GET /me/employee-profile`; `PATCH /me/employee-profile/contact`.
- `GET/PUT /configuration/ess-field-policies`.
- `GET /me/notifications`; `POST /me/notifications/{id}/read`.
- `GET/POST /onboarding/templates`; `POST /onboarding/templates/{id}/versions`; `PATCH /onboarding/templates/{id}/status`.
- `GET/POST /onboarding`; `GET /onboarding/{id}`; `POST /onboarding/{id}/complete`; `POST /onboarding/{id}/cancel`.
- `POST /onboarding/tasks/{id}/actions`.
- `GET /me/onboarding`; `GET /me/onboarding/{id}`; `GET /me/onboarding-tasks`.

The exact request/response contracts are in `EmployeeSelfService`, `EmployeeAccountController`, `OnboardingDtos` and the generated local OpenAPI specification. Lists use bounded queries. Instance lists are paginated but currently perform per-instance lookups; template, task inbox and history results have caps. Large-scale query optimization, full history pagination, workflow permissions administration, module entitlements and dedicated/customer deployment acceptance remain release work.

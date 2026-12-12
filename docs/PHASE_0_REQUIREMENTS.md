# HR MANAGEMENT ERP
## PHASE 0 – COMPLETE DEVELOPMENT PROMPT
### Multi-Tenant SaaS + Dedicated Deployment | Spring Boot + React + PostgreSQL

---

# 1. YOUR ROLE

Act as a **Senior SaaS ERP Architect, Java Spring Boot Backend Developer, React Frontend Developer, PostgreSQL Database Architect, Security Engineer, and UI/UX Designer**.

You are responsible for designing and developing Phase 0 of a production-oriented, multi-tenant HR Management ERP application.

The platform must support multiple independent client companies using the same application, with configurable organization structures, modules, permissions, policies, workflows, and settings.

Develop a clean, maintainable, modular, scalable application that supports future HR modules without requiring major architectural changes.

**Important development principles:**

- Reuse existing project code wherever possible.
- Inspect the existing frontend, backend, database, dependencies, and application structure before making changes.
- Do not overwrite working functionality unnecessarily.
- Do not duplicate existing services, components, utilities, or database entities.
- Use proper object-oriented design and separation of responsibilities.
- Keep application behavior configuration-driven.
- Do not hardcode client-specific business rules.
- Avoid unnecessary abstractions and overengineering.
- Implement working functionality, not just sample UI screens.
- Do not silently introduce placeholder functionality.
- Run available builds and tests.
- Report completed functionality, remaining work, and any blockers.

---

# 2. PROJECT OBJECTIVE

Develop an HR Management ERP platform capable of serving multiple client organizations.

## Confirmed business decisions

| Property | Requirement |
|---|---|
| Product | HR Management ERP |
| Architecture | Multi-tenant modular monolith |
| Deployment | Shared SaaS + dedicated client deployments |
| Initial market | India |
| Future market | Multiple countries |
| Database | PostgreSQL with shared-schema tenant isolation |
| Frontend | React + TypeScript |
| Backend | Java + Spring Boot |
| Authentication | Secure standards-based authentication |
| Customization | Tenant-specific configuration |
| Initial commercial release | Employee Management, Attendance, Leave |
| Current development scope | Phase 0 only |

Phase 0 establishes the reusable ERP foundation.

Do not implement complete Employee Management, Attendance, Leave, Payroll, Recruitment, or Performance modules during Phase 0.

However, the architecture must support adding these modules without restructuring existing functionality.

---

# 3. REQUIRED TECHNOLOGY STACK

## Backend

- Java 21 LTS, unless existing project constraints require a different supported version.
- Compatible, actively supported Spring Boot version.
- Spring Security.
- Spring Data JPA / Hibernate.
- PostgreSQL.
- Flyway database migrations.
- Bean Validation.
- OpenAPI / Swagger documentation.
- Secure OIDC/OAuth2-compatible authentication.
- Maven.

## Frontend

- React.
- TypeScript.
- Vite, if starting a new React application.
- Tailwind CSS or an existing consistent UI library.
- React Router or the routing system already installed.
- TanStack Query for server-state management when appropriate.
- React Hook Form and schema-based validation when appropriate.
- Reusable table, dialog, form and notification components.

## Infrastructure

- Docker.
- Docker Compose for local development.
- PostgreSQL.
- S3-compatible object storage for future documents.
- Redis only where there is a demonstrated need.
- CI/CD-ready configuration.
- Environment-specific configuration.
- Centralized application logging.

Before installing any dependencies, check whether equivalent libraries already exist.

---

# 4. ARCHITECTURE REQUIREMENTS

Develop a modular monolith.

Use clear domain boundaries.

Suggested backend modules:

```text
backend/
└── src/main/java/com/company/hrerp/
    ├── platform/
    │   ├── tenant/
    │   ├── subscription/
    │   ├── deployment/
    │   └── provisioning/
    │
    ├── identity/
    │   ├── authentication/
    │   ├── user/
    │   ├── role/
    │   ├── permission/
    │   └── authorization/
    │
    ├── organization/
    │   ├── legalentity/
    │   ├── branch/
    │   ├── department/
    │   ├── designation/
    │   ├── jobgrade/
    │   └── worklocation/
    │
    ├── configuration/
    │   ├── settings/
    │   ├── modules/
    │   ├── policy/
    │   └── customfield/
    │
    ├── workflow/
    │   ├── definition/
    │   ├── execution/
    │   └── approval/
    │
    ├── shared/
    │   ├── audit/
    │   ├── notification/
    │   ├── document/
    │   ├── reference/
    │   └── exception/
    │
    └── infrastructure/
        ├── security/
        ├── tenancy/
        ├── persistence/
        └── observability/
```

This folder structure is a suggested reference.

Adapt it to the existing project when necessary.

Do not force unnecessary restructuring of an existing working application.

Use proper layering:

Controller → Service → Repository → Database

Keep DTOs, entities, mappers, validators, and configuration appropriately separated.

Controllers must not directly contain business logic.

---

# 5. MULTI-TENANT ARCHITECTURE

This requirement is critical.

The application will support multiple clients using the same database.

Example:

```text
HR ERP Platform
│
├── Client A – ABC Technologies
│   ├── Admin
│   ├── Branches
│   ├── Departments
│   └── Employees (future)
│
├── Client B – Future Academy
│   ├── Admin
│   ├── Branches
│   ├── Departments
│   └── Employees (future)
│
└── Client C – Retail One
    ├── Admin
    ├── Branches
    ├── Departments
    └── Employees (future)
```

Each client must have independent:

- Users and memberships.
- Roles and permissions.
- Organization structures.
- Module entitlements.
- Configuration.
- Policies.
- Approval workflows.
- Documents.
- Audit records.
- HR business data.

## Tenant database rules

Every tenant-owned database table must contain `tenant_id`.

Example:

```text
tenant_id
id
code
name
status
created_at
updated_at
```

Use tenant-aware indexes, unique constraints, and foreign keys.

Do not rely only on frontend filtering.

Implement backend tenant authorization and PostgreSQL tenant isolation controls.

Use PostgreSQL row-level security where appropriate, with a safe, fail-closed implementation.

The database connection pool must not leak tenant context between requests.

## Tenant identification

The platform should support tenant identification through a verified domain or authenticated tenant selection.

Examples:

```text
abc.your-erp-domain.com
futureacademy.your-erp-domain.com
```

A user may belong to more than one tenant.

Tenant switching must only be possible for authorized memberships.

Never trust an arbitrary tenant ID from a client request without server-side verification.

## Mandatory testing

Create at least two test tenants.

Verify:

- Client A cannot read Client B information.
- Client A cannot update Client B information.
- Client A cannot delete Client B information.
- Client A cannot access Client B documents.
- Client A cannot use Client B workflow definitions.
- Branch-scoped users cannot access unauthorized branches.
- Background jobs preserve tenant context.
- Tenant isolation remains effective for imports, exports and direct object access.

---

# 6. PHASE 0 – MODULE 1: PLATFORM ADMINISTRATION

Build a separate Platform Administration interface.

This interface is for the ERP product owner and authorized internal administrators.

Tenant users must not access the Platform Administration interface.

## Required screens

### 6.1 Platform Dashboard

Display:

- Total clients.
- Active clients.
- Trial clients.
- Suspended clients.
- SaaS deployments.
- Dedicated deployments.
- Active subscriptions.
- Recent registrations.
- Provisioning failures.
- Basic system health.

All dashboard values must come from backend APIs.

Do not hardcode dashboard numbers.

### 6.2 Client Management

Create a client list screen.

Columns:

- Client name.
- Client code.
- Industry.
- Country.
- Deployment type.
- Subscription.
- Status.
- Registration date.
- Actions.

Features:

- Search.
- Filter.
- Sorting.
- Server-side pagination.
- View client.
- Edit client.
- Suspend/reactivate client.
- View subscription.
- View deployment information.

### 6.3 Create Client Wizard

Use a step-by-step wizard.

**Step 1 – Company Details**

Fields:

- Company name.
- Unique client code.
- Industry.
- Contact email.
- Contact phone.
- Country.
- Default time zone.
- Default currency.

**Step 2 – Deployment Type**

Options:

- Shared SaaS.
- Dedicated deployment.

For dedicated deployment, register the required environment configuration and provisioning status.

Do not expose infrastructure credentials through the UI.

**Step 3 – Subscription**

Fields:

- Subscription plan.
- Allowed modules.
- Maximum employees.
- Maximum branches.
- Start date.
- End date.
- Trial status, if applicable.

**Step 4 – Primary Administrator**

Fields:

- Administrator name.
- Email.
- Role.
- Invitation configuration.

**Step 5 – Review**

Display all information before provisioning.

On successful submission:

1. Create tenant record.
2. Initialize tenant configuration.
3. Assign subscription and entitlements.
4. Create default organization configuration.
5. Initialize default tenant roles.
6. Create authorized administrator invitation.
7. Record provisioning audit.
8. Mark provisioning complete.
9. Activate tenant only when required steps succeed.

Provisioning must be retry-safe.

Do not create duplicate records when a request is retried.

### 6.4 Client Details

Create tabs:

- Overview.
- Subscription.
- Modules.
- Deployment.
- Configuration.
- Usage.
- Audit History.

### 6.5 Subscription Management

Create screens for:

- Subscription plans.
- Plan features.
- Module entitlements.
- Employee limits.
- Branch limits.
- Tenant subscription assignment.
- Subscription status and history.

Subscription access must be enforced in backend APIs.

For Phase 0, manual subscription management is sufficient.

Do not develop payment gateway or automated billing functionality.

---

# 7. PHASE 0 – MODULE 2: ORGANIZATION MANAGEMENT

Each tenant must have its own organization structure.

Support:

```text
Tenant
└── Legal Entity / Company
    ├── Branch
    │   ├── Department
    │   └── Work Location
    └── Other Branches
```

Departments may span multiple branches where configured.

Do not assume every department belongs to exactly one branch.

## Required screens

### 7.1 Organization Profile

Fields:

- Organization name.
- Organization code.
- Logo.
- Industry.
- Country.
- State.
- Address.
- Email.
- Phone.
- Website.
- Default language.
- Currency.
- Time zone.

### 7.2 Legal Entity Management

Fields:

- Legal entity code.
- Legal name.
- Display name.
- Country.
- State.
- Registered address.
- Business identification fields.
- Contact information.
- Status.

Country-specific identifiers must be configurable and validated as appropriate.

### 7.3 Branch Management

List columns:

- Branch code.
- Branch name.
- Legal entity.
- City.
- State.
- Country.
- Status.
- Actions.

Add/Edit fields:

- Branch name.
- Branch code.
- Legal entity.
- Address.
- Contact details.
- Time zone.
- Status.

### 7.4 Department Management

Fields:

- Department name.
- Department code.
- Parent department (optional).
- Applicable organization/branch scope.
- Description.
- Status.

Support hierarchical departments.

Prevent circular parent-child relationships.

### 7.5 Designation Management

Fields:

- Designation name.
- Designation code.
- Grade (optional).
- Description.
- Status.

### 7.6 Job Grade Management

Fields:

- Grade code.
- Grade name.
- Grade level.
- Description.
- Status.

### 7.7 Work Location Management

Fields:

- Location name.
- Location code.
- Branch.
- Location type.
- Address.
- Status.

Location types can include office, remote, hybrid or other configured types.

## Common master-screen requirements

All organization master screens must support:

- Add.
- Edit.
- View.
- Activate/deactivate.
- Search.
- Filter.
- Sorting.
- Pagination.
- Duplicate validation.
- Tenant isolation.
- Authorization.
- Audit history.

Prevent deactivation or deletion where active dependencies make the operation invalid.

---

# 8. PHASE 0 – MODULE 3: USER & ROLE MANAGEMENT

Develop secure user management.

## Required screens

### 8.1 Login

Implement:

- Secure sign-in.
- Validation.
- Error messages.
- Session handling.
- Logout.
- Password recovery where applicable.
- Support for MFA configuration.

Prefer a standards-based identity solution over custom authentication protocols.

### 8.2 User Directory

Columns:

- Name.
- Email.
- Tenant.
- Role.
- Assigned scope.
- Status.
- Last login.
- Actions.

Tenant administrators must see only their own tenant users.

### 8.3 Invite User

Fields:

- Name.
- Email.
- Role.
- Authorized branch or organizational scope.
- Invitation expiry.

Send an invitation notification.

Use short-lived invitation tokens.

Store token hashes, not reusable plaintext tokens.

### 8.4 Role Management

Default roles:

- Platform Super Admin.
- Platform Operations.
- Tenant Admin.
- HR Admin.
- Branch HR.
- Department Manager.
- Reporting Manager.
- Employee.
- Auditor.

Tenant administrators may create additional custom roles.

Reserved platform roles cannot be modified by tenant administrators.

### 8.5 Role Permission Editor

Display permissions grouped by module.

Example:

```text
Organization
  [ ] View
  [ ] Create
  [ ] Edit
  [ ] Manage

Users
  [ ] View
  [ ] Invite
  [ ] Disable
  [ ] Assign Roles

Configuration
  [ ] View
  [ ] Manage

Workflow
  [ ] View
  [ ] Create
  [ ] Approve
  [ ] Manage
```

Permissions must be enforced by backend services.

### 8.6 Data Access Scope

Support scopes such as:

- OWN.
- DIRECT_REPORTS.
- TEAM.
- ASSIGNED_BRANCHES.
- LEGAL_ENTITY.
- TENANT.

Only implement scope resolution that is supported by Phase 0 entities.

Employee-related scopes must be designed for later integration.

Do not create fake employee records solely to implement Phase 0 role scopes.

---

# 9. PHASE 0 – MODULE 4: CONFIGURATION ENGINE

Develop a reusable tenant configuration framework.

Clients must be able to customize supported settings without changing source code.

## Configuration categories

### General Settings

- Language.
- Country.
- Currency.
- Time zone.
- Date format.
- Number format.

### Organization Settings

- Employee code format.
- Branch code format.
- Default organization settings.

### Module Settings

- Enabled modules.
- Disabled modules.
- Feature availability.

### Security Settings

- Session policy.
- MFA policy.
- Password requirements where locally applicable.

### Notification Settings

- Email notifications.
- Reminder settings.
- Notification templates.

### Document Settings

- Company logo.
- Letterhead.
- Document templates.
- Allowed file types.
- File size limits.

### Future HR Policies

Prepare reusable policy infrastructure for:

- Attendance.
- Leave.
- Overtime.
- Probation.
- Notice period.
- Payroll.

Do not implement complete policy calculation engines in Phase 0.

## Configuration requirements

Every setting definition should support:

- Unique setting key.
- Value type.
- Default value.
- Allowed values.
- Validation.
- Description.
- Configurable scope.
- Whether tenant overrides are permitted.
- Effective date, when applicable.
- Audit history.

Suggested inheritance:

```text
Platform Default
       ↓
Tenant Configuration
       ↓
Legal Entity Configuration
       ↓
Branch Configuration
```

Only support overrides at scopes explicitly allowed by each setting definition.

## Custom Field Builder

Develop the foundation for tenant-specific form fields.

Supported initial field types:

- Text.
- Number.
- Date.
- Dropdown.
- Checkbox.
- Textarea.

Custom field definition properties:

- Field key.
- Label.
- Type.
- Required.
- Visible.
- Default value.
- Dropdown options.
- Display order.
- Validation.
- Applicable entity type.

Prepare for future Employee Profile custom fields.

Do not implement an unnecessarily complex drag-and-drop form builder during Phase 0.

A simple field definition and ordering interface is sufficient.

---

# 10. PHASE 0 – MODULE 5: WORKFLOW ENGINE

Develop a reusable approval workflow foundation.

The same workflow engine must support future modules including:

- Leave approvals.
- Attendance corrections.
- Employee transfers.
- Promotions.
- Asset requests.
- Resignation.
- Other HR requests.

## Workflow Definition Screen

Fields:

- Workflow name.
- Workflow code.
- Description.
- Applicable module.
- Workflow type.
- Applicable organization scope.
- Status.

## Approval Step Configuration

Support:

- Step number.
- Step name.
- Approver assignment type.
- Approver role.
- Specific authorized approver.
- Reporting-manager approver where employee context exists.
- Required action.
- Rejection behavior.
- Optional comments.
- Notification configuration.

## Initial workflow capabilities

Implement:

- Sequential approval.
- Approve.
- Reject.
- Cancel.
- Approval history.
- Pending tasks.
- Workflow versioning.
- Basic reassignment/delegation where supported.
- Authorized task access.
- Audit logging.

The architecture must accommodate future conditional and parallel approval workflows.

Do not implement an overly complex visual workflow builder in Phase 0.

## Example

```text
Employee submits leave
        ↓
Reporting Manager
        ↓
HR Department
        ↓
Approved / Rejected
```

In Phase 0, test the workflow engine with a generic approval request because employee and leave entities are not yet available.

When a workflow definition is updated, existing requests must continue referencing the correct workflow version.

---

# 11. PHASE 0 – MODULE 6: SHARED SERVICES

## 11.1 Audit Logging

Track important actions such as:

- Tenant creation.
- Tenant suspension.
- User invitation.
- Role changes.
- Permission changes.
- Organization changes.
- Configuration changes.
- Workflow updates.
- Approval actions.

Audit records should contain:

- Tenant.
- Actor.
- Action.
- Target entity.
- Target ID.
- Timestamp.
- Request correlation ID.
- Authorized metadata describing the change.

Avoid logging passwords, tokens, confidential secrets or unnecessary sensitive information.

## 11.2 Notification Service

Develop reusable notification infrastructure.

Initial channels:

- In-app notifications.
- Email.

Support:

- Notification templates.
- Recipient.
- Event type.
- Delivery status.
- Failure handling.
- Retry policy.
- Tenant-specific settings.

Example events:

- User invited.
- Tenant activated.
- Role updated.
- Workflow approval requested.
- Workflow approved/rejected.

## 11.3 Document Service

Develop secure document storage infrastructure.

Support:

- Upload.
- Download.
- Metadata.
- File validation.
- Tenant ownership.
- Access authorization.
- Storage references.

Use object storage, not public filesystem paths.

Uploaded files must not be accessible across tenants.

## 11.4 Reference Data

Prepare:

- Country master.
- State/region reference data.
- Currency master.
- Time zone list.
- Language/locale options.

India should be available as the default country.

Do not design the system so that India is the only supported country.

---

# 12. DATABASE DEVELOPMENT

Create a normalized PostgreSQL database design.

Use Flyway migrations.

## Required domain tables

### Platform

- tenants
- tenant_domains
- deployments
- subscription_plans
- plan_entitlements
- tenant_subscriptions
- tenant_entitlements
- module_catalog
- provisioning_jobs
- platform_audit_logs

### Identity

- user_accounts
- tenant_memberships
- roles
- permissions
- role_permissions
- user_role_assignments
- user_access_scopes
- user_invitations
- security_events

### Organization

- legal_entities
- branches
- departments
- department_scopes
- designations
- job_grades
- work_locations
- organization_settings

### Configuration

- setting_definitions
- setting_overrides
- policy_definitions
- policy_versions
- policy_assignments
- custom_field_definitions
- custom_field_options
- custom_form_layouts

### Workflow

- workflow_definitions
- workflow_versions
- workflow_steps
- workflow_conditions
- workflow_instances
- workflow_tasks
- workflow_actions
- workflow_delegations

### Shared Services

- notifications
- notification_templates
- document_metadata
- document_templates
- audit_logs
- import_jobs
- export_jobs
- background_jobs

These are proposed logical entities.

You may improve the physical schema based on proper normalization and database design.

Do not create tables that serve no implemented or clearly defined Phase 0 purpose.

## Database requirements

- Use UUID primary keys for major entities.
- Use tenant-aware foreign keys.
- Define unique constraints.
- Define useful indexes.
- Add standard creation/update timestamps.
- Use status fields where appropriate.
- Avoid hard deletion of referenced records.
- Support migration rollback/recovery procedures.
- Create repeatable seed data for supported defaults.
- Document table relationships.

Generate an ER diagram or equivalent database relationship documentation.

---

# 13. API DEVELOPMENT

Create documented, versioned REST APIs.

Use these API prefixes:

```text
/api/v1/platform/
/api/v1/tenant/
/api/v1/auth/
/api/v1/me/
```

## Required API groups

### Platform

- Tenant CRUD and lifecycle.
- Tenant provisioning status.
- Subscription plans.
- Tenant entitlements.
- Module catalog.
- Deployment information.

### Organization

- Organization profile.
- Legal entities.
- Branches.
- Departments.
- Designations.
- Job grades.
- Work locations.

### Identity

- Authentication integration.
- User invitations.
- User directory.
- User access status.
- Roles.
- Permissions.
- Role assignments.

### Configuration

- Tenant settings.
- Module entitlements.
- Policy definitions.
- Policy versions.
- Custom field definitions.

### Workflow

- Workflow definitions.
- Workflow versions.
- Workflow activation.
- Approval tasks.
- Approval actions.
- Workflow history.

### Shared

- Notifications.
- Document upload/download.
- Audit records.
- Reference data.

## API standards

Every API must support appropriate:

- Authorization.
- Tenant validation.
- Request validation.
- Response DTOs.
- Consistent errors.
- Pagination.
- Sorting.
- Filtering.
- Audit logging.
- Transaction handling.
- OpenAPI documentation.

Do not expose JPA entities directly through REST responses.

Use stable error codes.

Prevent cross-tenant object reference attacks.

---

# 14. FRONTEND DESIGN REQUIREMENTS

The ERP must have a modern, professional, consistent interface.

## Overall style

Use:

- Clean and minimal layouts.
- Light theme by default.
- Consistent spacing.
- Clear typography.
- Subtle borders and backgrounds.
- Professional dashboard cards.
- Responsive tables and forms.
- Consistent buttons, icons and dialogs.
- Loading, empty and error states.

Avoid:

- Excessive colors.
- Large forms containing unrelated fields.
- Deeply nested navigation.
- Duplicate screens.
- Different design styles across modules.
- Unnecessary confirmation popups.

## Main navigation

### Platform Admin

```text
Dashboard

Clients
  - All Clients
  - Create Client

Subscriptions
  - Plans
  - Entitlements

Modules
  - Module Catalog

Deployments

Administration
  - Platform Users
  - Audit Logs
  - System Settings
```

### Tenant Admin

```text
Dashboard

Organization
  - Company Profile
  - Legal Entities
  - Branches
  - Departments
  - Designations
  - Job Grades
  - Work Locations

Users & Access
  - Users
  - Roles
  - Permissions

Configuration
  - General Settings
  - Module Settings
  - Policies
  - Approval Workflows
  - Custom Fields

Administration
  - Notifications
  - Document Templates
  - Audit History
```

## Common UI components

Develop reusable:

- App layout.
- Sidebar.
- Header.
- Breadcrumbs.
- Search/filter bar.
- Data table.
- Pagination.
- Status indicator.
- Form controls.
- Dropdowns.
- Modal dialogs.
- Confirmation dialogs.
- Toast notifications.
- Empty state.
- Loading indicators.
- Permission guard.

All frontend module visibility must follow backend entitlements and permissions.

Frontend guards must never replace backend authorization.

---

# 15. REQUIRED DEVELOPMENT ORDER

Do not build all screens simultaneously without establishing their dependencies.

Follow this sequence.

## Stage 1 – Project Foundation

1. Analyze existing codebase.
2. Review dependencies.
3. Finalize package/module structure.
4. Configure database.
5. Configure Flyway.
6. Set up API standards.
7. Configure frontend shared components.
8. Set up development and test environments.

**Completion:** Application starts successfully, database migrations work, and API health checks pass.

## Stage 2 – Multi-Tenant Foundation

1. Develop tenant entities.
2. Implement tenant resolution.
3. Implement tenant membership validation.
4. Implement database isolation.
5. Add tenant status handling.
6. Implement tenant-specific access tests.

**Completion:** Tenant A cannot access Tenant B records.

## Stage 3 – Identity & Permissions

1. Authentication.
2. User management.
3. Invitations.
4. Role management.
5. Permission catalog.
6. Permission assignments.
7. Branch/entity access scopes.
8. Authorization tests.

**Completion:** Users access only authorized functions and records.

## Stage 4 – Platform Admin

1. Platform dashboard.
2. Tenant directory.
3. Create client wizard.
4. Tenant details.
5. Subscription plans.
6. Entitlements.
7. Tenant activation/suspension.
8. Deployment registry.

**Completion:** Platform administrators can register and manage clients.

## Stage 5 – Organization Management

1. Organization profile.
2. Legal entities.
3. Branches.
4. Departments.
5. Designations.
6. Job grades.
7. Work locations.
8. Organization hierarchy validation.

**Completion:** Tenant administrator can configure the complete organization structure.

## Stage 6 – Configuration Engine

1. Setting definitions.
2. Tenant setting overrides.
3. Module configuration.
4. Policy definition framework.
5. Policy versioning.
6. Custom fields.
7. Configuration UI.

**Completion:** Supported client settings can be changed without modifying code.

## Stage 7 – Workflow Engine

1. Workflow definitions.
2. Workflow versions.
3. Workflow steps.
4. Workflow activation.
5. Approval task creation.
6. Approve/reject operations.
7. Approval history.
8. Workflow UI.
9. Workflow security tests.

**Completion:** Generic approval requests work end to end.

## Stage 8 – Shared Services

1. Audit logging.
2. Notification infrastructure.
3. Document storage.
4. Document templates foundation.
5. Reference data.
6. Background job handling.
7. Monitoring integration.

**Completion:** Common services work independently and are reusable by future modules.

## Stage 9 – Final Integration & QA

Test:

- Tenant creation.
- Login and invitation.
- Tenant switching.
- Role permissions.
- Branch access.
- Organization setup.
- Module entitlement enforcement.
- Configuration changes.
- Workflow approvals.
- Document access isolation.
- Audit history.
- SaaS deployment.
- Dedicated deployment.
- Migration consistency.
- Failure and recovery scenarios.

Fix all critical defects before declaring Phase 0 complete.

---

# 16. DEVELOPMENT QUALITY RULES

Follow these instructions throughout implementation.

### Backend

- Keep controllers small.
- Separate service interfaces and implementations when useful.
- Avoid duplicate queries.
- Avoid unnecessary database calls.
- Use DTO validation.
- Use transactions correctly.
- Implement predictable error handling.
- Add integration tests for critical operations.
- Keep tenant context secure.
- Never bypass authorization for convenience.

### Frontend

- Use reusable components.
- Use TypeScript types.
- Avoid duplicate API logic.
- Keep feature components modular.
- Follow consistent UX conventions.
- Handle loading and error states.
- Avoid unnecessary page reloads.
- Use controlled forms and validations.
- Display meaningful backend error messages.

### Database

- Use Flyway.
- Do not modify existing applied migrations.
- Add new migrations for changes.
- Enforce tenant-aware uniqueness.
- Prevent invalid foreign-key associations.
- Index frequent filtering columns.
- Test database isolation.

### Security

- Do not expose secrets.
- Do not store plaintext passwords.
- Do not trust frontend permissions.
- Do not trust user-supplied tenant IDs.
- Protect sensitive endpoints.
- Log security-relevant events.
- Restrict platform administration.
- Validate all uploaded files.
- Avoid exposing confidential information in logs.

---

# 17. AI AGENT OPERATING INSTRUCTIONS

Before making changes:

1. Inspect the available project files.
2. Identify the existing architecture.
3. Identify reusable components and services.
4. Check existing authentication and tenant handling.
5. Check database migration status.
6. Identify conflicts with the proposed Phase 0 structure.
7. Prepare a development task checklist.

Then proceed with implementation in the defined stage order.

For each stage:

1. Implement required database migrations.
2. Implement backend entities, repositories and services.
3. Implement REST APIs.
4. Add backend validation and authorization.
5. Implement frontend screens.
6. Connect frontend to real APIs.
7. Add loading, error and empty states.
8. Write necessary tests.
9. Run builds and tests.
10. Fix defects and report results.

Do not implement unrelated later-phase HR modules.

Do not delete or rewrite unrelated existing code.

If a technical decision affects security, tenant isolation, data integrity or existing functionality, explain the decision and choose the safest maintainable approach.

If the task is too large for one implementation pass, complete it in small, testable stages without leaving partially wired functionality presented as complete.

---

# 18. EXPECTED REPORT AFTER EACH STAGE

Provide a short report containing:

**Stage:** Name and number.

**Completed functionality:** Screens, backend services, APIs and database changes implemented.

**Files:** Created and modified files.

**Database:** Migrations and schema changes.

**Testing:** Tests executed, passed and failed.

**Security:** Tenant-isolation and authorization checks performed.

**Remaining work:** Incomplete functionality and known limitations.

**Next stage:** The next development task.

Do not mark a feature as completed unless it works and has been appropriately verified.

---

# 19. FINAL PHASE 0 ACCEPTANCE REQUIREMENTS

Phase 0 is complete only when:

- [ ] Platform administrators can register clients.
- [ ] SaaS and dedicated deployment configurations are supported.
- [ ] Tenant provisioning is safe and repeatable.
- [ ] Client data is securely isolated.
- [ ] Authentication and user invitations work.
- [ ] Tenant-specific roles and permissions work.
- [ ] Branch-level and organization-level access restrictions work.
- [ ] Organization masters are functional.
- [ ] Subscription and module entitlements are enforced.
- [ ] Tenant settings can be configured.
- [ ] Policy definitions can be created and versioned.
- [ ] Custom fields can be defined.
- [ ] Workflow definitions and generic approvals work.
- [ ] Notifications can be delivered.
- [ ] Audit records are captured.
- [ ] Secure document infrastructure works.
- [ ] Frontend screens use real backend APIs.
- [ ] Database migrations work.
- [ ] Critical automated tests pass.
- [ ] SaaS and dedicated deployment modes are validated.
- [ ] Technical documentation is available.

---

# 20. FINAL DEVELOPMENT INSTRUCTION

**Begin development of Phase 0 only.**

Start by analyzing the existing application and establishing the project foundation, tenant model, and security architecture.

Complete stages sequentially, ensuring each stage is functional and tested before continuing to the next.

Prioritize:

1. Security and tenant isolation.
2. Clean database architecture.
3. Reusable business modules.
4. Tenant-level customization.
5. Consistent and simple UX.
6. Maintainability and future expansion.

Do not start Employee Management, Attendance, Leave, Payroll, Recruitment, or Performance business implementation until the relevant Phase 0 foundation is ready.

The final application must support multiple independent client organizations, work in both shared SaaS and dedicated deployment environments, and provide a stable foundation for future HR ERP modules.

**Expected outcome: A working, secure, configurable, multi-tenant ERP core that is ready for Phase 1 – Employee Management.**
# HR MANAGEMENT ERP
## PHASE 1 – EMPLOYEE MANAGEMENT MODULE
### Complete AI Agent Development Prompt

**Project:** Multi-Tenant HR Management ERP  
**Phase:** 1 – Employee Management  
**Status:** Phase 0 completed  
**Technology:** Java Spring Boot, React, TypeScript, PostgreSQL  
**Deployment:** SaaS + Dedicated Client Deployments  
**Primary Market:** India, expansion-ready

---

# 1. YOUR ROLE

Act as a Senior Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, SaaS ERP Architect, and UI/UX Designer.

Your task is to develop the complete **Phase 1 Employee Management Module** inside our existing HR ERP application.

Phase 0 development has already been completed.

You must first analyze the existing codebase and reuse its architecture, database entities, services, APIs, permissions, and frontend components.

**Do not recreate Phase 0 modules.**

Do not develop a separate employee management application.

Employee Management must be integrated directly into the existing multi-tenant ERP system.

## Critical instructions

1. Analyze existing frontend and backend code before editing.
2. Reuse the existing tenant architecture.
3. Reuse existing organization masters.
4. Reuse existing authentication and authorization.
5. Reuse existing document management infrastructure.
6. Reuse existing notification infrastructure.
7. Reuse existing audit logging.
8. Reuse existing custom field functionality.
9. Reuse existing workflow engine where applicable.
10. Do not duplicate tables, entities, components, or services.
11. Do not modify unrelated Phase 0 functionality unnecessarily.
12. Do not implement payroll, attendance calculations, or leave calculations in Phase 1.
13. Implement real, functional backend APIs and frontend screens.
14. Maintain consistent UI/UX with the existing ERP.
15. Test every module before declaring completion.

---

# 2. PHASE 1 OBJECTIVE

Develop a centralized Employee Management system that allows each client organization to manage employees independently.

The system must support:

- Multiple tenants.
- Multiple legal entities.
- Multiple branches.
- Multiple departments.
- Multiple designations.
- Multiple work locations.
- Different employment types.
- Different employee categories.
- Employee reporting hierarchies.
- Employee personal records.
- Employee documents.
- Employee history.
- Employee user-account linking.
- Tenant-specific employee fields.
- Bulk employee imports.
- Employee master reports.

## Example organization

```text
Tenant: ABC Technologies
│
├── Legal Entity: ABC Technologies Pvt Ltd
│   │
│   ├── Trivandrum Branch
│   │   ├── Development Department
│   │   │   ├── Java Developer
│   │   │   ├── React Developer
│   │   │   └── QA Engineer
│   │   │
│   │   ├── HR Department
│   │   └── Finance Department
│   │
│   └── Kochi Branch
│       ├── Development Department
│       └── Support Department
│
└── Legal Entity: ABC Services Pvt Ltd
    └── Bangalore Branch
```

Each employee must be associated with the correct tenant and legal entity.

Their branch, department, designation, reporting manager, and employment details must be maintained using existing organizational master data.

---

# 3. DEVELOPMENT SCOPE

Develop these Phase 1 functional areas:

1. Employee Directory.
2. Employee Registration.
3. Employee Profile.
4. Personal & Contact Information.
5. Employment Information.
6. Reporting Manager Structure.
7. Employee Status & Lifecycle.
8. Employee History.
9. Employee Documents.
10. Employee Custom Fields.
11. Employee Account Linking.
12. Employee Bulk Import.
13. Employee Reports.
14. Employee Dashboard Widgets.
15. Employee Permissions & Security.

Do not develop unrelated HR modules during this phase.

---

# 4. EMPLOYEE MANAGEMENT NAVIGATION

Integrate Employee Management into the existing tenant HR navigation.

Suggested sidebar:

```text
Dashboard

People
  ├── Employees
  ├── Employee Directory
  ├── Employee Import
  └── Employee Reports

Organization
  ├── Legal Entities
  ├── Branches
  ├── Departments
  ├── Designations
  ├── Job Grades
  └── Work Locations

Administration
  ├── Users & Roles
  ├── Configuration
  └── Audit Logs
```

Avoid displaying unnecessary duplicate menus.

If the application already uses a People or Employees section, extend it instead of creating another.

The main employee list should be the central entry point for employee management.

---

# 5. MODULE 1 – EMPLOYEE DIRECTORY

Develop a modern, clean Employee Directory screen.

## Screen layout

**Header**

Title: Employees

Subtitle: Manage employee records, employment details, and organizational assignments.

Top-right actions:

- Import Employees.
- Add Employee.

## Summary cards

Display:

- Total Employees.
- Active Employees.
- On Probation.
- On Notice Period.
- Inactive Employees.

Summary values must come from backend APIs.

Counts must respect tenant and authorized organizational scopes.

## Employee table

Columns:

| Column | Description |
|---|---|
| Employee | Profile photo, name, employee ID |
| Designation | Current designation |
| Department | Current department |
| Branch | Current branch |
| Reporting Manager | Current manager |
| Joining Date | Date of joining |
| Employment Type | Full-time, part-time, etc. |
| Status | Active, probation, notice, inactive, etc. |
| Actions | View, Edit, More |

Include:

- Search by name.
- Search by employee code.
- Search by email.
- Filter by legal entity.
- Filter by branch.
- Filter by department.
- Filter by designation.
- Filter by employment type.
- Filter by employee status.
- Server-side pagination.
- Sorting.
- Clear filters.
- Export employees.
- Row click to view employee profile.

Use dropdowns populated from existing organization masters.

## UX requirements

- Compact, readable tables.
- Consistent status indicators.
- Responsive layout.
- No unnecessary horizontal scrolling on normal desktop resolutions.
- Useful empty states.
- Skeleton/loading states.
- Clear API errors.
- Preserve filters when returning from an employee profile.

Do not hardcode employee information.

---

# 6. MODULE 2 – ADD EMPLOYEE

Create a multi-step Employee Registration screen.

Do not create one long form containing every employee field.

Use a clean step-by-step wizard.

## Step 1 – Personal Information

Fields:

- First Name.
- Middle Name (optional).
- Last Name.
- Display Name (generated, editable if permitted).
- Date of Birth.
- Gender.
- Profile Photograph.
- Personal Email.
- Mobile Number.
- Alternate Mobile Number (optional).
- Blood Group (optional).
- Marital Status (optional).
- Nationality (optional).

Validate required fields.

Use tenant-configurable requirements where applicable.

Avoid making sensitive personal fields mandatory unless justified.

## Step 2 – Employment Details

Fields:

- Employee ID.
- Legal Entity.
- Branch.
- Department.
- Designation.
- Job Grade (optional).
- Work Location.
- Date of Joining.
- Employment Type.
- Employee Category.
- Reporting Manager.
- Employment Status.
- Probation Period.
- Probation End Date.
- Confirmation Date (if applicable).

### Employee ID

Employee ID should be generated automatically based on tenant configuration.

Example:

```text
EMP00001
EMP00002
EMP00003
```

Client-specific examples:

```text
ABC-EMP-0001
FA-EMP-0001
```

Use the existing Phase 0 employee code configuration if available.

Important:

- Generated employee IDs must be unique within the tenant or configured legal-entity scope.
- Use transactional, concurrency-safe code generation.
- Do not generate IDs using `MAX(employee_id) + 1`.
- Allow manual employee IDs only when tenant configuration permits.
- Prevent duplicate employee IDs.

## Step 3 – Contact & Address

Fields:

### Current Address

- Address Line 1.
- Address Line 2.
- City.
- State.
- Postal Code.
- Country.

### Permanent Address

- Same as Current Address checkbox.
- Address fields.

### Emergency Contact

- Contact Name.
- Relationship.
- Mobile Number.
- Alternate Number (optional).

Support multiple emergency contacts where appropriate.

## Step 4 – Additional Details

Fields:

- Highest Qualification (optional).
- Previous Experience (optional).
- Previous Employer (optional).
- Work Email (optional).
- Work Phone (optional).
- Custom fields configured for the tenant.

Additional identity and bank-related details should be designed as restricted employee information, not included in unrestricted profile responses.

Where included, apply suitable encryption, masking, audit and field-level permissions.

## Step 5 – Documents

Allow uploading:

- Profile Photo.
- Identity Proof.
- Address Proof.
- Qualification Certificates.
- Previous Employment Documents.
- Appointment Letter.
- Other Custom Document Types.

Use existing document infrastructure from Phase 0.

Do not create a second document storage system.

Document type requirements must be configurable by tenant.

Allow employee creation without all optional documents.

Show pending documents on the employee profile.

## Step 6 – Review & Save

Display a structured summary:

- Personal details.
- Employment details.
- Contact details.
- Additional fields.
- Documents.

Actions:

- Back.
- Save Draft.
- Create Employee.
- Cancel.

Support draft persistence.

Ensure draft records are tenant-scoped and not treated as active employees.

On successful employee creation:

1. Save employee record.
2. Save personal and contact information.
3. Create initial employment assignment.
4. Record reporting manager.
5. Save custom field values.
6. Associate uploaded documents.
7. Create initial employment history entry.
8. Record audit events.
9. Display success message.
10. Redirect to Employee Profile.

Employee account invitation must be a separate optional action unless explicitly selected.

---

# 7. MODULE 3 – EMPLOYEE PROFILE

Develop a complete Employee Profile page.

Use a clear header and tabbed content.

## Employee Profile Header

Display:

- Employee photograph.
- Full name.
- Employee ID.
- Current designation.
- Department.
- Branch.
- Employment status.
- Work email.
- Joining date.

Actions:

- Edit Employee.
- Manage Employment.
- Manage Access.
- More Actions.

Show actions only when authorized.

## Recommended tabs

### Tab 1 – Overview

Display:

- Employee summary.
- Current employment information.
- Reporting manager.
- Emergency contact.
- Work location.
- Important employment dates.
- Pending documents.

### Tab 2 – Personal Details

Display:

- Personal information.
- Contact information.
- Addresses.
- Emergency contacts.
- Tenant custom fields.

Only authorized users may edit sensitive information.

### Tab 3 – Employment

Display:

- Legal entity.
- Branch.
- Department.
- Designation.
- Job grade.
- Work location.
- Employment type.
- Employee category.
- Reporting manager.
- Joining date.
- Probation.
- Confirmation status.

### Tab 4 – Documents

Display employee documents.

Columns:

- Document type.
- Document name.
- Uploaded date.
- Expiry date (if applicable).
- Verification status.
- Actions.

Actions:

- Upload.
- View/download.
- Verify.
- Reject verification.
- Replace document version.

### Tab 5 – History

Display chronological employment changes.

Examples:

- Employee joined.
- Department changed.
- Designation changed.
- Branch transferred.
- Reporting manager changed.
- Probation confirmed.
- Employment status changed.

### Tab 6 – Access

Display:

- Linked application user.
- Account status.
- Assigned roles.
- Authorized scopes.
- Last login, if available.
- Invitation status.

Use the existing Phase 0 identity module.

### Future tabs

Prepare the navigation architecture for:

- Attendance.
- Leave.
- Payroll.
- Performance.
- Assets.

Do not implement those business tabs with fake data.

Hide unavailable modules until their functionality exists.

---

# 8. MODULE 4 – EMPLOYMENT TYPES & EMPLOYEE CATEGORIES

Different clients may use different employment classifications.

Do not hardcode all employment types into application enums.

## Employment Type Master

Examples:

- Permanent.
- Contract.
- Part-Time.
- Temporary.
- Internship.
- Consultant.

Fields:

- Code.
- Name.
- Description.
- Active/Inactive.
- Display Order.

## Employee Category Master

Examples:

- Teaching Staff.
- Non-Teaching Staff.
- Administrative Staff.
- Technical Staff.
- Sales Staff.
- Support Staff.

Employee categories should be tenant-specific.

A school, an IT company, and a retail organization may have different categories.

## Configuration requirements

- Reuse existing master-data patterns.
- Maintain tenant isolation.
- Prevent duplicate codes.
- Support activation/deactivation.
- Preserve historical references.

---

# 9. MODULE 5 – EMPLOYEE STATUS & LIFECYCLE

Design employee status carefully.

Do not use a single status field to represent every employment condition.

Separate:

1. Employee record status.
2. Employment lifecycle status.
3. Probation/confirmation status.
4. User account status.

## Suggested employment lifecycle

```text
DRAFT
   ↓
PRE_JOINING
   ↓
ACTIVE
   ↓
NOTICE_PERIOD
   ↓
EXITED
```

Also support controlled transitions for cancellation or inactive records where applicable.

Probation should be represented separately from employment status.

An employee can be:

```text
Employment Status: ACTIVE
Probation Status: ON_PROBATION
Account Status: ENABLED
```

Or:

```text
Employment Status: ACTIVE
Probation Status: CONFIRMED
Account Status: DISABLED
```

Employee account status must not automatically change employment history.

## Employment status management

Support:

- Activate employee.
- Change employment status.
- Update probation status.
- Confirm employee.
- Record status reason.
- Effective date.
- Authorized change history.

Future exit workflows will manage full resignation and exit processing.

Do not implement the full exit module during Phase 1.

---

# 10. MODULE 6 – REPORTING MANAGER MANAGEMENT

Each employee may have a reporting manager.

## Requirements

- Select from eligible employees within the authorized organization.
- Support employees without reporting managers.
- Show the current reporting manager.
- Allow authorized manager changes.
- Store manager assignment history.
- Prevent an employee from reporting to themselves.
- Prevent circular reporting hierarchies.
- Validate legal-entity and tenant boundaries.

For example:

```text
CEO
 └── HR Manager
      └── HR Executive

CTO
 └── Development Manager
      ├── Java Developer
      ├── React Developer
      └── QA Engineer
```

Do not allow:

```text
Employee A → Employee B → Employee A
```

Provide a simple manager selection interface.

A full interactive organization chart is optional for this phase.

---

# 11. MODULE 7 – EMPLOYEE HISTORY

Employee history is essential for future payroll, attendance, performance and reporting.

Do not overwrite historical employment information without recording changes.

## Track changes

- Joining.
- Employment status.
- Legal entity.
- Branch.
- Department.
- Designation.
- Job grade.
- Reporting manager.
- Work location.
- Employment type.
- Employee category.
- Probation.
- Confirmation.

## History fields

- Employee.
- Change type.
- Previous value.
- New value.
- Effective date.
- Reason.
- Changed by.
- Changed at.
- Approval reference, where applicable.

## Example

| Date | Event | Previous | New |
|---|---|---|---|
| 01 Jan 2026 | Joined | — | Java Developer |
| 01 Jun 2026 | Department Change | Support | Development |
| 01 Oct 2026 | Promotion | Java Developer | Senior Developer |
| 01 Nov 2026 | Branch Transfer | Trivandrum | Kochi |

Employment history should be immutable after finalization, except through authorized correction operations with audit tracking.

Use effective-dated employment assignments where appropriate.

Do not build a complete promotion approval or transfer workflow in Phase 1; those belong to future lifecycle modules.

---

# 12. MODULE 8 – EMPLOYEE DOCUMENT MANAGEMENT

Reuse Phase 0 document storage and access control.

## Required functionality

- Upload documents.
- Link documents to employee.
- Classify by document type.
- View authorized documents.
- Download authorized documents.
- Maintain document metadata.
- Record verification status.
- Track expiry dates where applicable.
- Replace document versions.
- View document history.

## Verification states

- PENDING.
- VERIFIED.
- REJECTED.

## Security

- Tenant isolation.
- Employee-level authorization.
- Signed or authenticated downloads.
- Restricted access to identity documents.
- File type and size validation.
- No publicly accessible document URLs.
- Audit document access where appropriate.

Avoid unnecessarily storing full identity numbers in document metadata.

---

# 13. MODULE 9 – CUSTOM EMPLOYEE FIELDS

Reuse the Phase 0 custom field configuration engine.

## Examples

For an IT company:

- GitHub Profile.
- Technical Specialization.
- Project Allocation Code.

For an educational institution:

- Faculty Subject.
- Teaching Experience.
- Academic Qualification.

For a retail company:

- Store Assignment.
- Sales Region.
- Employee Uniform Size.

## Requirements

- Display configured fields dynamically.
- Validate required fields.
- Support configured field types.
- Save values securely.
- Include fields in employee profile.
- Respect field visibility and edit permissions.
- Prevent one tenant from using another tenant's definitions.

Avoid creating new database columns whenever a client requests an additional employee field.

Do not execute arbitrary custom validation scripts supplied by a tenant.

---

# 14. MODULE 10 – EMPLOYEE USER ACCOUNT LINKING

Employees and users are separate concepts.

An employee record does not necessarily need an application login.

## Example

```text
Employee Record
   │
   └── Optional User Account
         ├── Login
         ├── Roles
         ├── Permissions
         └── Tenant Membership
```

## Required actions

- Link existing user account.
- Invite employee to create account.
- View account status.
- Disable user access.
- Update authorized user-role assignments.
- Unlink account where permitted.

## Business rules

- A tenant employee can be linked only to a valid membership in the same tenant.
- Prevent duplicate employee-user links.
- One tenant membership should not be linked to multiple employee records.
- Disabling a user must not delete the employee.
- Employee status and account status must remain independent.
- Do not automatically grant HR Admin permissions.

Use the existing Phase 0 invitation and identity system.

---

# 15. MODULE 11 – EMPLOYEE BULK IMPORT

Develop CSV and Excel employee import functionality.

## Import workflow

```text
Download Template
       ↓
Upload File
       ↓
Validate
       ↓
Preview Records
       ↓
Display Errors
       ↓
Confirm Import
       ↓
Import Employees
       ↓
Summary Report
```

## Example template columns

- Employee Code.
- First Name.
- Last Name.
- Work Email.
- Mobile Number.
- Date of Joining.
- Legal Entity Code.
- Branch Code.
- Department Code.
- Designation Code.
- Employment Type.
- Employee Category.
- Reporting Manager Employee Code.
- Employment Status.

## Validation

Validate:

- Required columns.
- Required fields.
- Date formats.
- Duplicate employee codes.
- Existing employees.
- Valid branch.
- Valid department.
- Valid designation.
- Valid legal entity.
- Valid manager.
- Tenant ownership.
- Circular reporting relationships.
- Duplicate data within the uploaded file.

## Import behavior

- Support dry-run preview.
- Show row-wise errors.
- Allow users to download validation results.
- Import only after confirmation.
- Use batch processing.
- Avoid duplicate imports.
- Record import job status.
- Apply authorization and tenant isolation.

For the first release, use an all-or-nothing confirmed import where practical. If partial import is required, make it an explicit mode with clear reporting.

Do not silently overwrite existing employee records.

Employee update imports can be a future enhancement unless already supported by existing infrastructure.

---

# 16. MODULE 12 – EMPLOYEE REPORTS

Develop essential Employee Management reports.

## Required reports

### Employee Master Report

Columns:

- Employee ID.
- Name.
- Legal entity.
- Branch.
- Department.
- Designation.
- Employment type.
- Joining date.
- Employment status.

### Department-wise Employees

Display employee counts by department.

### Branch-wise Employees

Display employee counts by branch.

### Employee Status Report

Display:

- Active.
- On probation.
- On notice.
- Exited.
- Inactive, if supported.

### New Joinings Report

Filter by joining date range.

### Probation Report

Display probation end dates and confirmation status.

## Common report features

- Authorized organization filters.
- Date-range filters.
- Search.
- Pagination.
- Export CSV.
- Permission-aware columns.
- Correct tenant isolation.

Do not develop a complex BI reporting engine in this phase.

---

# 17. DATABASE DESIGN

Analyze the existing Phase 0 schema before creating new tables.

Reuse:

- tenants.
- legal_entities.
- branches.
- departments.
- designations.
- job_grades.
- work_locations.
- user_accounts.
- tenant_memberships.
- document_metadata.
- custom_field_definitions.
- audit_logs.

Do not recreate those tables.

## Proposed Employee Management entities

### employees

- id.
- tenant_id.
- employee_code.
- first_name.
- middle_name.
- last_name.
- display_name.
- date_of_birth.
- gender.
- personal_email.
- mobile_number.
- profile_photo_reference.
- record_status.
- created_at.
- updated_at.

### employee_employments

- id.
- tenant_id.
- employee_id.
- legal_entity_id.
- date_of_joining.
- employment_type_id.
- employee_category_id.
- employment_status.
- probation_status.
- probation_end_date.
- confirmation_date.
- effective_from.
- effective_to.

### employee_assignments

- id.
- tenant_id.
- employee_id.
- employment_id.
- branch_id.
- department_id.
- designation_id.
- job_grade_id.
- work_location_id.
- reporting_manager_id.
- effective_from.
- effective_to.

### employee_addresses

- id.
- tenant_id.
- employee_id.
- address_type.
- address_line_1.
- address_line_2.
- city.
- state.
- country.
- postal_code.

### employee_emergency_contacts

- id.
- tenant_id.
- employee_id.
- contact_name.
- relationship.
- mobile_number.
- alternate_number.
- is_primary.

### employee_additional_details

- id.
- tenant_id.
- employee_id.
- additional_information.

### employment_types

- id.
- tenant_id.
- code.
- name.
- status.
- display_order.

### employee_categories

- id.
- tenant_id.
- code.
- name.
- status.
- display_order.

### employee_history

- id.
- tenant_id.
- employee_id.
- event_type.
- previous_value.
- new_value.
- effective_date.
- reason.
- changed_by.
- created_at.

### employee_user_links

- id.
- tenant_id.
- employee_id.
- user_id.
- linked_at.
- status.

### employee_document_links

- id.
- tenant_id.
- employee_id.
- document_id.
- document_type.
- verification_status.
- expiry_date.

### employee_import_jobs

Reuse or extend existing Phase 0 import jobs.

Do not create a duplicate import framework.

## Important database requirements

- Tenant-aware foreign keys.
- UUID identifiers.
- Unique employee codes within configured scope.
- Proper indexes.
- Controlled status transitions.
- Effective-dated employment records.
- Audit logging.
- Flyway migrations.
- No duplicate organization master records.

If the proposed model conflicts with existing Phase 0 entities, adapt it while preserving the business requirements.

---

# 18. BACKEND API REQUIREMENTS

Use the existing API conventions.

Suggested base path:

`/api/v1/tenant/employees`

## Employee APIs

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/employees` | Employee list |
| POST | `/employees` | Create employee |
| GET | `/employees/{id}` | Employee details |
| PATCH | `/employees/{id}` | Update employee |
| GET | `/employees/summary` | Dashboard counts |
| GET | `/employees/{id}/employment` | Employment details |
| PATCH | `/employees/{id}/employment` | Update employment |
| GET | `/employees/{id}/history` | Employee history |
| GET | `/employees/{id}/documents` | Employee documents |
| POST | `/employees/{id}/documents` | Attach document |
| GET | `/employees/{id}/access` | User-account information |
| POST | `/employees/{id}/user-link` | Link user account |
| POST | `/employees/{id}/invite` | Invite employee |
| GET | `/employees/report` | Employee report |

## Master APIs

- Employment types.
- Employee categories.
- Employee status reference data.

## Import APIs

- Download template.
- Upload and validate.
- Preview errors.
- Confirm import.
- Get import status.
- Download validation report.

## Additional requirements

- DTO validation.
- Transaction handling.
- Correct HTTP status codes.
- Consistent error responses.
- Tenant-aware queries.
- Organization-level authorization.
- Server-side filtering and pagination.
- OpenAPI documentation.
- Audit events.
- Integration tests.

Do not expose internal JPA entities through API responses.

---

# 19. EMPLOYEE PERMISSIONS

Extend the Phase 0 permission catalog.

Recommended permissions:

```text
employee.profile.view
employee.profile.create
employee.profile.update
employee.profile.deactivate

employee.personal.view
employee.personal.update

employee.employment.view
employee.employment.update

employee.history.view

employee.document.view
employee.document.upload
employee.document.verify

employee.import.execute
employee.export.execute

employee.account.manage

employee.report.view
```

Sensitive details should have separate permissions where necessary.

For example:

```text
employee.identity_document.view
employee.bank_details.view
employee.bank_details.update
```

Apply data scopes:

- OWN.
- DIRECT_REPORTS.
- TEAM.
- ASSIGNED_BRANCHES.
- LEGAL_ENTITY.
- TENANT.

Implement these scopes using actual employee reporting relationships and organization assignments.

## Example permissions

HR Admin:

- View employees within authorized organizational scope.
- Create and update authorized employees.
- Manage employee documents.
- Manage employment assignments.
- View authorized reports.

Reporting Manager:

- View permitted team employee details.
- View reporting hierarchy.
- No unrestricted access to sensitive personal documents.

Employee:

- View own permitted profile information.
- No permission to edit employment assignments.
- No unrestricted access to other employee records.

Do not grant all employee permissions to every authenticated user.

---

# 20. FRONTEND COMPONENTS

Reuse Phase 0 UI components.

Recommended Employee Management components:

```text
EmployeeDirectory
EmployeeTable
EmployeeFilters
EmployeeSummaryCards

EmployeeFormWizard
PersonalDetailsStep
EmploymentDetailsStep
ContactDetailsStep
AdditionalDetailsStep
DocumentsStep
EmployeeReviewStep

EmployeeProfile
EmployeeProfileHeader
EmployeeOverview
EmployeePersonalDetails
EmployeeEmploymentDetails
EmployeeDocuments
EmployeeHistory
EmployeeAccess

EmploymentTypeMaster
EmployeeCategoryMaster

EmployeeImport
EmployeeImportPreview
EmployeeImportErrors

EmployeeReports
```

Keep API logic separate from UI components.

Use TypeScript models and centralized API services.

Follow established naming conventions.

---

# 21. REQUIRED DEVELOPMENT ORDER

Develop Phase 1 in the following order.

## Stage 1 – Existing Project Analysis

- Inspect Phase 0 modules.
- Review database schema.
- Review tenant architecture.
- Review organization masters.
- Review user and role management.
- Review document infrastructure.
- Review custom field engine.
- Identify reusable frontend components.

**Outcome:** Confirm implementation approach without unnecessary duplication.

## Stage 2 – Employee Data Model

- Create employee entities.
- Create employment entities.
- Create employment assignment model.
- Create address and emergency contact entities.
- Create employment type/category masters.
- Create history model.
- Add database migrations.
- Add database indexes and constraints.

**Outcome:** Employee database architecture is ready.

## Stage 3 – Employee Backend APIs

- Employee CRUD.
- Employee details.
- Employment assignments.
- Manager hierarchy.
- Employee status management.
- Employee ID generation.
- Validation.
- Authorization.
- Tenant isolation.

**Outcome:** Core employee APIs work.

## Stage 4 – Employee Directory UI

- Employee list.
- Summary cards.
- Filters.
- Search.
- Sorting.
- Pagination.
- Navigation to employee profile.

**Outcome:** Functional employee listing screen.

## Stage 5 – Employee Registration Wizard

- Personal details.
- Employment details.
- Contact details.
- Additional fields.
- Documents.
- Review.
- Save Draft.
- Create Employee.

**Outcome:** Users can create valid employee records.

## Stage 6 – Employee Profile

- Profile header.
- Overview.
- Personal details.
- Employment.
- Documents.
- History.
- Account access.

**Outcome:** Complete Employee Profile screen.

## Stage 7 – Employee History & Manager Structure

- Employment change history.
- Assignment history.
- Reporting manager.
- Hierarchy validation.
- Probation and status management.

**Outcome:** Employee changes are traceable.

## Stage 8 – Documents & User Accounts

- Document linking.
- Document verification.
- Employee-user linking.
- Invitations.
- Account management integration.

**Outcome:** Employees can have secure documents and optional ERP access.

## Stage 9 – Bulk Import

- Template download.
- File upload.
- Validation.
- Preview.
- Confirmation.
- Import processing.
- Error reports.

**Outcome:** Existing customer employee records can be migrated.

## Stage 10 – Reports & Final QA

- Employee reports.
- Summary widgets.
- Data scope tests.
- Tenant isolation tests.
- API integration tests.
- Frontend testing.
- Regression testing.

**Outcome:** Phase 1 is production-ready for controlled customer onboarding.

---

# 22. IMPORTANT BUSINESS RULES

Follow these rules carefully.

1. An employee belongs to one tenant.
2. An employee may have multiple historical employment records and assignments.
3. An employee must not reference another tenant's legal entity, branch, department, designation or manager.
4. Employee codes must be unique within their configured scope.
5. Employee identity must remain stable when branch, department or designation changes.
6. Employment changes must maintain history.
7. Employee and user account statuses are independent.
8. Creating an employee should not automatically create an unrestricted login.
9. Custom fields must respect tenant configuration.
10. Documents must respect tenant and record-level authorization.
11. Branch HR must see only authorized employees.
12. Reporting managers must see only authorized reporting relationships.
13. Employee records must not be permanently deleted casually.
14. Historical assignments must remain available for future attendance and leave calculations.
15. Do not introduce payroll or attendance business logic into employee services.
16. No employee data must leak across tenants.

---

# 23. TESTING REQUIREMENTS

Create tests covering:

### Employee registration

- Valid employee creation.
- Missing mandatory fields.
- Duplicate employee code.
- Invalid branch.
- Invalid designation.
- Invalid manager.
- Draft creation.
- Custom field validation.

### Tenant isolation

- Cross-tenant employee access.
- Cross-tenant employment update.
- Cross-tenant document access.
- Cross-tenant employee import.
- Cross-tenant user linking.

### Employment management

- Department change.
- Branch transfer.
- Designation change.
- Manager change.
- Historical record preservation.
- Invalid date ranges.
- Circular manager hierarchy.

### Authorization

- HR Admin creates employee.
- Branch HR accesses authorized employees.
- Branch HR cannot access other branches.
- Reporting Manager sees authorized team records.
- Employee sees permitted own information.
- Unauthorized user cannot modify employment details.

### Import

- Valid import.
- Invalid master references.
- Duplicate employees.
- Invalid manager.
- Invalid dates.
- Invalid tenant references.
- Repeated import confirmation.

### Frontend

- Required validation.
- Wizard navigation.
- Form draft persistence.
- API error handling.
- Employee list filtering.
- Employee profile rendering.
- Permission-based actions.

Run all existing Phase 0 regression tests.

---

# 24. PHASE 1 COMPLETION CRITERIA

Phase 1 is complete only when:

- [ ] Employee Directory works with real API data.
- [ ] Employee Registration Wizard works.
- [ ] Employee Profile works.
- [ ] Personal and contact details are managed securely.
- [ ] Employment assignments are functional.
- [ ] Reporting manager relationships work.
- [ ] Employment types and categories are configurable.
- [ ] Employee status transitions are validated.
- [ ] Employee history is preserved.
- [ ] Employee document management works.
- [ ] Custom employee fields work.
- [ ] Employee user-account linking works.
- [ ] Employee invitations work.
- [ ] Bulk import works.
- [ ] Employee reports work.
- [ ] Tenant isolation tests pass.
- [ ] Role and permission tests pass.
- [ ] Database migrations succeed.
- [ ] Existing Phase 0 features continue working.
- [ ] API documentation is updated.
- [ ] No critical defects remain.

---

# 25. FINAL AI AGENT INSTRUCTIONS

Begin Phase 1 development by analyzing the completed Phase 0 codebase.

Do not start by blindly generating new files.

First understand the existing:

- Application architecture.
- Database entities.
- APIs.
- Authentication and authorization.
- Tenant isolation.
- Organization structure.
- Custom fields.
- Documents.
- Audit functionality.
- Frontend component library.

Then develop the Employee Management Module step by step.

**Prioritize:**

1. Reusing Phase 0 architecture.
2. Maintaining secure tenant isolation.
3. Simple employee registration and management.
4. Correct employment history.
5. Tenant-specific customization.
6. Clean, consistent UX.
7. Reusable code for later modules.
8. Complete backend/frontend integration.

After each stage, report:

- Implemented functionality.
- Modified and created files.
- Database migrations.
- APIs.
- UI screens.
- Tests executed.
- Remaining issues.
- Next stage.

**Do not begin Phase 2 Attendance or Leave Management during this task.**

Expected final result:

A fully functional, multi-tenant Employee Management Module integrated with the existing ERP, ready to support Attendance, Leave, Payroll, Performance, Recruitment, and other future HR modules.
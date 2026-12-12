# HR MANAGEMENT ERP
## PHASE 2 – EMPLOYEE SELF-SERVICE, ONBOARDING & HR OPERATIONS
### Complete AI Agent Development Prompt

**Project:** Multi-Tenant HR Management ERP  
**Phase:** 2  
**Previous Phases:** Phase 0 and Phase 1 completed  
**Technology:** Java Spring Boot + React + TypeScript + PostgreSQL  
**Deployment:** Shared SaaS + Dedicated Client Deployments  
**Initial Market:** India, expansion-ready  

---

# 1. YOUR ROLE

Act as a Senior SaaS ERP Architect, Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, Security Engineer, and UI/UX Designer.

Your task is to develop **Phase 2 of the existing HR ERP application**.

Phase 0 and Phase 1 are already developed.

You must carefully analyze the existing codebase before making modifications.

Do not recreate existing modules.

Do not develop a new application.

Extend the existing HR ERP architecture.

## Critical development rules

1. Reuse the existing multi-tenant foundation.
2. Reuse existing Employee Management functionality.
3. Reuse existing user accounts, roles, and permissions.
4. Reuse existing workflow and approval engines.
5. Reuse existing notifications.
6. Reuse existing document storage services.
7. Reuse existing custom fields.
8. Reuse existing audit logging.
9. Reuse existing organization masters.
10. Reuse existing UI design patterns.
11. Avoid duplicate database tables.
12. Avoid rewriting working services.
13. Maintain tenant isolation.
14. Keep all new features configurable per tenant.
15. Build fully functional frontend and backend features.
16. Do not use hardcoded or mock data in production screens.
17. Do not implement unrelated future modules.

If Phase 0 or Phase 1 already provides any required functionality, extend or reuse that implementation instead of creating an alternative.

---

# 2. PHASE 2 OBJECTIVE

Develop a complete Employee Self-Service and HR Operations module.

The system must allow:

- Employees to access their own HR portal.
- Employees to view and update permitted personal information.
- HR administrators to create and manage onboarding processes.
- New employees to complete joining formalities.
- HR to assign and verify onboarding documents.
- Employees to upload required documents.
- HR to generate letters using employee information.
- Employees to download authorized HR letters.
- HR to create and track employee requests.
- Employees to track requests and approvals.
- Managers to handle assigned approvals.
- HR to view onboarding and document completion status.
- Users to receive relevant notifications.
- HR administrators to view initial dashboard analytics.

All functionality must work independently for each tenant.

---

# 3. PHASE 2 MODULES

Develop these modules:

1. Employee Self-Service Portal.
2. Employee Onboarding.
3. Onboarding Checklist Configuration.
4. Employee Documents & Verification.
5. HR Letters & Document Templates.
6. Employee Profile Update Requests.
7. HR Request Center.
8. Notification & Reminder Integration.
9. Initial HR Dashboard.
10. Role-Based Access & Reporting.

These modules must integrate with the Phase 1 Employee Management system.

---

# 4. EMPLOYEE SELF-SERVICE (ESS)

## Objective

Provide a simple employee portal where employees can manage their own HR-related activities.

The UI must be separate from the HR administration experience, while reusing the same authentication system and design components.

## 4.1 ESS Navigation

Suggested sidebar:

Dashboard

My Profile
- Personal Information
- Employment Information
- Contact Information
- Documents

My Requests
- All Requests
- Profile Changes
- Document Requests
- Other HR Requests

My Onboarding

My Letters

Notifications

Company
- Announcements
- Policies

Future modules:
- My Attendance
- My Leave
- My Payslips
- My Performance

Do not display future modules as functional until developed and enabled.

## 4.2 Employee Dashboard

Display:

- Employee name and photograph.
- Employee ID.
- Designation.
- Department.
- Branch.
- Reporting manager.
- Employment status.
- Joining date.
- Onboarding completion status.
- Pending document submissions.
- Pending HR requests.
- Recent notifications.
- Recent HR letters.
- Company announcements.

Use actual backend data.

Do not display information belonging to another employee.

## 4.3 My Profile

Reuse the Phase 1 Employee Profile.

Do not create a second employee database or duplicate profile business logic.

Show:

- Personal details.
- Contact information.
- Address.
- Emergency contacts.
- Employment details.
- Reporting manager.
- Employee documents.
- Configured custom fields.

Employee-editable fields must be controlled by tenant configuration and permissions.

### Example

An employee can update:

- Mobile number.
- Residential address.
- Emergency contact.

But normally cannot directly modify:

- Employee ID.
- Joining date.
- Branch.
- Department.
- Designation.
- Reporting manager.
- Employment type.

These restrictions must be configurable and enforced by the backend.

For fields requiring HR approval, create a profile update request instead of directly changing the employee record.

---

# 5. EMPLOYEE ONBOARDING MANAGEMENT

## Objective

Manage the complete employee joining process.

Onboarding must be available for employees created through Phase 1.

Do not depend on the Recruitment module, which will be developed later.

## 5.1 Onboarding List Screen

Create a screen under:

People → Onboarding

Display:

- Employee.
- Employee ID.
- Joining date.
- Department.
- Branch.
- Assigned HR.
- Completion percentage.
- Pending tasks.
- Onboarding status.
- Actions.

Filters:

- Branch.
- Department.
- Joining date.
- Status.
- Assigned HR.
- Completion status.

Top actions:

- Start Onboarding.
- Manage Templates.

## 5.2 Onboarding Template Configuration

Each tenant must be able to configure onboarding checklists.

Fields:

- Template name.
- Template code.
- Description.
- Applicable legal entity.
- Applicable branch.
- Applicable department.
- Applicable employee category.
- Employment type.
- Active status.

Example templates:

- IT Employee Onboarding.
- Faculty Onboarding.
- Administrative Staff Onboarding.
- Retail Staff Onboarding.

## 5.3 Checklist Task Configuration

Each template supports multiple tasks.

Task fields:

- Task title.
- Description.
- Task category.
- Task owner type.
- Assigned role or responsible user.
- Mandatory/optional.
- Due date rule.
- Display order.
- Completion requirements.
- Applicable conditions.
- Document requirement, if applicable.

Task owner types:

- Employee.
- HR.
- Reporting Manager.
- IT Administrator.
- Department Head.
- Specific Authorized User.

## Example IT onboarding checklist

1. Complete personal information.
2. Submit identity proof.
3. Submit qualification certificates.
4. Submit previous employment documents.
5. Submit bank details, if required.
6. Accept company policies.
7. Sign employment agreement.
8. Allocate laptop.
9. Create official email account.
10. Complete induction training.
11. HR verification.
12. Complete onboarding.

These tasks must be configurable.

Do not hardcode the same checklist for every client.

## 5.4 Start Employee Onboarding

HR chooses:

- Employee.
- Onboarding template.
- Assigned HR.
- Start date.
- Expected completion date.

The system creates an onboarding instance with checklist task records.

Use the published version of the template at the time onboarding begins.

Changes to the template must not unexpectedly modify existing onboarding instances.

## 5.5 Onboarding Detail Screen

Display:

Employee information.

Onboarding progress.

Task checklist.

Task owner.

Due date.

Task status.

Submitted documents.

Comments.

Approval history.

Actions.

## Task states

- NOT_STARTED.
- IN_PROGRESS.
- PENDING_VERIFICATION.
- COMPLETED.
- REJECTED.
- SKIPPED (optional tasks only).
- CANCELLED, where authorized.

Maintain task history.

## Completion rules

- Mandatory tasks must be completed.
- Required document verification must be finished.
- Employee acknowledgements must be recorded.
- Pending mandatory approvals must be resolved.
- HR can finalize onboarding only when all required conditions are satisfied.

Do not automatically activate an employee account or alter employment status without an explicit configured business rule.

---

# 6. EMPLOYEE DOCUMENT MANAGEMENT

## Objective

Extend the existing Phase 0 document infrastructure and Phase 1 employee document linking.

Do not build a duplicate document service.

## 6.1 Document Type Configuration

Create or reuse document type definitions.

Example types:

- Identity Proof.
- Address Proof.
- Qualification Certificate.
- Previous Employment Certificate.
- Experience Certificate.
- Appointment Letter.
- Employment Agreement.
- Bank Document.
- Other HR Documents.

Each document type supports:

- Code.
- Name.
- Description.
- Required/optional.
- Expiry date required.
- Verification required.
- Employee upload allowed.
- Allowed file formats.
- Maximum file size.
- Sensitive classification.
- Applicable employee category.
- Status.

## 6.2 Employee Document Screen

Display:

- Document type.
- Document name.
- Uploaded by.
- Uploaded date.
- Expiry date.
- Verification status.
- Verified by.
- Verification date.
- Actions.

Actions:

- Upload.
- View.
- Download.
- Replace.
- Submit for verification.
- Verify.
- Reject.
- Request resubmission.

## Verification workflow

Employee uploads document.

Document becomes PENDING_VERIFICATION.

Authorized HR reviews it.

HR can:

- Verify.
- Reject with reason.
- Request resubmission.

Notify employee when action is required.

## Document expiry tracking

Track documents with expiry dates.

Provide configurable reminders.

Example:

- 30 days before expiry.
- 15 days before expiry.
- 7 days before expiry.

Do not hardcode reminder intervals.

## Document security

- Use authorized storage access.
- Enforce tenant isolation.
- Restrict sensitive documents.
- Validate file type and content.
- Prevent malicious uploads.
- Keep document versions.
- Audit important actions.
- Never expose unrestricted public storage URLs.

---

# 7. HR LETTERS & DOCUMENT AUTOMATION

## Objective

Allow HR to generate professional employee letters using reusable templates.

## 7.1 Letter Template Management

Create a screen:

HR Operations → Letter Templates

Fields:

- Template name.
- Template code.
- Letter type.
- Legal entity.
- Applicable employee category.
- Language.
- Template content.
- Logo/letterhead.
- Signature details.
- Active status.

Support template versioning.

## 7.2 Letter types

Initial types:

- Offer Letter.
- Appointment Letter.
- Joining Letter.
- Welcome Letter.
- Employment Agreement.
- Probation Confirmation Letter.
- Salary Certificate.
- No Objection Certificate.
- General HR Letter.

Future types:

- Promotion Letter.
- Transfer Letter.
- Salary Revision Letter.
- Warning Letter.
- Experience Certificate.
- Relieving Letter.

Future types may be configured as templates, but their dedicated business workflows should not be implemented prematurely.

## 7.3 Template variables

Support approved variables such as:

- Employee name.
- Employee code.
- Designation.
- Department.
- Branch.
- Legal entity name.
- Date of joining.
- Reporting manager.
- Document issue date.
- Company address.
- Authorized signatory.

Use a safe variable resolution engine.

Do not allow templates to execute arbitrary code or access confidential employee fields without authorization.

## 7.4 Generate Letter

HR selects:

- Employee.
- Letter type.
- Template.
- Issue date.
- Authorized signatory.
- Optional remarks.

System:

1. Validates permission.
2. Loads employee data.
3. Resolves permitted template variables.
4. Generates document.
5. Stores generated document securely.
6. Creates letter history record.
7. Makes the letter available according to visibility settings.
8. Sends notification when appropriate.

## 7.5 Letter preview

Provide a preview before generating the final letter.

Support PDF output.

Generated letters must preserve the template version and values used at issuance.

Do not silently change previously issued letters when employee data changes.

## 7.6 Employee letters

Employees should be able to:

- View authorized letters.
- Download letters.
- See issue dates.
- See document status.

Only publish a letter to ESS after authorization or release.

---

# 8. EMPLOYEE PROFILE UPDATE REQUESTS

## Objective

Allow employees to request changes to permitted profile information.

## Example

Employee changes residential address.

If tenant policy requires approval:

1. Employee edits address.
2. System creates a change request.
3. HR receives an approval task.
4. HR approves or rejects.
5. On approval, employee information is updated.
6. Change is recorded in history.
7. Employee receives notification.

## Configurable fields

Each field should support an update policy:

- READ_ONLY.
- DIRECT_EDIT.
- APPROVAL_REQUIRED.

The backend must enforce the policy.

## Change request details

- Employee.
- Field or data section.
- Previous value.
- Proposed value.
- Reason.
- Supporting document, if applicable.
- Request date.
- Approval status.
- Reviewed by.
- Review comments.

Keep proposed changes separate from current employee data until approved.

## Important rules

- Do not permit changes to unauthorized fields.
- Validate data before request submission.
- Revalidate when approving.
- Handle cases where the current value has changed while approval is pending.
- Record before/after values.
- Prevent unauthorized approval of a user's own request where separation of duties is configured.

Reuse Phase 0 workflow engine.

---

# 9. HR REQUEST CENTER

## Objective

Create a reusable employee request framework for current and future HR modules.

## 9.1 Employee Requests Screen

Display:

- Request number.
- Request type.
- Requested date.
- Description.
- Status.
- Assigned approver.
- Last updated date.
- Actions.

Initial supported requests:

- Profile update.
- Document correction.
- Document resubmission.
- General HR request.

Future request types:

- Leave application.
- Attendance regularization.
- Asset request.
- Transfer request.
- Resignation request.

Do not implement future business processes in this phase.

## 9.2 Request statuses

- DRAFT.
- SUBMITTED.
- IN_REVIEW.
- APPROVED.
- REJECTED.
- CANCELLED.
- COMPLETED.

Ensure statuses have valid transition rules.

## 9.3 HR Request Management

HR should be able to:

- View authorized requests.
- Filter requests.
- Assign request owner.
- Add comments.
- Review attachments.
- Approve/reject when applicable.
- Close requests.
- View history.

Request permissions and approval assignments must be enforced by the backend.

## 9.4 Approval integration

Reuse workflow definitions and tasks from Phase 0.

Avoid creating a separate approval engine for the HR Request Center.

---

# 10. NOTIFICATIONS & REMINDERS

Extend the existing notification service.

## Required notifications

- Onboarding started.
- Onboarding task assigned.
- Onboarding task overdue.
- Document uploaded.
- Document rejected.
- Document verified.
- Document expiry reminder.
- Profile update submitted.
- Approval requested.
- Request approved.
- Request rejected.
- HR letter issued.
- Onboarding completed.

## Notification features

- In-app notifications.
- Email notifications.
- Read/unread status.
- Notification history.
- Retry failed messages.
- Configurable notification preferences.
- Configurable reminder schedules.

Avoid excessive duplicate notifications.

Background jobs must run with verified tenant context.

---

# 11. INITIAL HR DASHBOARD

## Objective

Expand the existing dashboard to show relevant employee and HR operation statistics.

## Dashboard cards

Display:

- Total employees.
- Active employees.
- New joinings this month.
- Employees on probation.
- Employees under notice period.
- Pending onboarding.
- Onboarding completed this month.
- Pending document verification.
- Expiring documents.
- Pending HR requests.

## Dashboard sections

### Joining Overview

Upcoming joinings and recently joined employees.

### Onboarding Status

Show employees with incomplete onboarding.

### Document Alerts

Show pending or expiring documents.

### Pending Approvals

Display approval tasks assigned to the logged-in user.

### Upcoming Events

Birthdays and work anniversaries, subject to employee privacy and tenant settings.

### Quick Actions

- Add Employee.
- Start Onboarding.
- Verify Documents.
- Generate Letter.
- View Requests.

## Dashboard permissions

- Tenant HR Admin sees authorized tenant-wide data.
- Branch HR sees authorized branches.
- Manager sees authorized team data.
- Employee sees own dashboard.

Do not build attendance or payroll analytics yet.

---

# 12. COMPANY POLICIES & ANNOUNCEMENTS

Develop a lightweight foundation.

## Company Policies

HR can:

- Upload policy documents.
- Assign a policy to legal entities or branches.
- Publish policy versions.
- Control policy visibility.
- Require employee acknowledgement.
- View acknowledgement status.

Employee can:

- View permitted policies.
- Download policies.
- Acknowledge required policies.

Track:

- Policy version.
- Employee.
- Acknowledgement date.
- Actor.
- Status.

## Company Announcements

HR can:

- Create announcements.
- Set title and description.
- Choose target audience.
- Set publication date.
- Set expiry date.
- Publish/unpublish.

Employee can view active announcements within their authorized audience.

Do not build a full employee engagement or survey module in this phase.

---

# 13. DATABASE DESIGN

Analyze existing Phase 0 and Phase 1 schemas before adding entities.

Reuse existing:

- Employees.
- Employee Employment.
- Employee Assignments.
- User Accounts.
- Tenant Memberships.
- Roles.
- Permissions.
- Workflow Definitions.
- Workflow Instances.
- Document Metadata.
- Employee Document Links.
- Notification Infrastructure.
- Audit Logs.
- Custom Fields.

## Proposed new entities

### Onboarding

- onboarding_templates
- onboarding_template_versions
- onboarding_template_tasks
- employee_onboarding
- employee_onboarding_tasks
- onboarding_task_actions

### Documents

Extend existing document entities where possible.

Additional entities only if required:

- employee_document_requirements
- document_verification_history
- document_expiry_reminders

### HR Letters

- hr_letter_templates
- hr_letter_template_versions
- employee_hr_letters

Reuse existing template infrastructure wherever possible.

### HR Requests

- hr_request_types
- hr_requests
- hr_request_comments
- hr_request_attachments
- employee_profile_change_requests

### Company Policies

- company_policies
- company_policy_versions
- employee_policy_acknowledgements

### Announcements

- company_announcements
- announcement_audiences

## Common database requirements

- Every tenant-owned entity must include tenant_id.
- Use tenant-aware foreign keys.
- Use UUID identifiers.
- Add meaningful indexes.
- Support effective dates.
- Preserve important historical records.
- Avoid redundant employee data.
- Use existing Flyway conventions.
- Maintain audit history.
- Ensure sensitive documents are protected.
- Support template versioning.

Do not create unnecessary tables when existing infrastructure can be extended safely.

---

# 14. BACKEND API REQUIREMENTS

Follow existing Phase 0 and Phase 1 API conventions.

Use versioned REST endpoints.

Suggested prefix:

/api/v1/tenant/

## ESS APIs

- GET /me/employee-profile
- GET /me/dashboard
- GET /me/documents
- GET /me/letters
- GET /me/requests
- GET /me/onboarding

Use the application's established /me route conventions where appropriate.

## Onboarding APIs

- GET /onboarding
- POST /onboarding
- GET /onboarding/{id}
- GET /onboarding/templates
- POST /onboarding/templates
- POST /onboarding/templates/{id}/versions
- POST /onboarding/{id}/tasks/{taskId}/actions
- POST /onboarding/{id}/complete

## Documents APIs

- GET /employees/{id}/documents
- POST /employees/{id}/documents
- POST /documents/{id}/verify
- POST /documents/{id}/reject
- GET /documents/expiring

## HR Letter APIs

- GET /hr-letter-templates
- POST /hr-letter-templates
- GET /hr-letters
- POST /hr-letters/preview
- POST /hr-letters/generate
- GET /hr-letters/{id}
- GET /hr-letters/{id}/download

## HR Request APIs

- GET /hr-requests
- POST /hr-requests
- GET /hr-requests/{id}
- POST /hr-requests/{id}/submit
- POST /hr-requests/{id}/cancel
- POST /hr-requests/{id}/comments
- GET /hr-requests/{id}/history

## Profile Update APIs

- GET /profile-change-requests
- POST /profile-change-requests
- GET /profile-change-requests/{id}

Approval actions should reuse the existing workflow APIs.

## Dashboard APIs

- GET /hr-dashboard/summary
- GET /hr-dashboard/onboarding
- GET /hr-dashboard/document-alerts
- GET /hr-dashboard/pending-actions

## API rules

- Reuse existing authentication.
- Enforce tenant context.
- Enforce employee-record permissions.
- Validate request payloads.
- Prevent cross-tenant references.
- Use DTOs.
- Apply pagination.
- Support filtering and sorting.
- Use transactions appropriately.
- Record audit events.
- Update OpenAPI documentation.

---

# 15. ROLES & PERMISSIONS

Extend existing permissions.

## ESS

- ess.dashboard.view
- ess.profile.view
- ess.profile.update.request
- ess.document.upload
- ess.letter.view
- ess.request.create
- ess.request.view.own

## Onboarding

- onboarding.view
- onboarding.create
- onboarding.template.manage
- onboarding.task.update
- onboarding.task.verify
- onboarding.complete

## Documents

- employee.document.view
- employee.document.upload
- employee.document.verify
- employee.document.reject

## HR Letters

- hr.letter.template.manage
- hr.letter.generate
- hr.letter.view
- hr.letter.publish

## HR Requests

- hr.request.view
- hr.request.assign
- hr.request.manage
- hr.request.close

## HR Dashboard

- hr.dashboard.view

Do not duplicate existing Phase 0/1 permission codes.

Use effective permissions already implemented in the application.

Data-level authorization is mandatory.

---

# 16. FRONTEND UI/UX DESIGN

Follow the existing ERP design system.

## HR Admin navigation

People
- Employees
- Onboarding
- Employee Documents

HR Operations
- HR Requests
- Letter Templates
- Generated Letters
- Company Policies
- Announcements

Dashboard
- HR Overview

## Employee navigation

Dashboard

My Profile

My Onboarding

My Documents

My Letters

My Requests

Company
- Policies
- Announcements

Notifications

## UI principles

- Simple, understandable screens.
- Consistent colors.
- Reuse existing forms and tables.
- Avoid large, confusing forms.
- Use step-based onboarding.
- Use clear progress indicators.
- Display task status clearly.
- Use compact document lists.
- Show actionable pending tasks.
- Support mobile and desktop.
- Maintain accessible controls.
- Use real backend data.

Avoid creating duplicate Employee Profile screens.

Build role-appropriate views around the shared employee data model.

---

# 17. DEVELOPMENT ORDER

Develop Phase 2 in these stages.

## Stage 1 – Existing Project Analysis

Inspect:

- Phase 0 platform.
- Phase 1 Employee Management.
- Identity and role modules.
- Document storage.
- Workflow engine.
- Notifications.
- Audit logs.
- Existing frontend layouts and shared components.

Identify reusable code and required extensions.

## Stage 2 – Employee Self-Service

Develop:

- Employee dashboard.
- My Profile.
- Employee-specific API access.
- Role-based navigation.
- Basic employee document and letter access.

## Stage 3 – Onboarding Foundation

Develop:

- Onboarding templates.
- Checklist configuration.
- Template versions.
- Employee onboarding assignment.
- Task creation.
- Task management.
- Progress calculation.

## Stage 4 – Document Verification

Develop:

- Document requirements.
- Verification and rejection.
- Resubmission.
- Document expiry.
- HR document review.
- ESS document upload.

## Stage 5 – HR Letters

Develop:

- Letter templates.
- Template variable engine.
- Letter preview.
- PDF generation.
- Letter history.
- Employee downloads.

## Stage 6 – Profile Update Requests

Develop:

- Editable field configuration.
- Profile change request.
- Workflow integration.
- Approval/rejection.
- Employee record update.
- Change history.

## Stage 7 – HR Request Center

Develop:

- Request types.
- Request creation.
- Request list.
- Approval/assignment.
- Comments.
- Request history.
- Status tracking.

## Stage 8 – Policies & Announcements

Develop:

- Company policies.
- Policy versions.
- Employee acknowledgements.
- Announcements.
- Audience restrictions.

## Stage 9 – Notifications & Dashboard

Develop:

- Event notifications.
- Reminder jobs.
- Pending action widgets.
- Onboarding analytics.
- Document alerts.
- HR dashboard summaries.

## Stage 10 – Testing & Final Integration

Complete:

- Backend tests.
- Frontend tests.
- Tenant-isolation tests.
- Document security tests.
- Workflow integration tests.
- Role/permission tests.
- Phase 0 and Phase 1 regression tests.
- SaaS deployment validation.
- Dedicated deployment validation.

---

# 18. TESTING REQUIREMENTS

Mandatory test scenarios:

1. Employee sees only their own profile.
2. Employee cannot access another employee's documents.
3. Branch HR sees only authorized branch employees.
4. Client A cannot access Client B onboarding records.
5. Onboarding template changes do not corrupt active onboarding.
6. Mandatory incomplete tasks prevent final onboarding completion.
7. Documents require verification when configured.
8. Unauthorized HR users cannot approve restricted documents.
9. Document expiry reminders respect tenant configuration.
10. Letter templates resolve only authorized employee information.
11. Generated letters preserve issued content and template version.
12. Employees cannot access unpublished letters.
13. Profile changes requiring approval do not update master records prematurely.
14. Approved changes correctly update employee information.
15. Rejected changes preserve the original information.
16. Request history remains available.
17. Notifications go only to intended authorized recipients.
18. Tenant suspension prevents unauthorized ESS access.
19. Existing Phase 0 and Phase 1 modules remain functional.
20. Dedicated deployments work with the same product code.

---

# 19. PHASE 2 COMPLETION CHECKLIST

- [ ] Employee Self-Service dashboard.
- [ ] Employee My Profile.
- [ ] Employee-specific authorization.
- [ ] Onboarding template management.
- [ ] Onboarding checklist configuration.
- [ ] Employee onboarding assignments.
- [ ] Onboarding task progress tracking.
- [ ] Document requirement configuration.
- [ ] Document upload and verification.
- [ ] Document expiry notifications.
- [ ] HR letter template management.
- [ ] Letter preview and PDF generation.
- [ ] Generated letter history.
- [ ] Employee letter downloads.
- [ ] Employee profile change requests.
- [ ] HR request management.
- [ ] Approval workflow integration.
- [ ] Company policy publishing.
- [ ] Employee policy acknowledgements.
- [ ] Company announcements.
- [ ] Notifications and reminders.
- [ ] Initial HR dashboard.
- [ ] Tenant isolation verified.
- [ ] Permissions verified.
- [ ] Database migrations successful.
- [ ] Existing functionality preserved.
- [ ] Critical tests passing.

---

# 20. FINAL AI AGENT INSTRUCTIONS

Start by inspecting the existing Phase 0 and Phase 1 codebase.

Do not recreate features that already exist.

Prepare an implementation checklist based on the actual project structure.

Then implement Phase 2 in the specified development order.

For every stage:

1. Analyze existing functionality.
2. Identify required backend changes.
3. Identify required database migrations.
4. Implement or extend APIs.
5. Develop frontend screens.
6. Integrate actual backend data.
7. Add validations and permissions.
8. Add audit logs where necessary.
9. Write and run tests.
10. Fix detected issues.

After completing each stage, report:

- Completed functionality.
- Files created.
- Files modified.
- Database migrations.
- APIs added or updated.
- Screens completed.
- Tests executed and results.
- Outstanding issues.
- Next development stage.

**Do not implement attendance calculation, leave balance calculation, payroll, full recruitment, or performance management during Phase 2.**

## Expected final outcome

A fully integrated Employee Self-Service, Onboarding, Documents, HR Letters, HR Requests, and HR Dashboard module.

Employees should be able to access their own information, complete onboarding, upload documents, request permitted updates, download authorized letters, and track HR requests.

HR should be able to manage joining processes, verify documents, generate letters, monitor pending activities, and manage employee requests.

The implementation must reuse Phase 0 and Phase 1 systems, maintain strict tenant isolation, and provide a stable foundation for **Phase 3 – Attendance, Shift & Leave Management**.
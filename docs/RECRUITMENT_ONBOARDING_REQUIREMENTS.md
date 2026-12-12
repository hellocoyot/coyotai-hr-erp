# HR MANAGEMENT ERP
## NEXT DEVELOPMENT MILESTONE – COMPLETE RECRUITMENT TO ONBOARDING
### Stage 1: Offer Management & HR Letters
### Stage 2: Candidate-to-Employee Conversion
### Stage 3: Onboarding Integration
### Stage 4: End-to-End Verification

**Project:** Multi-Tenant HR Management ERP  
**Current Status:** Stage 0 Recruitment Stabilization completed  
**Backend:** Java Spring Boot  
**Frontend:** React + TypeScript  
**Database:** PostgreSQL  
**Authentication:** Keycloak  
**Deployment:** Shared SaaS + Dedicated Client Environments  
**Initial Market:** India, expansion-ready

---

# 1. YOUR ROLE

Act as a Senior HRMS Solution Architect, Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, Security Engineer, UI/UX Designer and QA Engineer.

Your responsibility is to complete the recruitment-to-employee onboarding journey in our existing HR ERP.

Do not create a new project.

Do not rewrite completed recruitment modules.

Do not recreate existing employee registration or onboarding modules.

Extend and integrate the functionality already developed.

## Current tested baseline

The previous development stage verified:

- Manpower creation and approval.
- Job opening management.
- Versioned recruitment pipelines.
- Candidate management.
- Resume storage.
- Candidate applications.
- Interview scheduling and rescheduling.
- Interviewer scorecards.
- Candidate assessments.
- Selection approvals.
- Vacancy reservations.
- Email previews and dispatch safeguards.

171 backend tests passed.

Frontend build passed.

Application is running locally.

Email sending remains disabled.

Before development, verify that this remains the current codebase baseline.

Preserve all working functionality.

---

# 2. OBJECTIVE

Build one complete, secure and reusable hiring workflow:

Approved Candidate Selection

→ Prepare Offer

→ Approve Offer

→ Generate Offer Letter

→ Release Offer

→ Record Candidate Response

→ Confirm Joining

→ Convert Candidate to Employee

→ Start Employee Onboarding

→ Track Joining and Onboarding Progress

The process must work for multiple tenants and different organization types.

Example organizations:

- IT companies.
- Educational institutions.
- Retail companies.
- Hospitals.
- Professional service companies.

Do not hardcode industry-specific recruitment rules.

Use tenant configuration, organization masters, existing permissions, approval definitions and versioned document templates.

---

# 3. NON-NEGOTIABLE DEVELOPMENT RULES

1. Inspect actual backend/frontend/database implementation before editing.
2. Reuse existing tenant isolation.
3. Reuse existing Keycloak users and memberships.
4. Reuse existing branch/legal-entity permissions.
5. Reuse candidate and recruitment application entities.
6. Reuse approved candidate selections.
7. Reuse existing vacancy reservation services.
8. Reuse the versioned approval workflow engine.
9. Reuse document storage and PDF infrastructure.
10. Reuse notification templates, dispatch history and email outbox infrastructure.
11. Reuse Phase 1 Employee Registration.
12. Reuse Phase 2 Onboarding.
13. Reuse Phase 4 Salary Assignment.
14. Preserve candidate and employment histories.
15. Do not duplicate employees on retry.
16. Do not automatically create application users unless the user-invitation policy explicitly requires it.
17. Do not expose compensation to unauthorized roles.
18. Do not send real emails while SMTP delivery is disabled.
19. Do not mark an offer delivered because its PDF was generated.
20. Do not mark a candidate as joined just because an offer was accepted.

Do not add unrelated HR features during this milestone.

---

# 4. FIRST TASK – ANALYZE THE EXISTING SYSTEM

Before coding, inspect:

## Recruitment

- Candidate selection entities.
- Selection approval flow.
- Vacancy reservation and capacity rules.
- Recruitment pipeline state transitions.
- Candidate application data and history.
- Existing candidate documents.
- Recruitment permissions.

## Shared services

- Workflow definitions and approval task execution.
- Document storage.
- PDF generation.
- Template rendering, if any.
- Email templates and dispatch history.
- Notifications.
- Audit services.
- Tenant isolation.

## Employee Management

- Employee registration.
- Draft registration.
- Employee code generation.
- Employee validation.
- Employment assignments.
- Employee history.
- User account linking.

## Onboarding

- Versioned onboarding templates.
- Employee onboarding assignments.
- Onboarding task generation.
- Onboarding progress.
- Employee invitations and access.

## Payroll

- Salary structure assignment.
- Salary approval.
- Effective-dated salary assignment.
- Compensation permissions.

Produce a short integration analysis that identifies existing services, missing features, required migrations and risks.

Then proceed with the implementation stages below.

---

# 5. STAGE 1A – REUSABLE HR LETTER TEMPLATE MANAGEMENT

## Objective

Build a reusable HR letter template system.

The initial functional use case is Offer Letter generation.

The architecture must later support other HR letters without duplicating the template engine.

## Supported future letter categories

- OFFER_LETTER.
- APPOINTMENT_LETTER.
- JOINING_LETTER.
- WELCOME_LETTER.
- CONFIRMATION_LETTER.
- PROMOTION_LETTER.
- TRANSFER_LETTER.
- SALARY_REVISION_LETTER.
- EXPERIENCE_CERTIFICATE.
- RELIEVING_LETTER.
- GENERAL_HR_LETTER.

Do not implement the business workflows for these future letters during this milestone.

Only implement generic template capability and working Offer Letter integration.

## 5.1 HR Letter Template List

Suggested navigation:

HR Operations → Letter Templates

Columns:

- Template Name.
- Template Code.
- Letter Type.
- Legal Entity.
- Language.
- Version.
- Status.
- Last Updated.
- Actions.

Actions:

- Add.
- Edit Draft.
- Preview.
- Duplicate.
- Publish.
- Archive.
- View Version History.

## 5.2 Create/Edit Template

Use a simple, organized screen.

### General Details

- Template Name.
- Template Code.
- Letter Type.
- Description.
- Applicable Tenant.
- Legal Entity.
- Language.
- Effective Date.
- Status.

### Document Appearance

- Company Logo.
- Letterhead.
- Header.
- Footer.
- Document Title.
- Body Content.
- Signature Section.

### Template Variables

Support approved variables such as:

- candidate.fullName
- candidate.applicationCode
- job.title
- job.department
- job.branch
- company.legalName
- company.address
- offer.designation
- offer.joiningDate
- offer.issueDate
- offer.expiryDate
- offer.compensationSummary
- signatory.name
- signatory.designation

Only expose variables authorized for the selected letter type and viewer.

Do not permit arbitrary database queries or arbitrary script execution from templates.

## 5.3 Template Editor

Provide:

- Editable document body.
- Formatting controls.
- Variable insertion.
- Template preview.
- Draft saving.
- Publish action.
- Version history.

Prefer an existing safe rich-text editor if one is available.

Do not create a complex document editing framework unnecessarily.

## 5.4 Template Versioning

Statuses:

- DRAFT.
- PUBLISHED.
- ARCHIVED.

Rules:

- Published versions are immutable.
- Editing a published template creates a new draft version.
- Generated letters reference the exact published version.
- Old generated letters remain unchanged.
- Only authorized users can publish templates.

## 5.5 PDF Generation

Use the existing document/PDF infrastructure where possible.

Requirements:

- Consistent A4 formatting.
- Company branding.
- Correct line wrapping.
- Controlled page breaks.
- Header and footer support.
- Signature placement.
- Appropriate Unicode font support.
- Secure document storage.
- Download and preview authorization.

Do not allow generated PDF documents to be publicly accessible.

## Completion Criteria

HR can create a template, insert permitted variables, preview with authorized data, publish a version and generate a reproducible PDF.

---

# 6. STAGE 1B – COMPLETE OFFER MANAGEMENT

## Objective

Create offers only for candidates who meet the configured selection conditions.

## 6.1 Offer List Screen

Suggested navigation:

Recruitment → Offers

Columns:

- Offer Number.
- Candidate.
- Job Opening.
- Designation.
- Legal Entity.
- Expected Joining Date.
- Offer Status.
- Approval Status.
- Released Date.
- Response Date.
- Actions.

Filters:

- Candidate.
- Job Opening.
- Branch.
- Legal Entity.
- Offer Status.
- Approval Status.
- Date Range.

Top action:

Create Offer.

The action must be shown only for authorized users.

## 6.2 Create Offer Wizard

Use a compact multi-step wizard.

### Step 1 – Candidate & Position

Select an approved candidate selection.

Autofill:

- Candidate.
- Job Opening.
- Designation.
- Legal Entity.
- Branch.
- Department.
- Employment Type.
- Approved Selection Reference.

Prevent selecting ineligible candidates.

### Step 2 – Employment Terms

Fields:

- Proposed Joining Date.
- Employment Type.
- Probation Period, when applicable.
- Work Location.
- Reporting Manager, if known.
- Working Arrangement.
- Other Configured Terms.

Use existing organization and employment masters.

### Step 3 – Compensation

Fields:

- Proposed Salary.
- Applicable Salary Structure.
- Currency.
- Compensation Basis.
- Allowances and applicable pay components.
- Remarks.

Use existing Phase 4 salary structures.

Confidential compensation must be restricted by permissions.

Do not expose salary details in ordinary candidate list responses.

### Step 4 – Letter Template

Select:

- Published Offer Letter Template.
- Authorized Signatory.
- Offer Issue Date.
- Offer Validity Date.

Display preview.

### Step 5 – Review & Submit

Show:

- Candidate information.
- Position.
- Employment terms.
- Compensation.
- Offer validity.
- Approval route.
- Document preview.

Actions:

- Save Draft.
- Submit for Approval.
- Cancel.

## 6.3 Offer Approval

Reuse the existing approval engine.

Possible route:

Recruiter → HR Manager → Finance/Management.

The actual route must come from tenant configuration.

Rules:

- Draft creation does not imply approval.
- Approval must be independent.
- Compensation changes after submission require a controlled revision/reapproval.
- Only users with proper permissions may approve.
- Prevent the request creator from approving their own offer when separation of duties requires independence.

## 6.4 Offer Lifecycle

Support:

DRAFT
→ PENDING_APPROVAL
→ APPROVED
→ RELEASED
→ ACCEPTED / DECLINED / EXPIRED

Also support appropriate rejection and withdrawal transitions.

Treat approval rejection separately from candidate offer decline.

Maintain:

- Offer status history.
- Approval history.
- Document version.
- Compensation snapshot.
- Actor.
- Timestamp.
- Reason.

## 6.5 Offer Release

After approval:

1. Validate the approved offer version.
2. Confirm the selected published letter template.
3. Generate the final offer PDF.
4. Store the document.
5. Record the intended release channel.
6. Create communication record.
7. Release through an enabled, verified channel.

If email is disabled:

- Do not send SMTP email.
- Do not mark email as delivered.
- Allow authorized PDF download.
- Allow authorized manual delivery recording with evidence.
- Preserve delivery status accurately.

Possible delivery states:

- NOT_RELEASED.
- READY_TO_RELEASE.
- RELEASED.
- DELIVERY_PENDING.
- DELIVERY_CONFIRMED.
- DELIVERY_FAILED.
- DELIVERY_UNCERTAIN.

Keep delivery status separate from offer acceptance status.

## 6.6 Candidate Response

Support:

- ACCEPTED.
- DECLINED.
- EXPIRED.
- NO_RESPONSE.

Candidate responses must be recorded through an authorized mechanism.

For an initial HR-recorded response, capture:

- Response.
- Response Date.
- Recorded By.
- Response Source.
- Evidence/Reference.
- Remarks.

If implementing a public candidate acceptance link:

- Use a short-lived, unguessable token.
- Store token hashes.
- Bind the token to the correct offer and version.
- Validate expiry.
- Prevent replay.
- Do not expose candidate compensation through an insecure public endpoint.

Do not implement a publicly accessible response workflow unless it is secured and tested.

## 6.7 Offer Revision

Support:

- Revised compensation.
- Revised joining date.
- Revised terms.
- New offer version.
- Reapproval when required.
- Previous version history.

Do not overwrite an issued offer.

## 6.8 Vacancy Reservation Integration

Reuse existing selection vacancy reservation logic.

Do not reserve another vacancy automatically when creating an offer for the same selection.

Define the correct capacity transition for:

- Selected candidate.
- Approved offer.
- Released offer.
- Accepted offer.
- Candidate decline.
- Offer expiry.
- Candidate conversion.
- Employee joining.

Prevent:

- Double reservation.
- Double capacity consumption.
- Premature capacity release.
- Over-hiring.
- Race conditions between concurrent offer processing.

Document the capacity state machine and transactional rules.

## Stage 1 Acceptance

An approved candidate can receive an approved, versioned offer PDF; the release and response are correctly recorded; compensation remains confidential; and vacancy capacity remains consistent.

---

# 7. STAGE 2 – CANDIDATE-TO-EMPLOYEE CONVERSION

## Objective

Convert an accepted candidate into an employee using existing Phase 1 functionality.

Do not create a duplicate employee management system.

## 7.1 Conversion Eligibility

Before conversion, validate:

- Candidate selection approved.
- Appropriate offer accepted.
- Joining confirmation authorized.
- Correct tenant and legal entity.
- No existing completed conversion.
- No duplicate employee identity.
- Approved position/capacity still valid.
- Required employment information available.

Offer acceptance and joining confirmation must remain separate business events.

## 7.2 Candidate Conversion Screen

From Candidate Profile:

Action: Convert to Employee.

Show a review interface with prefilled fields.

### Candidate Information

- First Name.
- Last Name.
- Email.
- Mobile.
- Address, if available.
- Qualification.
- Existing Candidate Documents.

### Employment Information

- Legal Entity.
- Branch.
- Department.
- Designation.
- Employment Type.
- Work Location.
- Joining Date.
- Reporting Manager.
- Probation Details.

### Salary

- Approved Salary Structure.
- Approved Compensation.
- Effective Date.

### User Access

- Link Existing User.
- Send Employee Invitation.
- Create Employee Without Login.

Follow existing Keycloak membership and invitation capabilities.

## 7.3 Conversion Logic

After HR confirmation:

1. Validate candidate application and accepted offer.
2. Resolve existing employee duplicate matches.
3. Reserve a unique employee code using existing logic.
4. Create employee through the existing employee service.
5. Create required employment and assignment records.
6. Link candidate application and employee.
7. Reference the accepted offer.
8. Create or initiate salary assignment through the existing Phase 4 approval mechanism.
9. Record joining/conversion history.
10. Update recruitment capacity state consistently.
11. Record audit events.
12. Make onboarding initiation available.

## Important Transaction Rules

- Reuse existing employee creation transaction boundaries.
- Use database uniqueness and idempotency protections.
- A retry must return the existing valid conversion rather than create another employee.
- Handle failures after employee creation without duplicating conversion.
- If onboarding is initiated asynchronously, use a reliable event/outbox pattern or an equivalent retry-safe mechanism.
- Preserve accurate recruitment and employment statuses if downstream steps fail.

Do not silently bypass salary assignment approvals.

## 7.4 Duplicate Detection

Check applicable:

- Existing candidate conversion links.
- Employee identifier.
- Authorized email matches.
- Authorized mobile matches.
- Other configured duplicate indicators.

Name or email similarity alone must not automatically merge employee records.

If an existing employee is found, provide an authorized review/reconciliation process.

## 7.5 Conversion History

Store:

- Candidate.
- Candidate Application.
- Accepted Offer.
- Employee.
- Joining Date.
- Converted By.
- Converted At.
- Conversion Status.
- Failure/Retry Details when applicable.

## Stage 2 Acceptance

A candidate with an accepted offer can be converted exactly once, with an accurate employment assignment and preserved recruitment history.

---

# 8. STAGE 3 – RECRUITMENT-TO-ONBOARDING INTEGRATION

## Objective

Reuse existing Phase 2 onboarding functionality after employee creation.

## 8.1 Onboarding Initiation

Allow either:

- Automatic initiation according to tenant configuration.
- HR-controlled manual initiation.

Do not hardcode one behavior for all tenants.

## 8.2 Onboarding Template Selection

Resolve a suitable onboarding template using configured:

- Tenant.
- Legal Entity.
- Branch.
- Department.
- Employment Type.
- Employee Category.

Allow authorized HR selection if multiple templates are applicable.

If no valid template exists, display an actionable warning rather than silently create an incomplete onboarding instance.

## 8.3 Start Onboarding

Use the existing Phase 2 service.

Create or reuse:

- Employee Onboarding Instance.
- Template Version Reference.
- Assigned HR.
- Onboarding Task Instances.
- Due Dates.
- Mandatory Requirements.
- Employee Acknowledgements.
- Notifications.

Do not create a separate recruitment onboarding table or engine.

## 8.4 Integration Status

Show:

- Employee Created.
- Onboarding Not Started.
- Onboarding In Progress.
- Onboarding Completed.
- Onboarding Blocked / Failed.

These integration states must be derived from actual data, not copied blindly into multiple unrelated tables.

## 8.5 Navigation

Candidate Profile:

- View Accepted Offer.
- View Linked Employee.
- View Onboarding.

Employee Profile:

- Recruitment Source.
- Originating Application.
- Accepted Offer Reference.
- Onboarding Status.

Onboarding Screen:

- Employee Details.
- Assigned Template.
- Task Completion.
- Required Documents.
- Acknowledgements.
- HR Verification.

## 8.6 Notifications

Trigger relevant:

- HR onboarding assignment notification.
- Employee welcome/invitation.
- Required document reminder.
- Onboarding task assignment.
- Pending verification alert.

Use existing notification infrastructure.

Respect email-disabled configuration.

## Stage 3 Acceptance

A converted employee enters the correct versioned onboarding process, tasks appear for the correct users, and recruitment-to-onboarding references work in both directions.

---

# 9. FRONTEND SCREENS REQUIRED

Build or extend the following screens.

## HR Letters

- Letter Template List.
- Template Create/Edit.
- Template Preview.
- Template Version History.
- Published Template View.

## Offers

- Offer Directory.
- Create Offer Wizard.
- Offer Detail.
- Offer Approval History.
- Offer Letter Preview.
- Offer Release.
- Candidate Response.
- Offer Revision History.

## Candidate Conversion

- Conversion Eligibility.
- Candidate-to-Employee Wizard.
- Duplicate Employee Review.
- Conversion Confirmation.
- Conversion Result/History.

## Onboarding Integration

- Recruitment Joining Overview.
- Linked Employee Details.
- Onboarding Template Selection.
- Onboarding Progress.

## UX Requirements

- Reuse existing React components.
- Use consistent forms and dialogs.
- Avoid duplicate menus.
- Show contextual actions on Candidate Profile.
- Use backend-driven selectors.
- Display clear status labels.
- Preserve navigation state.
- Use real API data.
- Show permission restrictions.
- Show validation errors.
- Keep forms compact.
- Support desktop and mobile layouts.

Avoid displaying irrelevant salary fields to ordinary recruiters.

---

# 10. DATABASE DESIGN

Inspect current database tables first.

Do not create duplicate entities.

Potential new entities:

## Document Templates

- hr_letter_templates.
- hr_letter_template_versions.
- generated_hr_letters.

## Offers

- job_offers.
- job_offer_versions.
- offer_approval_references.
- offer_releases.
- offer_responses.
- offer_status_history.

## Conversion

- candidate_employee_links.
- candidate_conversion_attempts.
- recruitment_joining_confirmations.

These are conceptual entities.

Use existing actual table names and models where appropriate.

Do not create a table for every possible status if existing audited history provides the required data.

## Database Requirements

- Tenant-aware foreign keys.
- UUID identifiers.
- Appropriate uniqueness constraints.
- Immutable published template versions.
- Immutable issued offer versions.
- Secure compensation snapshots.
- Idempotency keys for conversion.
- Transactionally consistent vacancy capacity.
- Audit history.
- Effective-dated employee creation.
- Flyway migrations.
- No cross-tenant references.

---

# 11. BACKEND API PLANNING

Follow the existing application's REST API conventions.

Suggested API groups:

## Letter Templates

- GET /hr-letter-templates
- POST /hr-letter-templates
- GET /hr-letter-templates/{id}
- PATCH /hr-letter-templates/{id}
- POST /hr-letter-templates/{id}/publish
- POST /hr-letter-templates/{id}/preview
- GET /hr-letter-templates/{id}/versions

## Offers

- GET /job-offers
- POST /job-offers
- GET /job-offers/{id}
- PATCH /job-offers/{id}
- POST /job-offers/{id}/submit
- POST /job-offers/{id}/release
- POST /job-offers/{id}/responses
- POST /job-offers/{id}/revisions
- GET /job-offers/{id}/history
- GET /job-offers/{id}/document

## Conversion

- GET /candidate-applications/{id}/conversion-eligibility
- POST /candidate-applications/{id}/joining-confirmation
- POST /candidate-applications/{id}/convert-to-employee
- GET /candidate-applications/{id}/conversion

## Onboarding Integration

- POST /employees/{id}/onboarding/start
- GET /employees/{id}/onboarding
- GET /candidate-applications/{id}/linked-employee

These are proposed API contracts.

Prefer extending existing APIs when equivalent functionality already exists.

Reuse the current workflow APIs for approval actions.

Do not introduce duplicate approval routes.

---

# 12. ROLES & PERMISSIONS

Extend the existing permission catalog only when required.

## Letter Templates

- hr.letter.template.view
- hr.letter.template.create
- hr.letter.template.update
- hr.letter.template.publish
- hr.letter.generate

## Offers

- recruitment.offer.view
- recruitment.offer.create
- recruitment.offer.update
- recruitment.offer.submit
- recruitment.offer.approve
- recruitment.offer.release
- recruitment.offer.record_response
- recruitment.offer.view_compensation

## Conversion

- recruitment.conversion.view
- recruitment.conversion.execute
- recruitment.joining.confirm

## Onboarding

Reuse existing onboarding permissions.

Do not duplicate existing role names or permission codes.

## Security

- Validate tenant ownership.
- Validate authorized legal entity and branch.
- Protect compensation fields.
- Restrict offer approval.
- Restrict offer release.
- Restrict employee conversion.
- Prevent unauthorized candidate response actions.
- Restrict employee linking.
- Audit all sensitive operations.
- Prevent cross-tenant document access.

A platform administrator should not automatically gain unrestricted access to tenant candidate compensation or employee data.

---

# 13. DEVELOPMENT EXECUTION ORDER

Implement in small, verifiable stages.

## Stage 1 – Source Code Audit

Inspect recruitment, workflows, documents, payroll, employees and onboarding.

Verify existing tests.

Document integration points and planned changes.

## Stage 2 – Letter Template Foundation

Implement:

- Template list.
- Template editor.
- Variable catalog.
- Template versioning.
- Preview.
- PDF generation.
- Secure storage.

Test before moving forward.

## Stage 3 – Offer Backend

Implement:

- Offer entities.
- Offer status transitions.
- Draft creation.
- Selection eligibility.
- Approval integration.
- Compensation security.
- Template selection.
- Final PDF generation.
- Vacancy capacity integration.

## Stage 4 – Offer Frontend

Implement:

- Offer Directory.
- Create Offer Wizard.
- Offer Detail.
- Review.
- Approval.
- PDF Preview.
- Release.
- Response Tracking.

## Stage 5 – Offer Acceptance Tests

Verify:

- Approved selection required.
- Offer approval independent.
- Invalid state transitions rejected.
- Released version immutable.
- No duplicate vacancy reservations.
- Correct offer PDF.
- Restricted compensation.
- Email disabled behavior.
- Correct tenant isolation.

## Stage 6 – Candidate Conversion

Implement:

- Conversion eligibility.
- Joining confirmation.
- Employee registration reuse.
- Salary assignment integration.
- Candidate-to-employee linking.
- Idempotent conversion.
- History.

## Stage 7 – Onboarding Integration

Implement:

- Onboarding template resolution.
- Automatic/manual start.
- Task creation.
- Employee invitation.
- Onboarding status.
- Navigation integration.
- Notifications.

## Stage 8 – End-to-End Verification

Execute:

Approved Selection → Offer → Approval → Release → Acceptance → Joining Confirmation → Employee Conversion → Onboarding.

Run backend, frontend, security, database and browser tests.

Fix defects.

---

# 14. CRITICAL ACCEPTANCE TESTS

## Offer Management

1. Unapproved selection cannot create a releasable offer.
2. Offer respects approved vacancy reservation.
3. Offer approval is independent.
4. Unauthorized recruiter cannot approve restricted compensation.
5. Offer PDF uses correct legal entity and template version.
6. Published templates cannot be silently modified.
7. Draft offer can be edited.
8. Released offer cannot be overwritten.
9. Offer revision preserves history.
10. Offer expiry is processed correctly.
11. Candidate acceptance is recorded once.
12. Candidate decline triggers correct vacancy handling.
13. Email-disabled mode does not falsely report delivery.
14. Offer release retries do not generate duplicate side effects.

## Candidate Conversion

15. Accepted offer required.
16. Joining confirmation required.
17. Duplicate employee detection works.
18. Conversion creates employee once.
19. Employee code is unique.
20. Legal entity and branch references are valid.
21. Candidate history is preserved.
22. Salary assignment uses existing approval behavior.
23. Conversion retry is safe.
24. Failed downstream integration can be recovered.

## Onboarding

25. Correct template selected.
26. Correct template version used.
27. Onboarding starts once.
28. HR tasks assigned correctly.
29. Employee invitation respects access policy.
30. Existing onboarding rules still work.
31. Candidate-to-employee-to-onboarding navigation works.

## Security & Regression

32. Tenant A cannot access Tenant B offer.
33. Branch scope is enforced.
34. Candidate salary information remains restricted.
35. Offer document downloads are authorized.
36. Unauthorized users cannot convert candidates.
37. Existing 171 backend tests remain passing.
38. Frontend build succeeds.
39. Relevant browser flows pass.
40. Shared SaaS/dedicated deployment assumptions remain valid.

Add tests for concurrency, transaction rollback, access boundaries and any additional identified failure modes.

---

# 15. STAGE COMPLETION REPORT

After every stage report:

- Stage name.
- Completed functions.
- Backend files.
- Frontend files.
- Database migrations.
- APIs created/modified.
- Tests executed.
- Passed tests.
- Failed or blocked tests.
- Browser verification.
- Tenant isolation verification.
- Remaining work.
- Next stage.

Use these feature statuses:

- NOT_STARTED.
- IN_PROGRESS.
- IMPLEMENTED_NOT_VERIFIED.
- COMPLETED_AND_TESTED.
- BLOCKED.

Do not claim production readiness based only on local builds.

---

# 16. FINAL ACCEPTANCE CHECKLIST

- [ ] Reusable HR letter template list.
- [ ] Template editor and preview.
- [ ] Template versioning.
- [ ] PDF generation.
- [ ] Offer Directory.
- [ ] Create Offer.
- [ ] Offer approval.
- [ ] Confidential compensation.
- [ ] Offer PDF preview.
- [ ] Offer release.
- [ ] Offer response tracking.
- [ ] Offer revision and expiry.
- [ ] Vacancy reservation consistency.
- [ ] Conversion eligibility.
- [ ] Joining confirmation.
- [ ] Candidate-to-employee conversion.
- [ ] Duplicate employee prevention.
- [ ] Employee salary assignment integration.
- [ ] Candidate-to-employee history.
- [ ] Onboarding template resolution.
- [ ] Onboarding task generation.
- [ ] Employee invitation integration.
- [ ] Onboarding progress.
- [ ] End-to-end hiring browser test.
- [ ] Tenant isolation tests.
- [ ] Permission tests.
- [ ] Regression tests.
- [ ] Deployment readiness review.

---

# 17. FINAL INSTRUCTION

Begin by inspecting the current implementation.

Do not restart Recruitment or Employee Management.

Complete the next hiring milestone in this order:

1. HR Letter Template Foundation.
2. Offer Management.
3. Offer Approval and Release.
4. Candidate Response Tracking.
5. Candidate-to-Employee Conversion.
6. Recruitment-to-Onboarding Integration.
7. End-to-End Testing and Verification.

Preserve all existing Phase 0–5 functionality.

Do not develop probation, promotion, transfer, asset, resignation, exit, advanced payroll, or Phase 6 performance modules during this milestone.

Those will be handled in later workstreams.

**Expected Result:** A working and tested recruitment-to-onboarding journey that uses the existing ERP foundation, maintains accurate vacancy capacity, protects confidential data, and prevents duplicate employees or onboarding records.
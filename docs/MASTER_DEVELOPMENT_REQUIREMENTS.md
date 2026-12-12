# HR MANAGEMENT ERP
## MASTER DEVELOPMENT PROMPT – COMPLETE ALL REMAINING MODULES
### Existing Implementation Completion + Phase 6, 7 & 8 Roadmap

**Project:** Multi-Tenant HR Management ERP  
**Existing Stack:** Java Spring Boot + React + TypeScript + PostgreSQL + Keycloak  
**Deployment:** Shared SaaS + Dedicated Client Deployments  
**Market:** India first, international expansion-ready  
**Development Strategy:** Continue existing implementation, complete pending workflows, preserve existing functionality.

---

# 1. YOUR ROLE

Act as a Senior HRMS Product Architect, Senior Java Spring Boot Developer, React/TypeScript Developer, PostgreSQL Database Architect, Security Engineer, QA Automation Engineer and Enterprise UI/UX Designer.

You are working inside an existing, partially completed HR ERP application.

Your task is to analyze the existing implementation, finish the missing functionality, integrate all affected modules, and prepare the product for subsequent development phases.

**Do not start a new project. Do not rebuild completed modules.**

Follow a modular, incremental, test-driven implementation approach.

The ERP must support multiple independent tenants with configurable business rules, permissions, approval workflows, modules and organization structures.

---

# 2. EXISTING IMPLEMENTATION – PRESERVE AND REUSE

The following functionality has already been reported as developed.

Treat this as the implementation baseline, but verify the actual code and tests before relying on each capability.

## Phase 0 – Multi-Tenant Platform

- Organization workspaces.
- Tenant switching.
- Keycloak authentication.
- Existing-user memberships.
- Permission checks.
- Tenant/branch/legal-entity access control.
- Database tenant isolation.
- Audit records.
- Docker deployment configuration.

## Phase 1 – Employee Management

- Legal entities.
- Branches.
- Departments.
- Designations.
- Job grades.
- Work locations.
- Employment classifications.
- Employee registration and drafts.
- Employee directory.
- Public/private employee profiles.
- Employment assignments.
- Reporting manager validation.
- Basic probation/confirmation fields.
- Employee status history.
- Existing-user linking.

## Phase 2 – ESS & Onboarding

- Employee portal.
- My Profile.
- Permitted contact updates.
- In-app notifications.
- Versioned onboarding templates.
- Assigned onboarding tasks.
- Due dates, acknowledgements and verification.
- Onboarding history.
- HR/employee onboarding views.

## Phase 3 – Attendance & Leave

- Work calendars.
- Holiday calendars.
- Versioned shift and attendance policies.
- Employee shift scheduling.
- Attendance punches.
- Multi-interval attendance calculation.
- Missing-punch correction workflows.
- Attendance period finalization/reopening.
- Time reports and CSV exports.
- Leave configuration and enrollment.
- Leave opening balances and accrual.
- Leave ledger.
- Leave applications and approvals.
- Leave withdrawal and full cancellation.
- Leave balance reservations, consumption and refunds.
- Overtime approval.
- Compensatory leave credits.

## Phase 4 – Payroll Core

- Payroll groups.
- Monthly payroll periods.
- Salary components.
- Salary structures.
- Decimal formulas.
- Calculation previews.
- Independently approved salary assignments.
- Attendance and leave payroll integration.
- Manual payroll inputs.
- Payroll calculation and review.
- Payroll approvals and finalization.
- Immutable source and calculation snapshots.
- My Salary.
- Private payslip PDF generation APIs.
- Payslip release/download APIs.

Payslip user interface remains pending.

Salary revisions, arrears, loans, payment batches and full-and-final settlement are not yet implemented according to the current inventory.

## Phase 5 – Recruitment & Selection

- Recruitment sources.
- Hiring reasons.
- Versioned recruitment pipelines.
- Pipeline cloning and activation.
- Manpower drafts, approvals, withdrawal, cancellation and closure safeguards.
- Approved hiring capacity.
- Job opening administration.
- Candidate registration.
- Duplicate detection.
- Confidential salary expectations.
- Multiple applications.
- Recruitment pipeline board.
- Stage transitions and history.
- Private PDF resume versions.
- Application attachments.
- Candidate merging.
- Candidate notes.
- Application withdrawal.
- Recruitment dashboard.
- Interview scheduling and time zones.
- Interview conflict detection and rescheduling.
- Interview attendance/status actions.
- Configurable scorecards.
- Private interviewer feedback.
- Panel completion gates.
- Assessment templates.
- Evaluator assignments.
- Assessment results and preserved retests.
- Selection recommendations.
- Independent selection approvals.
- Vacancy reservations.
- Restricted proposed compensation.
- Selection history.

## Shared Services

- Versioned sequential approvals.
- Independent approval decisions.
- Approval inbox.
- Approval action history.
- In-app notifications.
- Private document storage.
- Validated candidate PDF uploads.
- Email templates.
- Message snapshots.
- Dispatch history.
- Failure tracking.
- SMTP acceptance and uncertain-send handling.

The latest interview email invitation verification was interrupted.

Do not enable production email delivery until the relevant configuration and verification are successful.

---

# 3. STRICT DEVELOPMENT REQUIREMENTS

1. Inspect the real source code before modifying it.
2. Reuse the existing application architecture.
3. Use existing Keycloak authentication.
4. Reuse tenant and organization authorization.
5. Reuse approval workflows instead of implementing alternative approval engines.
6. Reuse employee assignments and employment history.
7. Reuse Phase 2 onboarding.
8. Reuse existing document and notification infrastructure.
9. Reuse Phase 3 attendance and leave results.
10. Reuse the Phase 4 payroll engine.
11. Maintain consistent React UI/UX.
12. Use existing Flyway database conventions.
13. Never edit previously applied migrations.
14. Do not hardcode client-specific business rules.
15. Preserve effective-dated historical records.
16. Maintain financial accuracy and salary confidentiality.
17. Do not expose sensitive candidate or employee data.
18. Avoid duplicate APIs, services and entities.
19. Use actual backend data in every production screen.
20. Add and execute relevant tests before marking features complete.

When existing code conflicts with the proposed architecture, inspect dependencies and prefer a minimal, maintainable change.

Do not silently replace working APIs or schemas.

---

# 4. FIRST TASK – ACTUAL CODEBASE AUDIT

Before new development, produce a feature gap analysis.

Inspect:

- Backend modules.
- Frontend modules.
- Database entities.
- Flyway migrations.
- Keycloak roles and mappings.
- Approval engine.
- Notifications.
- Documents.
- Employee lifecycle records.
- Payroll services.
- Recruitment workflows.
- Existing automated tests.
- Browser acceptance tests.
- Deployment configuration.

For every pending feature, report:

| Field | Required information |
|---|---|
| Feature | Business feature name |
| Current status | Complete / Partial / Missing / Blocked |
| Existing code | Controllers, services, components and entities |
| Missing functionality | Precise gaps |
| Dependencies | Other modules/services |
| Planned changes | Backend, frontend, database, configuration |
| Risks | Security, data integrity, history, payroll |
| Tests | Existing and required tests |
| Acceptance criteria | What proves completion |

Verify whether any functionality described as pending is already partially implemented.

Do not recreate it if it exists.

Create a prioritized implementation backlog.

Then begin the workstreams below in order.

---

# 5. WORKSTREAM R0 – RELEASE & INTEGRATION STABILIZATION

Before significant new development, stabilize the recently implemented Recruitment and Selection modules.

## Required tasks

### R0.1 Build and test verification

- Execute available backend tests.
- Execute frontend builds and tests.
- Validate database migrations.
- Verify existing core APIs.
- Record failures.
- Fix regression defects.

### R0.2 Recruitment browser acceptance

Verify actual browser flows:

- Create and approve requisition.
- Create job opening.
- Configure recruitment pipeline.
- Register candidate.
- Attach resume.
- Create candidate application.
- Move candidate through pipeline.
- Schedule interview.
- Reschedule interview.
- Submit scorecard.
- Complete panel evaluation.
- Assign assessment.
- Record assessment result.
- Submit selection recommendation.
- Approve selection.
- Validate vacancy reservation.

### R0.3 Interview invitation notifications

- Inspect interrupted verification.
- Complete notification integration tests.
- Verify email rendering.
- Verify correct recipients.
- Verify dispatch history.
- Verify SMTP failure handling.
- Prevent duplicate candidate emails from retries.
- Verify uncertain-send reconciliation behavior.

Production email must remain disabled until appropriate configuration, authorization, and verification are complete.

### R0.4 Security

Verify:

- Tenant isolation.
- Candidate record security.
- Resume document authorization.
- Interviewer feedback privacy.
- Selection compensation privacy.
- Recruitment permission scopes.
- Branch/legal-entity restrictions.

**Exit criteria:** Recently implemented recruitment features are deployed in a controlled test environment and pass their agreed browser, API, database and security tests.

---

# 6. WORKSTREAM R1 – COMPLETE RECRUITMENT & HIRING

Existing recruitment functionality already covers candidate selection.

Implement the missing steps after selection.

## R1.1 Offer Management

Develop:

- Offer template configuration.
- Draft offer creation.
- Proposed compensation.
- Expected joining date.
- Offer validity.
- Offer approval.
- Offer PDF preview.
- Offer PDF generation.
- Offer release.
- Candidate response tracking.
- Offer expiry.
- Offer withdrawal.
- Offer revision and version history.

### Offer statuses

- DRAFT.
- PENDING_APPROVAL.
- APPROVED.
- RELEASED.
- ACCEPTED.
- DECLINED.
- EXPIRED.
- WITHDRAWN.

### Critical rules

- Reuse existing selection approvals.
- Preserve confidential compensation.
- Validate selection and approved vacancy capacity.
- Prevent releasing an unapproved offer.
- Preserve released offer versions.
- Do not overwrite issued documents.
- Prevent duplicate acceptance processing.
- Ensure authorized candidate responses.
- Maintain offer history and audit records.

## R1.2 HR Letter & Template Foundation

The current inventory does not confirm a complete HR letter generation module.

Inspect existing document template and PDF services.

Reuse them where possible.

Implement the missing common foundation for:

- Offer letters.
- Appointment letters.
- Joining letters.
- Confirmation letters.
- Promotion letters.
- Transfer letters.
- Resignation acceptance letters.
- Relieving letters.
- Experience certificates.

### Template requirements

- Tenant-specific templates.
- Legal-entity branding.
- Approved variables.
- Draft/published versions.
- Authorized signatory.
- Preview.
- PDF generation.
- Immutable issued copy.
- Controlled employee/candidate visibility.

Never allow tenant template content to execute arbitrary code or access unauthorized employee fields.

## R1.3 Candidate-to-Employee Conversion

Implement an end-to-end conversion process.

### Workflow

Approved Selection → Accepted Offer → Joining Confirmation → Employee Registration → Employment Assignment → Optional User Invitation.

### Reuse

- Candidate details.
- Accepted offer.
- Existing employee registration.
- Existing employee ID generation.
- Organization masters.
- Salary assignment services.
- Document storage.

### Requirements

- Review prefilled employee registration.
- Prevent duplicate employee creation.
- Validate tenant ownership.
- Validate legal entity and branch.
- Preserve candidate history.
- Link candidate application to employee.
- Apply salary assignments through existing Payroll services.
- Make conversion idempotent.
- Record conversion history.

Do not directly create new salary component values outside the payroll domain.

## R1.4 Recruitment-to-Onboarding Integration

Integrate conversion with Phase 2 onboarding.

### Workflow

Employee Created → Select Applicable Onboarding Template → Assign HR Owner → Create Tasks → Send Notifications.

### Requirements

- Reuse existing onboarding templates.
- Respect template versions.
- Avoid duplicate onboarding.
- Allow HR to review assignments.
- Preserve recruitment source and offer references.
- Provide navigation from candidate profile to linked employee.
- Provide navigation from employee profile to onboarding.

### R1 acceptance

An approved candidate can receive an offer, accept it, become an employee, receive authorized account access, and enter the existing onboarding workflow without duplicate records.

---

# 7. WORKSTREAM R2 – COMPLETE PAYROLL OPERATIONS

The existing payroll calculation and finalization core must remain unchanged unless a verified defect or required integration demands modification.

## R2.1 Payslip Frontend

Backend PDF generation and release/download APIs already exist.

Develop the missing screens.

### HR Payroll Payslip Screen

Include:

- Payroll period filter.
- Payroll group.
- Legal entity.
- Employee search.
- Payslip generation status.
- Release status.
- PDF preview/download.
- Bulk authorized release.
- Error handling.
- Audit history.

### Employee ESS Payslips

Include:

- Payslip month/year.
- Released status.
- Net payable salary.
- Download action.
- Payslip history.

Use existing APIs.

Do not recreate payslip PDF generation.

Only authorized employees may access their own released payslips.

## R2.2 Salary Revision

Develop:

- Revision request.
- Current salary comparison.
- Proposed salary structure/amount.
- Effective date.
- Reason.
- HR/Finance approval.
- Future-dated activation.
- Revision history.

### Rules

- Reuse salary assignment model.
- Validate overlapping effective dates.
- Support mid-period revisions.
- Preserve original salary records.
- Do not modify finalized payroll.
- Support promotion-driven revisions later.

## R2.3 Arrears

Implement:

- Backdated salary revision detection.
- Affected period calculation.
- Original payroll comparison.
- Arrear component breakdown.
- Approval.
- Supplementary payroll input.
- Prevention of duplicate payment.

Every arrears calculation must reference the original finalized payroll data and applicable salary revision.

## R2.4 Loans & Salary Advances

Implement:

- Advance request.
- Approval.
- Disbursement confirmation.
- Repayment schedule.
- Payroll deduction.
- Outstanding balance.
- Early settlement.
- Repayment history.

### Rules

- Loan approval and disbursement are separate.
- A repayment must not be deducted twice.
- Recalculate outstanding balances consistently.
- Preserve audit history.
- Enforce applicable deduction restrictions.
- Protect loan details with financial permissions.

## R2.5 Payment Batches

Implement:

- Create payment batch.
- Select finalized payroll.
- Bank export.
- Payment status.
- Transaction reference.
- Failure tracking.
- Partial payment handling.
- Reconciliation.

Do not mark salaries as PAID merely because a file was exported.

Bank-specific exports require verified file specifications.

## R2.6 Full & Final Settlement Engine

Implement a reusable financial settlement capability before building the complete resignation/exit workflow.

### Inputs

- Last working date.
- Final payable salary.
- Attendance and leave adjustments.
- Approved overtime.
- Arrears.
- Approved leave encashment.
- Pending incentives.
- Loan/advance recovery.
- Notice shortfall recovery, if authorized.
- Approved asset recovery.
- Applicable statutory deductions.

### Workflow

Create Draft → Resolve Inputs → Calculate → Validate → Review → Approve → Finalize → Payment Tracking.

### Requirements

- Reuse existing payroll engine.
- Preserve finalized payroll.
- Maintain settlement calculations and snapshots.
- Support authorized adjustments.
- Prevent duplicate settlement.
- Restrict financial visibility.
- Allow future linkage to employee exit records.

Do not mark employee exit complete merely because a settlement is finalized.

### R2 acceptance

Payroll users can revise salary, process arrears, manage authorized advances, release payslips, track payment batches and prepare/finalize an auditable settlement without corrupting existing payroll records.

---

# 8. WORKSTREAM R3 – COMPLETE EMPLOYEE CAREER LIFECYCLE

Reuse existing employee records, dated assignments, reporting manager validation and employment history.

Do not build a separate employee master.

## R3.1 Probation Reviews

Develop:

- Probation review list.
- Upcoming probation reminders.
- Manager assessment.
- HR review.
- Confirmation recommendation.
- Probation extension.
- Review history.

Use effective-dated policies and employee assignments.

## R3.2 Employee Confirmation

Develop:

- Confirmation request.
- Manager recommendation.
- Approval workflow.
- Effective confirmation date.
- Updated employee status.
- Confirmation letter.
- Employee notification.

Do not finalize confirmation before approval.

## R3.3 Promotion Management

Develop:

- Promotion request.
- Current designation and grade.
- Proposed designation and grade.
- Effective date.
- Business reason.
- Approval workflow.
- Approved assignment update.
- Salary revision reference.
- Promotion letter.
- History.

Do not directly overwrite current employee designation.

Use effective-dated employment assignments.

## R3.4 Transfer Management

Support:

- Branch transfer.
- Department transfer.
- Work location change.
- Legal-entity transfer.

### Integration rules

Check:

- Employee organization assignment.
- Reporting manager.
- Shift assignment.
- Holiday calendar.
- Attendance policy.
- Leave policy.
- Payroll group.
- Salary structure.
- Tenant/branch access scope.

The approved transfer must not silently modify finalized attendance or payroll periods.

## R3.5 Reporting Manager Change

Develop:

- Manager change request.
- Proposed manager.
- Effective date.
- Approval workflow.
- Circular relationship validation.
- Assignment history.
- Notification.

Prevent cross-tenant manager relationships.

## R3.6 Effective-Dated Lifecycle Execution

Build a reliable lifecycle change application mechanism.

### Requirements

- Future-dated approved changes.
- Transaction-safe application.
- Idempotent scheduled jobs.
- Valid assignment date ranges.
- History preservation.
- Conflict detection.
- Authorized corrections.
- Reconciliation with employee profile and reporting hierarchy.

### R3 acceptance

Probation, confirmation, promotion, transfer, and manager changes must work through approvals, apply on valid effective dates, preserve historical assignments, and integrate with salary revisions and current employee views.

---

# 9. WORKSTREAM R4 – ASSET MANAGEMENT

Develop a centralized employee asset lifecycle module.

## R4.1 Asset Category Master

Support tenant-configurable asset categories.

Examples:

- Laptop.
- Desktop.
- Mobile.
- SIM.
- ID Card.
- Accessories.
- Office Equipment.

## R4.2 Asset Register

Fields:

- Asset code.
- Asset name.
- Category.
- Manufacturer.
- Model.
- Serial number.
- Legal entity.
- Branch.
- Purchase details (restricted).
- Condition.
- Status.

Statuses:

- AVAILABLE.
- ALLOCATED.
- DAMAGED.
- LOST.
- UNDER_REPAIR.
- RETIRED.

## R4.3 Asset Allocation

Support:

- Employee selection.
- Asset selection.
- Issue date.
- Issued by.
- Expected return.
- Condition at issue.
- Acknowledgement.
- Allocation history.

Prevent concurrent double allocation of the same asset.

## R4.4 Asset Return

Support:

- Employee.
- Asset.
- Return date.
- Received by.
- Return condition.
- Damage/loss notes.
- Return acknowledgement.

## R4.5 Integrations

- Phase 2 onboarding asset task.
- Employee profile asset tab.
- ESS My Assets.
- Exit asset clearance.
- Authorized settlement recovery reference.

### R4 acceptance

HR/IT can register assets, allocate them to employees, maintain acknowledgements, process returns and use actual outstanding allocations during exit clearance.

---

# 10. WORKSTREAM R5 – RESIGNATION & EXIT

Begin only when the necessary asset and settlement interfaces are available.

## R5.1 Resignation

Develop ESS resignation submission.

Fields:

- Resignation date.
- Proposed last working date.
- Reason.
- Comments.
- Attachment.

Workflow:

Employee → Manager → HR → Optional Final Approval.

Support:

- Submission.
- Approval/rejection.
- Withdrawal.
- History.
- Notifications.

Prevent duplicate active resignations.

Do not automatically deactivate accounts on submission.

## R5.2 Notice Period

Develop versioned policies for:

- Required notice days.
- Probation rules.
- Employment category applicability.
- Calendar/working-day calculation.
- Proposed vs approved last working date.
- Waiver.
- Extension.
- Buyout/recovery, where applicable.

Integrate approved financial recoveries with the R2 settlement engine.

Do not hardcode a universal notice duration.

## R5.3 Exit Checklist

Reuse the Phase 2 versioned checklist/task infrastructure where appropriate.

Tasks:

- Knowledge transfer.
- Work handover.
- Asset return.
- IT clearance.
- Department clearance.
- HR clearance.
- Finance clearance.
- Settlement.
- Exit documents.

Each task must have:

- Responsible role/user.
- Due date.
- Mandatory status.
- Evidence requirement.
- Completion status.
- Approval history.

## R5.4 Handover

Support:

- Assigned recipient.
- Task description.
- Due date.
- Evidence.
- Submission.
- Acceptance/rejection.
- Comments.
- History.

## R5.5 Clearance

Develop independent clearance operations.

### IT

- Equipment review.
- Access revocation checklist.
- IT approval.

### HR

- Employment documentation.
- Exit interview where configured.
- HR approval.

### Asset

- Outstanding allocations.
- Returns.
- Damage/loss decisions.
- Approved recovery references.

### Finance

- Outstanding salary.
- Advances.
- Loans.
- Authorized recoveries.
- Settlement readiness.
- Finance approval.

Do not automatically approve independent departments' clearances.

## R5.6 Full & Final Integration

Use the R2 settlement engine.

Exit → Verified Last Working Date → Financial Inputs → Settlement → Finance Approval → Payment Status.

Prevent duplicate recovery deductions.

## R5.7 Exit Completion

Before completion, validate required:

- Resignation approval.
- Last working date.
- Handover.
- Asset clearance.
- IT clearance.
- HR clearance.
- Finance clearance.
- Settlement condition.

On successful completion:

- Update employment status with effective date.
- Preserve employment history.
- Apply authorized account-access policy.
- Generate/release appropriate letters.
- Record final audit.
- Prevent duplicate completion.

### R5 acceptance

An employee can submit resignation, complete notice and clearances, receive an authorized settlement and exit documents, and move to EXITED without losing historical records.

---

# 11. ADDITIONAL PHASE 2 GAPS – VERIFY AND COMPLETE

The current implementation inventory confirms onboarding and employee portal functionality, but does not confirm all originally planned Phase 2 functions.

Inspect and complete only genuinely missing items:

- General HR Letter Template Management.
- Letter previews and issued-document versions.
- Employee document verification administration.
- Document expiry reminders.
- Employee profile change approval requests, beyond direct permitted contact edits.
- General HR Request Center.
- Company policy publication.
- Policy acknowledgements.
- Company announcements.
- HR Dashboard pending-action and onboarding summaries.
- Employee-accessible authorized HR letters.

Do not duplicate existing document, workflow or employee profile functionality.

Complete these shared functions early if R1–R5 depend on them.

---

# 12. PHASE 6 – EMPLOYEE PERFORMANCE MANAGEMENT

After critical R1–R5 workflow dependencies are accepted, implement Performance Management.

## Modules

### P6.1 KPI Master

- KPI definitions.
- KPI category.
- Unit of measurement.
- Target calculation.
- Weightage.
- Applicable department/designation.
- Status.

### P6.2 Goals & Targets

- Employee goals.
- Manager-assigned targets.
- Target periods.
- Progress updates.
- Evidence.
- Completion.

### P6.3 Rating Schemes

- Tenant-specific rating schemes.
- Rating scales.
- Score bands.
- Weighted criteria.
- Published versions.

### P6.4 Performance Cycles

- Monthly.
- Quarterly.
- Half-yearly.
- Annual.
- Custom review periods.

### P6.5 Self-Appraisal

- Employee self-ratings.
- Goal achievements.
- Comments.
- Supporting evidence.

### P6.6 Manager Evaluation

- Manager scores.
- Feedback.
- Strengths.
- Improvement areas.
- Review recommendations.

### P6.7 Final Appraisal

- Overall score.
- Weighted result.
- HR moderation.
- Final approval.
- Employee acknowledgement.

### P6.8 Performance Improvement Plan

- PIP creation.
- Objectives.
- Deadlines.
- Follow-up reviews.
- Progress tracking.
- Completion outcome.

### P6.9 Promotion Recommendations

Create performance-driven recommendations that use the R3 promotion workflow.

Do not build a second promotion system.

### P6.10 Reports

- Employee performance.
- Department performance.
- KPI achievement.
- Appraisal distribution.
- PIP progress.

Use actual employee, department and reporting-manager records.

---

# 13. PHASE 7 – ADVANCED HR OPERATIONS

Develop these modules after the core employee lifecycle has stabilized.

## P7.1 Training & Development

- Training catalog.
- Training calendar.
- Employee nominations.
- Training attendance.
- Completion tracking.
- Training assessments.
- Certificates.
- Skill matrix.
- Training reports.

## P7.2 Employee Discipline & Warning

- Incident records.
- Warning categories.
- Verbal warning records.
- Written warning letters.
- Show-cause notices.
- Employee explanations.
- Review process.
- Disciplinary decisions.
- Follow-up actions.
- Restricted disciplinary history.

## P7.3 Grievance Management

- Confidential grievance submission.
- Grievance categories.
- Case assignment.
- Investigation.
- Review.
- Resolution.
- Appeal/escalation where configured.
- Closure.
- Protected access and audit.

Do not expose grievance records in ordinary manager or HR reports without specific authorization.

## P7.4 HR Policy & Compliance

- Policy handbook.
- Policy versions.
- Employee acknowledgements.
- Compliance calendar.
- Due-date alerts.
- Required document tracking.
- Legal-entity statutory configuration.
- Applicable registers and returns.
- Authorized compliance reports.

For India-specific statutory functionality, verify the law, applicability, jurisdiction and effective date from authoritative sources before implementing production calculations or regulatory outputs.

---

# 14. PHASE 8 – ENGAGEMENT & ADVANCED ANALYTICS

## P8.1 Engagement

- Employee recognition.
- Employee of the month.
- Appreciation records.
- Employee feedback.
- Satisfaction surveys.
- Suggestions.
- Welfare activities.
- Engagement calendar.

## P8.2 Advanced Reporting

- Employee turnover.
- Attrition trends.
- Recruitment performance.
- Hiring funnel conversion.
- Attendance trends.
- Leave utilization.
- Payroll cost analytics.
- Employee lifecycle analytics.
- Performance distribution.
- Training effectiveness.

## P8.3 Reporting Engine

- Permission-aware report definitions.
- Configurable columns.
- Filters.
- CSV/Excel exports.
- Scheduled reports.
- Report access scopes.

## P8.4 Future Expansion

- Additional country localizations.
- Additional attendance integrations.
- External recruitment systems.
- Accounting/finance integrations.
- Enterprise reporting integrations.
- Additional dedicated client deployment options.

Do not introduce speculative integrations without actual specifications.

---

# 15. COMMON TECHNICAL REQUIREMENTS

These requirements apply to every workstream.

## Backend

- Use existing Spring Boot conventions.
- Keep business logic in services.
- Validate DTOs.
- Use proper transaction boundaries.
- Implement idempotency for retryable operations.
- Avoid duplicate services.
- Maintain tenant-aware persistence.
- Document API contracts.

## Frontend

- Reuse React components.
- Follow existing ERP design.
- Use TypeScript models.
- Use proper loading and error states.
- Implement authorized action controls.
- Avoid duplicate forms and pages.
- Preserve screen filters.
- Use real APIs.

## Database

- Use Flyway migrations.
- Preserve existing migrations.
- Use tenant-aware foreign keys.
- Add appropriate indexes.
- Preserve history.
- Implement effective-dated records.
- Prevent duplicate lifecycle events.

## Security

- Use Keycloak.
- Enforce backend permissions.
- Maintain branch/legal-entity scopes.
- Protect candidate data.
- Protect salary data.
- Restrict sensitive HR records.
- Audit approvals and financial changes.
- Verify document access.
- Prevent cross-tenant access.

## Workflow

- Reuse versioned workflow definitions.
- Use existing approval inbox.
- Preserve independent decisions.
- Prevent unauthorized approval.
- Maintain action history.
- Handle rejected and cancelled requests.

---

# 16. REQUIRED DEVELOPMENT EXECUTION ORDER

Do not attempt every pending module in one code change.

Use this sequence.

### Stage 0 – Audit & Stabilization

Complete R0.

### Stage 1 – Offer Management

Complete R1.1 and required R1.2 letter-template foundation.

### Stage 2 – Candidate Conversion

Complete R1.3.

### Stage 3 – Onboarding Integration

Complete R1.4.

### Stage 4 – Payslip UI & Salary Revisions

Complete R2.1 and R2.2.

### Stage 5 – Arrears, Advances & Payments

Complete R2.3, R2.4 and R2.5.

### Stage 6 – Settlement Foundation

Complete R2.6.

### Stage 7 – Probation & Confirmation

Complete R3.1 and R3.2.

### Stage 8 – Promotions & Transfers

Complete R3.3 through R3.6.

### Stage 9 – Asset Management

Complete R4.

### Stage 10 – Resignation & Notice

Complete R5.1 and R5.2.

### Stage 11 – Exit & Clearance

Complete R5.3 through R5.7.

### Stage 12 – Remaining Shared HR Operations

Complete verified missing Phase 2 shared features.

### Stage 13 – Full Integration & Acceptance

Test complete recruitment, career, payroll and exit journeys.

After this stage, the original Phase 4 and Phase 5 gaps should be closed.

### Stage 14 – Phase 6

Implement Employee Performance Management.

### Stage 15 – Phase 7

Implement Training, Discipline, Grievance and Compliance.

### Stage 16 – Phase 8

Implement Engagement, Analytics and Expansion.

After each stage, perform testing and report results before moving forward.

If the agent's execution window is limited, finish the current testable stage and provide a clear continuation point. Do not leave incomplete functionality marked as complete.

---

# 17. CRITICAL END-TO-END TEST SCENARIOS

## Hiring

1. Approved manpower request creates job opening.
2. Candidate completes interviews and assessments.
3. Candidate selection is approved.
4. Offer is generated and approved.
5. Candidate accepts offer.
6. Candidate converts into employee exactly once.
7. Correct employment assignment is created.
8. Salary assignment is correctly linked.
9. Onboarding begins with correct template.

## Career

10. Probation review is approved.
11. Employee confirmation is applied.
12. Promotion is approved and future-dated.
13. Salary revision is approved.
14. Change becomes effective.
15. Correct employment and salary histories are preserved.
16. Branch transfer updates the correct policies without altering finalized records.

## Payroll

17. Released payslip is downloadable by the correct employee.
18. Another employee cannot access that payslip.
19. Approved salary revision produces correct arrears.
20. Advance repayment is not deducted twice.
21. Payment export does not automatically mark salaries paid.
22. Full-and-final settlement produces auditable results.

## Assets

23. Asset can be allocated once.
24. Duplicate allocation is rejected.
25. Employee can view authorized assigned assets.
26. Asset return is recorded.
27. Outstanding asset blocks exit when configured.

## Resignation & Exit

28. Employee submits resignation.
29. Manager and HR approve.
30. Notice is calculated.
31. Waiver is processed when approved.
32. Handover is accepted.
33. IT, HR, Asset and Finance clearance occur independently.
34. Settlement is approved.
35. Exit completion is authorized.
36. Final employment status is correct.
37. Relieving letter is released.
38. Historical records remain intact.

## Security & Reliability

39. Tenant A cannot access Tenant B records.
40. Branch-scoped users cannot access unauthorized employees.
41. Candidate compensation remains restricted.
42. Payroll data remains restricted.
43. HR letter downloads are authorized.
44. Concurrent actions do not duplicate records.
45. Future-dated jobs are idempotent.
46. All existing automated regression tests pass.
47. Browser workflows pass for the completed modules.
48. SaaS and dedicated deployment configurations remain compatible.

---

# 18. ACCEPTANCE RULES

A feature must not be marked complete based only on:

- Database tables existing.
- Backend compilation.
- Controller/API creation.
- Frontend screen rendering.
- Unit tests unrelated to the complete workflow.

A feature is complete only when:

1. Its database persistence works.
2. Its backend business rules work.
3. Its API is functional.
4. Its frontend is connected.
5. Its authorization works.
6. Its tenant isolation is verified.
7. Its history/audit behavior works.
8. Relevant integration and regression tests pass.
9. Required browser acceptance passes.
10. Deployment prerequisites are documented and verified.

Use statuses:

- NOT_STARTED.
- IN_PROGRESS.
- IMPLEMENTED_NOT_VERIFIED.
- BLOCKED.
- COMPLETED_AND_TESTED.

Maintain this status for every workstream feature.

---

# 19. PROGRESS REPORT AFTER EACH STAGE

Provide:

**Stage:** Name and identifier.

**Implementation:** Completed functions.

**Backend:** Services, APIs and integrations.

**Frontend:** Screens and components.

**Database:** Migrations and entity changes.

**Security:** Permission and tenant-isolation checks.

**Tests:** Executed, passed, failed or blocked.

**Browser Acceptance:** Verified scenarios.

**Deployment:** Required configuration and validation status.

**Known Issues:** Actual unresolved gaps.

**Next Stage:** Exact next development task.

Always distinguish between implemented, tested and production-ready.

---

# 20. FINAL INSTRUCTION

Continue the existing HR ERP implementation.

Do not restart completed phases.

First stabilize recent recruitment development.

Then complete:

**Offers → Employee Conversion → Onboarding Integration.**

Next complete:

**Payroll Payslips → Salary Revisions → Arrears → Advances → Payments → Settlement.**

Then complete:

**Probation → Confirmation → Promotion → Transfer → Assets → Resignation → Exit Clearance → Full & Final → Exit Completion.**

After all critical existing lifecycle gaps are completed and verified, begin Phase 6, Phase 7 and Phase 8.

Preserve the existing code architecture, business history, tenant security and payroll integrity throughout development.

**Expected outcome:** A fully integrated multi-client HR ERP that supports the complete employee journey from recruitment through exit, followed by advanced performance, training, employee relations, engagement and analytics modules.
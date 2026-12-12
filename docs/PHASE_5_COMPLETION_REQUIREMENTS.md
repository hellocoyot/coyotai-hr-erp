# HR MANAGEMENT ERP
## PHASE 5 – COMPLETE ALL PENDING DEVELOPMENT
### Recruitment, Employee Lifecycle, Assets, Resignation & Exit

**Project:** Multi-Tenant HR Management ERP  
**Current Phase:** Phase 5 – Completion of Pending Features  
**Previous Phases:** Phase 0–4 completed  
**Technology:** Java Spring Boot + React + TypeScript + PostgreSQL  
**Deployment:** Multi-Tenant SaaS + Dedicated Client Deployments  
**Initial Market:** India, expansion-ready

---

# 1. YOUR ROLE

Act as a Senior HRMS Product Architect, Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, Security Engineer, QA Engineer and UI/UX Designer.

Your task is to **complete the remaining Phase 5 development in the existing HR ERP project**.

Phase 5 development has already started.

The first three Recruitment & Hiring features have working, tested implementations but are incomplete.

Do not restart Phase 5 development.

Do not recreate working modules.

Do not replace existing implementations unnecessarily.

Your responsibility is to identify what has already been developed, complete missing functionality, integrate it with existing ERP modules, and verify the entire Phase 5 functionality.

**The final goal is to complete all 24 Phase 5 features.**

---

# 2. CURRENT DEVELOPMENT STATUS

The development status below comes from the previous AI agent's implementation review.

Treat this as the starting baseline, but verify it against the actual codebase.

## Workstream A – Recruitment & Hiring

### Partially implemented

**A1. Manpower Requisitions and Approvals**

Already working:

- Requisition drafts.
- Independent approval flows.
- Private salary/budget fields.
- Relevant core tests.

Pending:

- Complete cancellation.
- Requisition closure.
- Administrative management.
- Remaining lifecycle validation.

**A2. Job Openings and Recruitment Pipeline**

Already working:

- Approved hiring capacity.
- Job opening and status management.
- Versioned recruitment pipelines.

Pending:

- Complete administration.
- Pipeline configuration improvements.
- Remaining lifecycle handling.
- Configuration and acceptance tests.

**A3. Candidate Management and ATS**

Already working:

- Candidate registration.
- Duplicate detection.
- Multiple job applications.
- Candidate board.
- Pipeline stage history.

Pending:

- Resume management.
- Duplicate candidate merging.
- Candidate communications.
- Remaining ATS actions and acceptance tests.

### Not implemented

A4. Interview Scheduling and Evaluation.

A5. Candidate Assessments and Selection.

A6. Offer Management and Letters.

A7. Candidate-to-Employee Conversion.

A8. Recruitment-to-Phase-2 Onboarding Integration.

## Workstream B – Career & Asset Lifecycle

All eight feature groups are pending:

B1. Probation Reviews and Extensions.

B2. Employee Confirmation Workflow and Letters.

B3. Promotion Management.

B4. Approved Branch, Department and Legal-Entity Transfers.

B5. Reporting Manager Change Workflow.

B6. Phase 4 Salary Revision Integration.

B7. Asset Register, Allocation and Returns.

B8. Complete Effective-Dated Employee Lifecycle History.

Existing Phase 1 employee management already contains some basic employment, probation, reporting-manager and historical assignment fields.

Reuse these existing foundations.

Do not treat those fields alone as a complete workflow implementation.

## Workstream C – Resignation & Exit

All eight feature groups are pending:

C1. Employee Resignation and Approvals.

C2. Notice Period Calculation and Waiver.

C3. Exit Checklist Configuration.

C4. Knowledge Transfer and Handover.

C5. IT, HR and Asset Clearances.

C6. Finance Clearance.

C7. Phase 4 Full-and-Final Settlement Integration.

C8. Relieving Letters and Exit Completion.

## Existing test baseline

- 135 automated tests passed.
- Selected recruitment browser workflows verified.

Preserve these working tests and application behavior.

The 135 tests are a regression baseline, not proof of full Phase 5 completion.

---

# 3. STRICT DEVELOPMENT RULES

Follow these instructions throughout development.

1. Analyze existing files before editing.
2. Reuse the existing multi-tenant architecture.
3. Reuse employee master and employment records.
4. Reuse organization and branch masters.
5. Reuse existing authentication and authorization.
6. Reuse the Phase 0 workflow engine.
7. Reuse Phase 2 onboarding and document services.
8. Reuse existing HR letter generation.
9. Reuse Phase 3 attendance, shifts and leave.
10. Reuse Phase 4 payroll, salary revisions and final settlement.
11. Reuse notification and audit services.
12. Reuse frontend components and application design.
13. Do not duplicate existing database tables.
14. Do not replace working APIs unnecessarily.
15. Do not modify unrelated modules except for required integration.
16. Maintain strict tenant isolation.
17. Maintain effective-dated employee history.
18. Implement frontend and backend together.
19. Avoid mock data in production interfaces.
20. Do not begin Phase 6 until Phase 5 completion criteria are satisfied.

## Important implementation rule

Before creating any new class, service, entity, API or component, search the project for equivalent functionality.

If equivalent functionality exists, extend or reuse it.

If an existing implementation is incomplete, finish it instead of developing a second implementation.

---

# 4. FIRST TASK – COMPLETE PROJECT GAP ANALYSIS

Before writing code, inspect the entire Phase 5 implementation.

Review:

- Controllers.
- Services.
- DTOs.
- Entities.
- Repositories.
- Flyway migrations.
- Permissions.
- Workflow definitions.
- Frontend pages.
- API integration.
- Existing unit tests.
- Integration tests.
- Browser tests.

Create a development gap report.

For every one of the 24 Phase 5 features, identify:

1. Existing backend code.
2. Existing frontend code.
3. Existing database entities.
4. Existing APIs.
5. Existing tests.
6. Working functionality.
7. Missing functionality.
8. Required changes.
9. Dependencies.
10. Completion criteria.

Use these statuses:

- COMPLETED_AND_TESTED.
- PARTIALLY_IMPLEMENTED.
- NOT_IMPLEMENTED.
- BLOCKED.

Do not mark a feature completed based only on the presence of a controller, database table or UI screen.

A feature is complete only when its actual end-to-end business workflow works and has been tested.

After producing the gap analysis, proceed with implementation using the order below.

---

# 5. WORKSTREAM A – COMPLETE RECRUITMENT & HIRING

## A1. Complete Manpower Requisitions

Extend the existing implementation.

### Pending functions

- Cancel draft requisition.
- Withdraw submitted requisition when allowed.
- Cancel approved requisition with appropriate authorization.
- Close completed requisition.
- Track approved positions.
- Track positions filled.
- Track remaining vacancies.
- Prevent unauthorized closure.
- Prevent cancellation that would invalidate accepted offers or active hiring obligations.
- Preserve status history.
- Notify affected users.

### Requisition lifecycle

Support valid transitions between:

- DRAFT.
- SUBMITTED.
- PENDING_APPROVAL.
- APPROVED.
- REJECTED.
- CANCELLED.
- CLOSED.

Use the existing approval workflow.

Do not recreate approval tables.

### Completion test

A requisition must support creation, submission, approval, job opening, candidate hiring, capacity adjustment and authorized closure without data inconsistencies.

---

## A2. Complete Job Opening & Pipeline Administration

Extend existing job openings and versioned recruitment pipelines.

### Pending functions

- Create and edit recruitment pipeline templates.
- Manage stages.
- Define allowed stage transitions.
- Configure required evaluations.
- Activate/deactivate pipeline versions.
- Assign pipeline versions to job openings.
- Clone pipelines.
- Prevent invalid stage changes.
- Maintain pipeline stage history.
- Support job opening pause, reopening and closure.
- Validate available vacancy capacity.
- Track remaining positions.

### Important rules

- Existing applications must preserve their assigned pipeline version.
- Editing a pipeline must not corrupt candidate stage history.
- Closed jobs must not accept new applications unless explicitly reopened.
- Hiring capacity must be updated transactionally.
- Prevent concurrent hiring actions from exceeding approved capacity.

### Completion test

A recruiter can configure a pipeline, publish a job opening, process candidates, fill approved positions and close the opening.

---

## A3. Complete Candidate Management & ATS

Extend existing candidate registration, duplicate detection, multiple applications and pipeline history.

### Resume management

Implement:

- Resume upload.
- Resume download.
- Resume versioning.
- Resume attachment to applications.
- Secure document access.
- File validation.
- Tenant isolation.

Reuse Phase 2 document storage.

### Candidate duplicate merging

Implement:

- Duplicate candidate review screen.
- Compare candidate records.
- Select primary candidate.
- Merge permitted details.
- Preserve all applications.
- Preserve interview history.
- Preserve assessment results.
- Preserve candidate stage history.
- Maintain merge audit history.

Prevent destructive merging.

Do not merge candidate records across tenants.

Do not merge automatically based only on similar names or email addresses.

### Candidate communications

Implement:

- Candidate communication history.
- Email template selection.
- Interview invitations.
- Offer-related messages.
- Communication status.
- Failed notification tracking.

Reuse the existing notification service.

### Additional ATS functions

- Candidate notes.
- Candidate source tracking.
- Application withdrawal.
- Rejection reasons.
- Application activity timeline.
- Candidate document management.
- Candidate search and filters.
- Recruiter ownership.

### Completion test

A candidate can be registered, apply for multiple jobs, upload a resume, progress through the hiring pipeline, receive communications and maintain a complete history.

---

# 6. WORKSTREAM A – NEW RECRUITMENT FEATURES

## A4. Interview Scheduling & Evaluation

Develop complete interview functionality.

### Interview scheduling

Support:

- Candidate application selection.
- Job opening.
- Interview round.
- Interview title.
- Interview date.
- Start and end time.
- Time zone.
- Interview mode.
- Location or meeting link.
- Interviewers.
- Coordinator.
- Instructions.
- Status.

### Interview actions

- Schedule.
- Reschedule.
- Cancel.
- Mark completed.
- Record no-show.
- Request evaluation.
- View interview history.

### Validation

- Prevent invalid time ranges.
- Detect overlapping interviewer schedules.
- Validate candidate application status.
- Validate interviewer authorization.
- Handle time-zone conversion.
- Maintain rescheduling history.

### Interview scorecards

Create configurable evaluation templates.

Support:

- Evaluation criteria.
- Rating schemes.
- Weightages.
- Mandatory comments.
- Overall recommendation.
- Interviewer feedback.

### Evaluation workflow

1. Recruiter schedules interview.
2. Interviewers receive notification.
3. Interview takes place.
4. Interviewers submit scorecards.
5. Recruiter reviews evaluations.
6. Candidate pipeline updates through authorized action.

### Completion test

A candidate completes multiple interview rounds with recorded schedules, evaluations, scores and history.

---

## A5. Candidate Assessments & Selection

### Assessment management

Support:

- Assessment types.
- Assessment templates.
- Candidate assignments.
- Assessment scheduling.
- Total marks.
- Passing marks.
- Evaluation criteria.
- Results.
- Evaluator comments.

Assessment examples:

- Technical test.
- Aptitude test.
- Practical test.
- Teaching demonstration.
- Sales evaluation.

Do not build a complete online examination engine.

### Candidate selection

Implement:

- Selection recommendation.
- Interview score summary.
- Assessment result summary.
- Selection approval.
- Proposed designation.
- Proposed salary.
- Proposed joining date.
- Selection history.

### Rules

- Candidate selection must respect job opening status.
- Validate available approved vacancies.
- Protect compensation details.
- Require configured approvals.
- Prevent duplicate active selection decisions.

### Completion test

HR can review all interview and assessment results, select a candidate, obtain required approvals and proceed to an offer.

---

## A6. Offer Management & Letters

Reuse Phase 2 HR Letter and PDF generation infrastructure.

### Offer creation

Fields:

- Candidate.
- Job opening.
- Legal entity.
- Branch.
- Department.
- Designation.
- Employment type.
- Proposed salary structure.
- Compensation amount.
- Expected joining date.
- Offer validity date.
- Terms and conditions.
- Authorized signatory.

### Offer lifecycle

- DRAFT.
- PENDING_APPROVAL.
- APPROVED.
- RELEASED.
- ACCEPTED.
- DECLINED.
- EXPIRED.
- WITHDRAWN.

### Required functions

- Draft offer.
- Submit for approval.
- Approve/reject offer.
- Generate PDF.
- Release offer.
- Record candidate response.
- Revise offer through a new version.
- Track offer expiry.
- Preserve issued documents.

### Important

Salary amounts and offer documents must be protected through restricted permissions.

A released offer must retain its original content and version.

### Completion test

An approved candidate receives a valid offer, accepts it, and can proceed to joining confirmation.

---

## A7. Candidate-to-Employee Conversion

Reuse Phase 1 Employee Registration.

### Conversion process

1. Candidate accepts offer.
2. HR confirms joining.
3. HR starts conversion.
4. Existing employee form opens with candidate details.
5. HR verifies employment details.
6. System validates duplicate employee records.
7. System creates employee record.
8. Candidate and employee records are linked.
9. Employee employment history is initialized.
10. Approved salary assignment is created through Phase 4 services where applicable.

### Important requirements

- Transaction-safe conversion.
- Idempotent processing.
- No duplicate employee.
- Preserve candidate application history.
- Preserve offer information.
- Reuse employee code generation.
- Do not automatically grant unrestricted account access.

### Completion test

Repeated conversion requests must never create duplicate employees.

---

## A8. Recruitment-to-Onboarding Integration

Reuse Phase 2 onboarding.

### Integration workflow

Accepted Offer → Joining Confirmed → Employee Created → Onboarding Started.

### Requirements

- Select applicable onboarding template.
- Create employee onboarding instance.
- Assign HR owner.
- Generate joining tasks.
- Link recruitment source.
- Preserve candidate-to-employee relationship.
- Prevent duplicate onboarding instances.
- Notify HR and employee.

### Completion test

A successfully converted candidate automatically or manually enters the configured onboarding process without duplicate records.

---

# 7. WORKSTREAM B – CAREER & ASSET LIFECYCLE

## B1. Probation Reviews & Extensions

Reuse existing Phase 1 probation fields.

Develop:

- Probation review scheduling.
- Upcoming probation reminders.
- Manager review submission.
- HR review.
- Confirmation recommendation.
- Probation extension request.
- Extension approval.
- Probation history.

### Required rules

- Use applicable probation policy.
- Support effective dates.
- Record extension reason.
- Validate extension restrictions.
- Preserve previous probation end dates.
- Notify responsible users.

---

## B2. Employee Confirmation Workflow

Develop:

- Confirmation request.
- Manager recommendation.
- HR approval.
- Final approval when configured.
- Effective confirmation date.
- Employee employment update.
- Confirmation letter.
- Employee notification.

Reuse Phase 2 letter generation.

Do not directly update confirmation status before approval.

---

## B3. Promotion Management

Develop:

- Promotion request.
- Current employment details.
- Proposed designation.
- Proposed grade.
- Effective date.
- Promotion reason.
- Supporting documents.
- Approval workflow.
- Promotion history.
- Promotion letter.

### Important integration

Once approved and effective:

- Create an effective-dated employee assignment.
- Preserve previous designation.
- Update employment history.
- Trigger approved salary revision where required.

Do not directly overwrite the current designation without history.

---

## B4. Employee Transfer Management

Support:

- Branch transfer.
- Department transfer.
- Work location change.
- Legal-entity transfer.

### Transfer workflow

1. HR/Manager creates request.
2. Existing assignment is captured.
3. Proposed assignment is defined.
4. Required approvals are completed.
5. Effective date is validated.
6. Applicable policy changes are identified.
7. Transfer is applied.
8. Employee history is updated.
9. Notifications are generated.

### Important integrations

Review effects on:

- Shift assignment.
- Attendance policy.
- Holiday calendar.
- Leave policy.
- Payroll group.
- Salary structure.
- Reporting permissions.

Do not rewrite historical attendance or finalized payroll.

---

## B5. Reporting Manager Change Workflow

Develop:

- Manager change request.
- Proposed manager selection.
- Effective date.
- Approval workflow.
- Manager assignment history.
- Organization hierarchy validation.

Prevent:

- Self-reporting.
- Circular manager relationships.
- Cross-tenant manager assignments.
- Unauthorized manager changes.

Maintain effective-dated reporting relationships.

---

## B6. Salary Revision Integration

Reuse Phase 4 salary revision services.

### Required integration

Promotion or transfer may require salary revision.

When required:

1. Create or reference salary revision request.
2. Use existing approval process.
3. Validate salary effective date.
4. Preserve old salary assignment.
5. Apply approved revision.
6. Record linked lifecycle change.
7. Handle payroll arrears if applicable.

Do not create a second salary revision engine.

Do not modify finalized payroll records.

---

## B7. Asset Register, Allocation & Return

Develop:

### Asset Register

- Asset code.
- Asset name.
- Category.
- Manufacturer.
- Model.
- Serial number.
- Legal entity.
- Branch.
- Condition.
- Status.

### Asset Allocation

- Select asset.
- Select employee.
- Allocation date.
- Issued by.
- Asset condition.
- Acknowledgement.
- Expected return date.

### Asset Return

- Return date.
- Received by.
- Return condition.
- Damage/loss details.
- Acknowledgement.
- Clearance status.

### Business rules

- Prevent simultaneous allocation to multiple employees.
- Preserve allocation history.
- Prevent unauthorized asset transfers.
- Integrate asset allocation with onboarding.
- Integrate asset return with exit clearance.
- Support configurable asset categories.
- Record damaged/lost assets.
- Protect restricted purchase information.

---

## B8. Effective-Dated Lifecycle History

Extend existing Phase 1 employee history.

Track:

- Probation extension.
- Confirmation.
- Promotion.
- Transfer.
- Reporting manager change.
- Legal entity change.
- Designation change.
- Grade change.
- Salary revision reference.
- Employment status changes.

### Required information

- Employee.
- Event type.
- Previous values.
- New values.
- Effective date.
- Request reference.
- Approval reference.
- Applied by.
- Applied timestamp.
- Audit history.

### Critical rules

- Preserve historical assignments.
- Prevent conflicting effective-dated changes.
- Handle future-dated approved changes through reliable scheduled processing.
- Make scheduled processing idempotent.
- Handle corrections through authorized actions.
- Ensure payroll and attendance can resolve the correct historical assignment.

---

# 8. WORKSTREAM C – RESIGNATION & EXIT

## C1. Resignation & Approval

Extend existing ESS.

### Resignation form

Fields:

- Resignation date.
- Proposed last working date.
- Reason.
- Remarks.
- Supporting attachment.

### Workflow

Employee submits.

Manager reviews.

HR reviews.

Final approval occurs when required.

Approved resignation proceeds to notice period and exit.

### Rules

- Prevent duplicate active resignations.
- Allow authorized withdrawal.
- Preserve approval history.
- Do not automatically disable user accounts.
- Record status and notifications.

---

## C2. Notice Period & Waiver

Develop configurable notice policies.

Fields:

- Policy name.
- Employment type.
- Employee category.
- Probation status.
- Notice duration.
- Calculation method.
- Weekly-off/holiday treatment.
- Waiver rules.
- Buyout rules.
- Effective date.

### Calculations

Determine:

- Notice start.
- Required notice duration.
- Proposed last working date.
- Approved last working date.
- Notice shortfall.
- Waived days.
- Potential recovery.

Actual financial recovery must be authorized and calculated through Phase 4.

### Requirements

- Notice policy versioning.
- Notice waiver approvals.
- Notice extension.
- History.
- Notifications.
- Payroll settlement integration.

---

## C3. Exit Checklist Configuration

Reuse the Phase 2 onboarding checklist design where appropriate.

Create configurable exit checklist templates.

Example tasks:

1. Manager approval.
2. Knowledge transfer.
3. Work handover.
4. Asset return.
5. IT access clearance.
6. Department clearance.
7. HR clearance.
8. Finance clearance.
9. Full & Final settlement.
10. Relieving letter.
11. Experience certificate.
12. Exit completion.

Each task should support:

- Assigned role.
- Mandatory/optional.
- Due date.
- Evidence requirements.
- Approval requirement.
- Applicable conditions.
- Completion status.

Use versioned templates.

Active exits must retain their original checklist template version.

---

## C4. Knowledge Transfer & Handover

Develop:

- Handover task assignment.
- Handover description.
- Responsible employee.
- Receiving employee or manager.
- Due date.
- Completion evidence.
- Supporting documents.
- Handover acceptance.
- Handover history.

### Rules

- Employee submission does not automatically mean acceptance.
- Required receiver approval must be recorded.
- Mandatory incomplete handover blocks exit when configured.

---

## C5. IT, HR & Asset Clearances

Develop a shared clearance mechanism.

### IT Clearance

- Account access review.
- Equipment return.
- Access revocation checklist.
- Completion status.

### HR Clearance

- Required documents.
- Policy acknowledgements.
- Employee records.
- Exit interview.
- HR approval.

### Asset Clearance

- Allocated assets.
- Return status.
- Damage/loss records.
- Authorized recovery references.

### Requirements

- Separate responsible roles.
- Maintain clearance evidence.
- Preserve approval history.
- Prevent unauthorized clearance completion.
- Block exit when mandatory clearance is incomplete.

Do not automatically revoke production or third-party IT accounts unless a verified integration is implemented.

---

## C6. Finance Clearance

Develop:

- Outstanding employee advances.
- Outstanding loans.
- Pending recoveries.
- Payroll obligations.
- Settlement readiness.
- Finance approval.
- Clearance status.

### Rules

- Retrieve financial data from Phase 4.
- Do not duplicate loan, payroll or settlement calculations.
- Do not automatically approve finance clearance.
- Preserve approval evidence.
- Restrict financial data visibility.

---

## C7. Full & Final Settlement Integration

Reuse Phase 4 settlement functionality.

### Integration

1. Exit workflow supplies verified last working date.
2. Attendance and leave finalization is checked.
3. Outstanding payroll inputs are identified.
4. Approved notice/recovery adjustments are supplied.
5. Phase 4 calculates settlement.
6. Finance reviews and approves.
7. Settlement is finalized.
8. Payment status is tracked.
9. Exit module receives verified settlement state.

### Rules

- No duplicate settlement calculations.
- No duplicate financial recoveries.
- No unauthorized deductions.
- No modification of finalized payroll.
- Maintain transaction history.
- Link settlement and exit instance.

---

## C8. Relieving Letters & Exit Completion

Reuse Phase 2 HR Letters.

Generate:

- Resignation Acceptance Letter.
- Relieving Letter.
- Experience Certificate.
- No Dues Certificate, when applicable.

## Exit completion rules

Before completion, validate:

- Approved resignation.
- Final last working date.
- Mandatory handover.
- Mandatory clearances.
- Asset return or authorized exception.
- Required settlement status.
- Required HR authorization.

Once completed:

- Update employee employment status.
- Preserve all employee records.
- Maintain complete exit history.
- Apply configured access-deactivation policy.
- Publish authorized exit documents.
- Record completion audit.
- Prevent duplicate completion.

Do not delete employee records or historical payroll/attendance data.

---

# 9. REQUIRED FRONTEND SCREENS

Develop or complete the following screens.

## Recruitment

- Manpower Requisition List and Details.
- Job Opening List and Details.
- Recruitment Pipeline Configuration.
- Candidate Directory.
- Candidate Profile.
- Candidate Merge Review.
- Recruitment Kanban.
- Interview Schedule.
- Interview Detail.
- Interview Evaluation.
- Assessment Management.
- Candidate Selection.
- Offer Management.
- Offer Preview.
- Candidate Conversion.

## Employee Lifecycle

- Probation Dashboard.
- Probation Review.
- Confirmation Requests.
- Promotion Requests.
- Transfer Requests.
- Manager Change Requests.
- Employee Lifecycle History.

## Asset Management

- Asset Register.
- Asset Details.
- Asset Allocation.
- Asset Return.
- Employee Asset History.

## Resignation & Exit

- Resignation List.
- Employee Resignation Form.
- Notice Period Details.
- Exit Dashboard.
- Exit Checklist Configuration.
- Exit Task Details.
- Handover.
- Clearance Management.
- Finance Clearance.
- Settlement Status.
- Exit Completion.

## Employee Self-Service

- My Career.
- My Assets.
- My Resignation.
- My Notice Period.
- My Exit Status.
- Released Exit Documents.

## UX requirements

- Reuse existing ERP UI components.
- Use compact, understandable forms.
- Use step-based workflows where needed.
- Provide clear status indicators.
- Provide approval history.
- Use backend-driven dropdowns.
- Use actual API data.
- Respect permissions.
- Provide loading and error states.
- Maintain responsive design.
- Avoid duplicate sidebar entries.

---

# 10. DATABASE & API INTEGRATION RULES

Inspect existing database tables before creating migrations.

Only add missing entities and relationships.

Potential new domains include:

- Interviews.
- Interview Evaluations.
- Candidate Assessments.
- Candidate Offers.
- Candidate Conversion.
- Probation Reviews.
- Promotion Requests.
- Transfer Requests.
- Employee Lifecycle Changes.
- Assets.
- Asset Allocations.
- Resignations.
- Notice Policies.
- Exit Instances.
- Exit Tasks.
- Exit Clearances.
- Handover Records.

## Database rules

- Use existing Flyway migrations.
- Never modify previously applied migrations.
- Use tenant-aware foreign keys.
- Preserve status history.
- Use effective dates.
- Prevent invalid duplicate records.
- Use transactional safeguards.
- Protect confidential data.
- Maintain audit records.

## API rules

- Follow existing API naming conventions.
- Use appropriate HTTP methods.
- Validate tenant and record ownership.
- Enforce authorization.
- Use DTOs.
- Use consistent error responses.
- Apply pagination and filters.
- Prevent concurrent lifecycle conflicts.
- Support idempotent conversion and processing.
- Update OpenAPI documentation.

Do not duplicate the existing workflow engine, payroll APIs or HR document endpoints.

---

# 11. DEVELOPMENT EXECUTION ORDER

Implement the missing functionality in this exact sequence, unless codebase dependencies clearly justify a documented adjustment.

## Stage 1 – Gap Analysis

Inspect all current Phase 5 code and report the actual missing functionality.

Verify the existing 135-test baseline.

## Stage 2 – Complete Existing Recruitment Core

Finish A1, A2 and A3.

Do not continue until critical recruitment core tests pass.

## Stage 3 – Interview & Assessment

Implement A4 and A5.

Develop scheduling, evaluations, assessments and selection.

## Stage 4 – Offers & Employee Conversion

Implement A6 and A7.

Complete offer approvals, letters and employee conversion.

## Stage 5 – Onboarding Integration

Implement A8.

Verify recruitment-to-employee-to-onboarding end to end.

## Stage 6 – Probation & Confirmation

Implement B1 and B2.

## Stage 7 – Promotions & Transfers

Implement B3, B4, B5 and B6.

Integrate employment history and salary revisions.

## Stage 8 – Employee Assets & History

Implement B7 and B8.

## Stage 9 – Resignation & Notice Period

Implement C1 and C2.

## Stage 10 – Exit & Clearance

Implement C3, C4, C5 and C6.

## Stage 11 – Settlement & Exit Completion

Implement C7 and C8.

## Stage 12 – Final Integration & Testing

Complete:

- End-to-end recruitment tests.
- Candidate-to-employee tests.
- Onboarding integration tests.
- Employee lifecycle tests.
- Promotion/payroll integration tests.
- Asset allocation tests.
- Resignation tests.
- Exit clearance tests.
- Settlement tests.
- Tenant isolation tests.
- Permission tests.
- Phase 0–4 regression tests.
- Browser workflow tests.

---

# 12. CRITICAL TEST REQUIREMENTS

At minimum, verify:

### Recruitment

1. Requisition cancellation and closure.
2. Concurrent vacancy capacity updates.
3. Pipeline version changes.
4. Candidate resume security.
5. Candidate duplicate merging.
6. Candidate communication delivery.
7. Interview scheduling conflicts.
8. Interview evaluation permissions.
9. Assessment scoring.
10. Candidate selection approvals.
11. Offer approval and release.
12. Offer version history.
13. Candidate-to-employee conversion idempotency.
14. Recruitment-to-onboarding integration.

### Employee Lifecycle

15. Probation review and extension.
16. Confirmation approval.
17. Future-dated promotion.
18. Branch transfer.
19. Department transfer.
20. Legal-entity transfer.
21. Reporting-manager change.
22. Circular reporting hierarchy prevention.
23. Salary revision integration.
24. Employment history preservation.
25. Historical attendance and payroll remain unchanged.

### Assets

26. Asset creation.
27. Asset allocation.
28. Duplicate allocation prevention.
29. Asset return.
30. Asset clearance integration.

### Resignation & Exit

31. Resignation submission.
32. Resignation approval.
33. Resignation withdrawal.
34. Notice period calculation.
35. Notice waiver approval.
36. Exit checklist configuration.
37. Handover acceptance.
38. IT clearance.
39. HR clearance.
40. Asset clearance.
41. Finance clearance.
42. Full & Final settlement integration.
43. Exit completion.
44. Employee account deactivation policy.
45. Relieving letter generation.

### Security & Regression

46. Cross-tenant data isolation.
47. Branch-scoped authorization.
48. Restricted salary visibility.
49. Restricted candidate evaluations.
50. Document access permissions.
51. Concurrent workflow actions.
52. Duplicate event processing.
53. Background job tenant context.
54. Existing 135 automated tests still pass.
55. Phase 0–4 regression tests pass.

Add additional tests where new business rules or failure modes require them.

---

# 13. REQUIRED PROGRESS REPORTING

After completing each stage, provide a report with:

**Stage Name**

**Implemented Features**

**Files Created**

**Files Modified**

**Database Migrations**

**APIs Added/Updated**

**Screens Completed**

**Tests Executed**

**Passed / Failed Tests**

**Known Issues**

**Next Stage**

Update the Phase 5 completion checklist after each stage.

A feature must be marked COMPLETED_AND_TESTED only when:

1. Its backend functionality works.
2. Its frontend screen works.
3. Its APIs are connected.
4. Its data is persisted correctly.
5. Permissions are enforced.
6. Tenant isolation is verified.
7. Required business flows pass.
8. Regression tests pass.

Do not mark features completed just because files were created.

---

# 14. FINAL PHASE 5 ACCEPTANCE CHECKLIST

## Workstream A – Recruitment & Hiring

- [ ] A1. Manpower requisitions and approvals fully completed.
- [ ] A2. Job openings and recruitment pipeline fully completed.
- [ ] A3. Candidate management and ATS fully completed.
- [ ] A4. Interview scheduling and evaluation completed.
- [ ] A5. Candidate assessments and selection completed.
- [ ] A6. Offer management and letters completed.
- [ ] A7. Candidate-to-employee conversion completed.
- [ ] A8. Phase 2 onboarding integration completed.

## Workstream B – Career & Asset Lifecycle

- [ ] B1. Probation reviews and extensions completed.
- [ ] B2. Employee confirmation workflow completed.
- [ ] B3. Promotion management completed.
- [ ] B4. Employee transfers completed.
- [ ] B5. Reporting manager change workflow completed.
- [ ] B6. Phase 4 salary revision integration completed.
- [ ] B7. Asset register, allocation and returns completed.
- [ ] B8. Effective-dated lifecycle history completed.

## Workstream C – Resignation & Exit

- [ ] C1. Resignation and approval completed.
- [ ] C2. Notice period and waiver completed.
- [ ] C3. Exit checklist configuration completed.
- [ ] C4. Knowledge transfer and handover completed.
- [ ] C5. IT, HR and asset clearances completed.
- [ ] C6. Finance clearance completed.
- [ ] C7. Full & Final settlement integration completed.
- [ ] C8. Relieving letters and exit completion completed.

**Completion target: 24/24 features implemented, integrated and tested.**

---

# 15. FINAL INSTRUCTIONS TO THE AI AGENT

The current project already has working Phase 0–4 modules and a partially implemented Phase 5 recruitment foundation.

Your job is to **finish the existing development**, not rebuild the project.

Begin with the gap analysis.

Preserve working code.

Complete unfinished recruitment features first.

Then develop Employee Career & Asset Lifecycle.

Finally develop Resignation & Exit Management.

Reuse existing platform services for every integration.

Maintain tenant isolation, accurate employment history, workflow security and payroll integrity.

Do not stop after implementing only controllers, tables or frontend pages.

Complete and verify the actual business processes.

Do not claim completion based only on unit tests; also run appropriate integration and browser tests.

Do not begin Phase 6 development during this task.

## Expected Outcome

A fully functional and tested Phase 5 containing:

**Recruitment → Candidate Selection → Offer → Employee Creation → Onboarding → Probation → Confirmation → Promotion/Transfer → Asset Management → Resignation → Notice Period → Exit Clearance → Full & Final Settlement → Exit Completion.**

All 24 feature groups must be completed and verified.

Once the complete acceptance checklist passes, report that Phase 5 is ready for Phase 6 – Employee Performance Management.
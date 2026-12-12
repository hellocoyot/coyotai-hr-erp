# HR MANAGEMENT ERP
## PHASE 5 – RECRUITMENT & COMPLETE EMPLOYEE LIFECYCLE MANAGEMENT
### Production-Oriented AI Agent Development Prompt

**Project:** Multi-Tenant HR Management ERP  
**Phase:** 5 – Recruitment, Career Lifecycle, Assets & Exit  
**Previous Phases:** Phase 0, Phase 1, Phase 2, Phase 3 and Phase 4 completed  
**Technology:** Java Spring Boot + React + TypeScript + PostgreSQL  
**Deployment:** Shared SaaS + Dedicated Client Deployments  
**Initial Market:** India, expansion-ready

---

# 1. YOUR ROLE

Act as a Senior HRMS Product Architect, Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, SaaS ERP Architect, Security Engineer, and UI/UX Designer.

Develop **Phase 5 – Recruitment & Employee Lifecycle Management** inside our existing HR ERP application.

Phases 0–4 are already completed.

Your primary responsibility is to build the remaining employee lifecycle functionality without duplicating or breaking the existing ERP modules.

## Critical rules

1. Analyze the existing frontend, backend and database before development.
2. Reuse the existing tenant management architecture.
3. Reuse employee master records and employment assignments.
4. Reuse the organization, branch, department, designation and job grade masters.
5. Reuse existing authentication and role-based permissions.
6. Reuse workflow definitions and approval instances.
7. Reuse employee onboarding.
8. Reuse HR letter templates and PDF generation.
9. Reuse employee document storage.
10. Reuse notifications and reminders.
11. Reuse audit logging.
12. Reuse attendance, leave and shift information where necessary.
13. Reuse salary assignment, salary revision and full-and-final settlement from Phase 4.
14. Reuse existing employee self-service.
15. Do not duplicate database tables, entities, services or APIs.
16. Use tenant-specific configuration rather than hardcoded business rules.
17. Preserve employee history and effective-dated information.
18. Enforce tenant isolation and organization-level access.
19. Implement working backend and frontend functionality.
20. Do not start Phase 6 Performance Management or Phase 7 advanced HR modules.

Do not rewrite existing code unless required for correct integration.

---

# 2. BUSINESS OBJECTIVE

Build a configurable HR lifecycle system that supports multiple client organizations.

The system should manage:

**Recruitment lifecycle:**

Manpower Request → Approval → Job Opening → Candidate Application → Screening → Interview → Assessment → Selection → Offer → Joining → Employee Creation → Onboarding.

**Career lifecycle:**

Employee → Probation → Confirmation → Promotion / Transfer → Salary Revision → Employment History.

**Exit lifecycle:**

Resignation → Approval → Notice Period → Handover → Asset Return → Department Clearance → Finance Clearance → Full & Final Settlement → Relieving / Experience Letter → Exit Completion.

These processes must be configurable per tenant.

Example clients:

### IT Company

- Technical recruitment.
- Multiple interview rounds.
- Coding assessments.
- Employee probation.
- Designation promotions.
- Laptop allocation.
- 60-day notice period.

### Educational Institution

- Faculty recruitment.
- Demo teaching sessions.
- Academic head approval.
- Teaching and non-teaching employee categories.
- Branch or campus transfers.
- Institution-specific asset clearance.

### Retail Business

- Store-level recruitment.
- Store manager approvals.
- Store transfers.
- Rotational staff.
- Uniform and equipment allocation.
- Configurable notice periods.

These are examples only.

Do not hardcode client-specific rules.

---

# 3. PHASE 5 MODULES

Develop the following functional modules:

1. Recruitment Dashboard.
2. Manpower Requisition.
3. Job Vacancy Management.
4. Candidate Management.
5. Applicant Tracking System.
6. Interview Scheduling.
7. Interview Evaluation & Scorecards.
8. Candidate Assessment Tracking.
9. Candidate Selection.
10. Offer Letter & Joining Conversion.
11. Probation & Confirmation.
12. Employee Promotion.
13. Employee Transfer.
14. Reporting Manager Changes.
15. Employee Asset Register.
16. Asset Allocation & Return.
17. Resignation Management.
18. Notice Period Management.
19. Employee Exit & Clearance.
20. Full & Final Settlement Integration.
21. Employee Lifecycle Reports.
22. Employee Self-Service Integration.

---

# 4. NAVIGATION STRUCTURE

Integrate these modules into the existing ERP sidebar.

## Recruitment

- Recruitment Dashboard
- Manpower Requests
- Job Openings
- Candidates
- Recruitment Pipeline
- Interviews
- Assessments
- Offers
- Recruitment Reports

## People

Reuse the existing Employee Management section.

Add:

- Probation & Confirmation
- Promotions
- Transfers
- Employment Changes

## Assets

- Asset Register
- Asset Allocation
- Asset Returns
- Asset Reports

## Employee Exit

- Resignations
- Notice Period
- Exit Clearance
- Exit Requests
- Full & Final Settlement

## Employee Self-Service

- My Career
- My Assets
- My Resignation
- My Exit Status

Do not duplicate existing menus.

Only display enabled and authorized modules.

---

# 5. MODULE 1 – RECRUITMENT DASHBOARD

## Objective

Provide HR teams with an overview of recruitment activities.

## Dashboard Cards

Display:

- Total Open Positions.
- Active Recruitment Requests.
- Total Candidates.
- Candidates in Screening.
- Scheduled Interviews.
- Pending Evaluations.
- Offers Released.
- Offers Accepted.
- Upcoming Joinings.
- Closed Positions.

## Dashboard Sections

### Recruitment Pipeline

Display candidate counts by recruitment stage.

### Upcoming Interviews

Show:

- Candidate.
- Job Opening.
- Interview Round.
- Interview Date.
- Interviewer.
- Status.

### Pending Recruitment Approvals

Display manpower and offer approval requests.

### Recent Candidates

Show recently added applications.

### Recruitment Performance

Display:

- Time to Hire.
- Recruitment Source.
- Offer Acceptance Rate.
- Vacancy Aging.
- Recruitment Cost, where tracked.

Use real backend data.

All reports must respect tenant and authorized organizational scopes.

---

# 6. MODULE 2 – MANPOWER REQUISITION

## Objective

Manage requests for hiring employees.

## Manpower Request List

Columns:

- Request Number.
- Position.
- Department.
- Branch.
- Requested By.
- Required Positions.
- Employment Type.
- Requested Date.
- Approval Status.
- Actions.

## Create Manpower Request

Fields:

- Request Title.
- Legal Entity.
- Branch.
- Department.
- Designation.
- Job Grade.
- Employment Type.
- Number of Openings.
- Hiring Reason.
- Replacement Employee, if applicable.
- Expected Joining Date.
- Budgeted Salary Range (optional).
- Job Description.
- Required Qualifications.
- Required Experience.
- Remarks.
- Approval Workflow.

## Hiring Reasons

- New Position.
- Employee Replacement.
- Business Expansion.
- Temporary Requirement.
- Additional Staffing.

These must be configurable.

## Manpower Approval Workflow

Example:

Department Manager → HR Manager → Finance / Management Approval.

Reuse the existing workflow engine.

## Requisition Status

- DRAFT.
- SUBMITTED.
- PENDING_APPROVAL.
- APPROVED.
- REJECTED.
- CANCELLED.
- CLOSED.

## Important Rules

- Only approved requisitions can create authorized job openings when approval is required.
- Track requested positions separately from hired positions.
- Prevent over-hiring beyond approved vacancies unless authorized.
- Preserve requisition history.
- Notify the relevant approvers.
- Support configurable recruitment approval workflows.

---

# 7. MODULE 3 – JOB VACANCY MANAGEMENT

## Objective

Create and manage job openings.

## Job Opening List

Columns:

- Job Code.
- Job Title.
- Department.
- Branch.
- Employment Type.
- Openings.
- Filled Positions.
- Posted Date.
- Closing Date.
- Status.

## Create Job Opening

Fields:

- Job Title.
- Job Code.
- Approved Manpower Request.
- Legal Entity.
- Department.
- Branch.
- Work Location.
- Employment Type.
- Job Grade.
- Experience Range.
- Qualification.
- Required Skills.
- Job Description.
- Responsibilities.
- Salary Range Visibility.
- Number of Vacancies.
- Opening Date.
- Closing Date.
- Hiring Manager.
- Recruiter.
- Recruitment Pipeline Template.
- Status.

## Vacancy Status

- DRAFT.
- OPEN.
- ON_HOLD.
- CLOSED.
- CANCELLED.

## Requirements

- Generate configurable job codes.
- Link approved manpower requisitions.
- Support multiple openings for a designation.
- Track filled and remaining positions.
- Support internal and external applications.
- Support job publication state.
- Preserve vacancy history.
- Prevent invalid candidate assignments.

Do not build a large public job-board website unless the existing application already provides one.

Design recruitment APIs so a public careers portal can be added later.

---

# 8. MODULE 4 – CANDIDATE MANAGEMENT

## Objective

Maintain a centralized candidate database.

## Candidate Directory

Columns:

- Candidate Name.
- Candidate Code.
- Email.
- Phone.
- Applied Position.
- Experience.
- Current Stage.
- Source.
- Recruiter.
- Application Date.
- Status.

## Candidate Registration

Fields:

### Personal Information

- First Name.
- Last Name.
- Email.
- Mobile Number.
- Current Location.
- Preferred Location.

### Professional Information

- Current Company.
- Current Designation.
- Total Experience.
- Relevant Experience.
- Highest Qualification.
- Skills.
- Expected Salary.
- Notice Period.
- Available Joining Date.

### Recruitment Information

- Job Opening.
- Recruitment Source.
- Assigned Recruiter.
- Resume.
- Cover Letter (optional).
- Remarks.

## Recruitment Sources

Examples:

- Company Website.
- Employee Referral.
- Recruitment Agency.
- Job Portal.
- Walk-in.
- Campus Recruitment.
- Internal Application.

Sources should be configurable per tenant.

## Requirements

- Candidate codes.
- Resume upload.
- Candidate profile.
- Multiple applications per candidate.
- Candidate search and filtering.
- Candidate source tracking.
- Candidate application history.
- Duplicate detection.
- Authorized duplicate merging.
- Candidate communication history.

**Important:** A candidate and an employee are different entities.

Do not create an employee record for every candidate.

A candidate may apply for multiple jobs while maintaining one candidate identity within the tenant.

---

# 9. MODULE 5 – APPLICANT TRACKING SYSTEM

## Objective

Create a configurable recruitment pipeline.

## Default Recruitment Stages

1. Application Received.
2. Resume Screening.
3. Shortlisted.
4. Interview Scheduled.
5. Interview Completed.
6. Assessment.
7. Final Evaluation.
8. Selected.
9. Offer Released.
10. Offer Accepted.
11. Joining Confirmed.

Also support:

- Rejected.
- Withdrawn.
- On Hold.

## Pipeline Configuration

Each tenant can configure:

- Pipeline Name.
- Applicable Job Types.
- Stage Name.
- Stage Code.
- Display Order.
- Required Actions.
- Approval Requirement.
- Allowed Transitions.
- Notification Rules.

## Pipeline UI

Provide:

- List view.
- Kanban-style view.
- Stage filters.
- Candidate search.
- Job filter.
- Assigned recruiter filter.

## Candidate Stage Changes

When moving a candidate:

- Validate stage transition.
- Verify required evaluations.
- Record actor and timestamp.
- Record reason where required.
- Update application status.
- Trigger configured notifications.

## Important Rules

- Preserve complete candidate stage history.
- Prevent unauthorized stage transitions.
- Prevent moving candidates into offer stages without required approvals.
- Support different pipelines for different job openings.
- Keep candidate history separate from employee history.

---

# 10. MODULE 6 – INTERVIEW MANAGEMENT

## Objective

Schedule interviews and track evaluation results.

## Interview List

Columns:

- Candidate.
- Job Opening.
- Interview Round.
- Interviewer.
- Date.
- Time.
- Mode.
- Status.
- Evaluation Status.

## Schedule Interview

Fields:

- Candidate Application.
- Interview Round.
- Interview Title.
- Interview Date.
- Start Time.
- End Time.
- Time Zone.
- Interview Mode.
- Interview Location / Meeting Link.
- Interviewers.
- Coordinator.
- Instructions.
- Remarks.

## Interview Modes

- Online.
- In Person.
- Telephone.
- Other Configured Mode.

## Requirements

- Multiple interview rounds.
- Multiple interviewers.
- Interview rescheduling.
- Cancellation.
- Interview notifications.
- Interviewer assignment.
- Interview history.
- Evaluation tracking.
- Conflict detection for overlapping interviews.
- Timezone-aware scheduling.

Do not assume every organization requires technical interviews.

Interview round types must be configurable.

---

# 11. MODULE 7 – INTERVIEW EVALUATION & SCORECARDS

## Objective

Allow interviewers to evaluate candidates consistently.

## Scorecard Template Management

Fields:

- Template Name.
- Applicable Job Category.
- Evaluation Criteria.
- Rating Scheme.
- Weightage.
- Mandatory Comments.
- Status.

## Example Evaluation Criteria

Technical Developer:

- Java Knowledge.
- Spring Boot.
- Database Knowledge.
- Problem Solving.
- Communication.

Faculty:

- Subject Knowledge.
- Teaching Ability.
- Presentation Skills.
- Classroom Management.
- Communication.

Sales:

- Product Knowledge.
- Sales Ability.
- Communication.
- Customer Handling.
- Target Orientation.

## Scorecard Requirements

- Configurable criteria.
- Configurable rating schemes.
- Weighted or unweighted scoring.
- Interviewer comments.
- Strengths.
- Areas for Improvement.
- Overall Recommendation.
- Evaluation submission.
- Evaluation history.

## Example Ratings

1 – Poor.

2 – Below Expectations.

3 – Meets Expectations.

4 – Very Good.

5 – Excellent.

The above is a sample rating scheme.

Allow tenant-specific schemes.

## Evaluation Workflow

Interviewer opens assigned interview.

Interviewer completes scorecard.

Evaluation is submitted.

Recruiter or hiring manager reviews the results.

Candidate stage is updated through an authorized action.

Preserve submitted evaluations.

Do not silently modify submitted scorecards.

---

# 12. MODULE 8 – ASSESSMENT MANAGEMENT

## Objective

Track recruitment-related assessments.

This is not the Phase 6 Employee Performance module.

Support:

- Technical Assessments.
- Written Tests.
- Aptitude Tests.
- Practical Assessments.
- Teaching Demonstrations.
- Role-Specific Evaluations.

## Assessment Configuration

Fields:

- Assessment Name.
- Assessment Type.
- Job Opening.
- Total Marks.
- Passing Marks.
- Evaluation Method.
- Scheduled Date.
- Duration.
- Assigned Evaluator.

## Candidate Assessment

Store:

- Candidate.
- Application.
- Assessment.
- Scheduled Date.
- Completion Status.
- Obtained Marks.
- Evaluation Notes.
- Result.
- Evaluator.

## Requirements

- Assessment scheduling.
- Assessment status.
- Result entry.
- Pass/fail calculation.
- Assessment history.
- Candidate pipeline integration.

Do not build a full online examination engine in this phase.

Create an extensible structure so future online assessments can be integrated.

---

# 13. MODULE 9 – CANDIDATE SELECTION

## Objective

Manage final candidate selection.

## Selection Screen

Display:

- Candidate details.
- Applied position.
- Interview history.
- Evaluation scores.
- Assessment results.
- Proposed designation.
- Proposed joining date.
- Proposed salary.
- Selection comments.

## Selection Workflow

Recruiter proposes selection.

Hiring Manager reviews.

HR approves.

Finance or Management approves compensation when required.

Candidate is marked selected.

## Rules

- Reuse existing approval engine.
- Protect confidential salary details.
- Validate position availability.
- Preserve selection history.
- Avoid duplicate selection processing.
- Do not automatically create employee records at the selection stage.

---

# 14. MODULE 10 – OFFER MANAGEMENT

## Objective

Generate and track job offers.

Reuse Phase 2 HR Letter and Document Template services.

## Offer Creation

Fields:

- Candidate.
- Job Opening.
- Legal Entity.
- Branch.
- Department.
- Designation.
- Employment Type.
- Salary Structure / Proposed Compensation.
- Expected Joining Date.
- Offer Valid Until.
- Terms and Conditions.
- Authorized Signatory.
- Letter Template.

## Offer Workflow

1. Create Draft Offer.
2. Submit for Internal Approval.
3. Approve Offer.
4. Generate Offer Letter.
5. Release Offer.
6. Record Candidate Response.
7. Mark Accepted / Declined / Expired.
8. Confirm Joining.

## Offer Status

- DRAFT.
- PENDING_APPROVAL.
- APPROVED.
- RELEASED.
- ACCEPTED.
- DECLINED.
- EXPIRED.
- WITHDRAWN.

## Requirements

- Offer versioning.
- Offer history.
- Offer PDF generation.
- Candidate response tracking.
- Expiry tracking.
- Approval history.
- Compensation permissions.
- Audit logs.

Do not change an already released offer without creating a controlled revised offer.

---

# 15. MODULE 11 – CANDIDATE TO EMPLOYEE CONVERSION

## Objective

Convert selected candidates into employees without duplicate data entry.

## Conversion Workflow

Offer Accepted.

Joining Confirmed.

HR initiates conversion.

System displays prefilled Employee Registration.

HR reviews and completes required employment information.

System creates employee record.

Candidate application is linked to employee.

Existing Phase 2 onboarding begins when configured.

## Information Mapping

Candidate Name → Employee Name.

Candidate Email → Employee Contact.

Candidate Mobile → Employee Mobile.

Job Opening → Employment Designation.

Approved Department → Employee Department.

Approved Branch → Employee Branch.

Joining Date → Employee Date of Joining.

Approved Compensation → Proposed Employee Salary Assignment.

## Important Rules

- Reuse Phase 1 Employee Registration.
- Do not create duplicate employee records.
- Preserve candidate history.
- Link employee and candidate application.
- Use existing employee code generation.
- Ensure conversion is idempotent.
- Require approval before activating compensation.
- Do not automatically grant unrestricted system access.
- Trigger Phase 2 onboarding only when configured.
- Preserve accepted offer details.

---

# 16. MODULE 12 – PROBATION & CONFIRMATION MANAGEMENT

## Objective

Track employee probation and confirmation.

Reuse existing employee probation details.

## Probation Dashboard

Display:

- Employees on Probation.
- Probation Ending Soon.
- Pending Reviews.
- Confirmed Employees.
- Extended Probations.

## Probation Configuration

Fields:

- Policy Name.
- Employee Category.
- Employment Type.
- Default Probation Duration.
- Review Reminder.
- Extension Allowed.
- Maximum Extension Rules.
- Approval Workflow.

## Probation Review

Fields:

- Employee.
- Probation Start.
- Probation End.
- Reporting Manager.
- Review Date.
- Review Comments.
- Recommendation.

Recommendations:

- Confirm.
- Extend Probation.
- Other Authorized Action.

## Confirmation Workflow

Manager submits review.

HR reviews.

Configured approver approves.

Employee probation status is updated.

Confirmation history is recorded.

Confirmation letter is generated using Phase 2 HR Letters when required.

## Requirements

- Effective-dated changes.
- Probation extension history.
- Review reminders.
- Approval history.
- Document generation.
- Employee notification.

Do not overwrite prior probation records.

---

# 17. MODULE 13 – EMPLOYEE PROMOTION MANAGEMENT

## Objective

Manage employee promotions.

## Promotion List

Columns:

- Employee.
- Current Designation.
- Proposed Designation.
- Department.
- Effective Date.
- Requested By.
- Status.

## Promotion Request

Fields:

- Employee.
- Current Designation.
- Proposed Designation.
- Current Grade.
- Proposed Grade.
- Effective Date.
- Reason.
- Supporting Documents.
- Salary Revision Required.
- Approval Workflow.

## Promotion Workflow

Manager initiates promotion.

HR reviews.

Management approves.

Promotion becomes effective.

Employee employment assignment is updated.

Employee history is recorded.

Promotion letter is generated when required.

## Salary Integration

When salary revision is required:

- Use Phase 4 Salary Revision.
- Do not create another salary revision calculation.
- Preserve approved compensation history.
- Ensure correct effective dates.
- Require applicable financial approvals.

## Important Rules

- Promotion should not automatically overwrite historical assignment records.
- Prevent conflicting future-dated employment changes.
- Support future-dated promotions.
- Maintain approval and audit history.
- Reuse existing employee employment services.

---

# 18. MODULE 14 – EMPLOYEE TRANSFER MANAGEMENT

## Objective

Support branch, department, work location, reporting manager, and legal-entity transfers.

## Transfer Request Fields

- Employee.
- Transfer Type.
- Current Legal Entity.
- New Legal Entity, if applicable.
- Current Branch.
- New Branch.
- Current Department.
- New Department.
- Current Work Location.
- New Work Location.
- Current Reporting Manager.
- New Reporting Manager.
- Effective Date.
- Transfer Reason.
- Remarks.
- Approval Workflow.

## Transfer Types

- Branch Transfer.
- Department Transfer.
- Work Location Change.
- Reporting Manager Change.
- Legal Entity Transfer.

## Transfer Workflow

Manager / HR raises request.

Required approvals are completed.

Transfer becomes effective.

Employee assignment history is updated.

Employee's active organizational assignment changes.

Applicable shift, attendance, leave and payroll assignments are reviewed.

Transfer letter is generated if required.

## Critical Integration

A transfer may affect:

- Branch access scope.
- Department reporting.
- Shift policies.
- Holiday calendars.
- Leave policy assignments.
- Payroll group.
- Salary structure.
- Legal-entity obligations.

Do not automatically copy every old policy to the new location.

Validate applicable policies at the effective transfer date.

## Important Rules

- Validate legal entity and tenant.
- Prevent reporting hierarchy cycles.
- Prevent overlapping employment assignments.
- Preserve transfer history.
- Respect attendance and payroll finalized periods.
- Require controlled legal-entity changes.
- Do not move employee history to a different tenant.

---

# 19. MODULE 15 – EMPLOYEE ASSET MANAGEMENT

## Objective

Track assets issued to employees.

## Asset Register

Columns:

- Asset Code.
- Asset Name.
- Asset Category.
- Serial Number.
- Legal Entity.
- Branch.
- Condition.
- Assignment Status.
- Assigned Employee.

## Asset Categories

Examples:

- Laptop.
- Desktop.
- Mobile Phone.
- SIM Card.
- ID Card.
- Office Equipment.
- Accessories.
- Other Company Assets.

Categories must be configurable.

## Asset Master Fields

- Asset Code.
- Asset Name.
- Asset Category.
- Manufacturer.
- Model.
- Serial Number.
- Purchase Date.
- Purchase Value (restricted).
- Legal Entity.
- Branch.
- Asset Status.
- Condition.
- Remarks.

## Asset Status

- AVAILABLE.
- ALLOCATED.
- UNDER_REPAIR.
- LOST.
- DAMAGED.
- RETIRED.

## Asset Allocation

Fields:

- Asset.
- Employee.
- Allocation Date.
- Issued By.
- Condition at Issue.
- Expected Return Date.
- Remarks.
- Acknowledgement.

## Asset Return

Fields:

- Asset.
- Employee.
- Return Date.
- Received By.
- Return Condition.
- Damage Details.
- Remarks.

## Requirements

- Unique asset codes.
- Prevent simultaneous allocation of the same asset to multiple employees.
- Maintain complete allocation history.
- Support employee acknowledgement.
- Support damage/loss tracking.
- Support asset return during resignation.
- Generate asset handover/return acknowledgements.
- Integrate with Phase 2 onboarding checklists.
- Integrate with exit clearance.
- Enforce tenant and legal-entity access.

Do not build full procurement, inventory accounting, or depreciation modules in this phase.

---

# 20. MODULE 16 – RESIGNATION MANAGEMENT

## Objective

Allow employees to resign through ESS.

## Employee Resignation Form

Fields:

- Resignation Date.
- Proposed Last Working Date.
- Resignation Reason.
- Notice Period.
- Remarks.
- Supporting Attachment (optional).

## Resignation Workflow

Employee submits resignation.

Reporting Manager reviews.

HR reviews.

Management approves if required.

Last working date is finalized.

Notice period begins or is recorded according to policy.

Exit process is initiated.

## Resignation Status

- DRAFT.
- SUBMITTED.
- PENDING_APPROVAL.
- APPROVED.
- REJECTED.
- WITHDRAWN.
- EXIT_IN_PROGRESS.
- EXIT_COMPLETED.

## Requirements

- Use existing ESS.
- Use Phase 0 workflow engine.
- Prevent duplicate active resignations.
- Support authorized withdrawal.
- Support configurable resignation reasons.
- Maintain resignation history.
- Notify relevant stakeholders.
- Do not immediately deactivate employee accounts on resignation submission.

---

# 21. MODULE 17 – NOTICE PERIOD MANAGEMENT

## Objective

Calculate and track notice periods.

## Notice Period Policy

Fields:

- Policy Name.
- Employment Type.
- Employee Category.
- Probation Status.
- Notice Duration.
- Notice Calculation Method.
- Holiday/Weekly Off Treatment.
- Waiver Allowed.
- Buyout Allowed.
- Approval Workflow.
- Effective Date.

## Notice Period Calculation

Calculate:

- Notice Start Date.
- Required Notice Duration.
- Proposed Last Working Date.
- Approved Last Working Date.
- Notice Shortfall.
- Waived Days.
- Buyout/Recovery Information, where applicable.

## Requirements

- Version notice policies.
- Use effective-dated employment rules.
- Support probation-specific notice periods.
- Support notice waiver approval.
- Support notice extension.
- Preserve history.
- Integrate authorized financial adjustments with Phase 4 settlement.

Do not hardcode a universal notice period.

---

# 22. MODULE 18 – EMPLOYEE EXIT MANAGEMENT

## Objective

Manage the complete employee exit process.

## Exit Dashboard

Display:

- Active Resignations.
- Employees Serving Notice.
- Pending Handover.
- Pending Asset Return.
- Pending HR Clearance.
- Pending Finance Clearance.
- Exit Completed.

## Exit Checklist Configuration

Each tenant should configure its exit checklist.

Example checklist:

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

## Exit Checklist Task

Fields:

- Task Name.
- Responsible Role.
- Mandatory/Optional.
- Required Evidence.
- Approval Requirement.
- Due Date Rule.
- Status.

## Exit Workflow

Employee resignation approved.

Exit instance created.

Tasks assigned.

Department handover completed.

Assets returned.

IT clearance completed.

HR clearance completed.

Finance clearance completed.

Phase 4 settlement processed.

Letters generated.

Employee exit completed.

## Exit Status

- NOT_STARTED.
- IN_PROGRESS.
- PENDING_CLEARANCE.
- PENDING_SETTLEMENT.
- READY_TO_COMPLETE.
- COMPLETED.
- CANCELLED.

## Important Rules

- Mandatory clearances must be completed.
- Asset returns must be validated.
- Pending payroll obligations must be reviewed.
- Preserve complete clearance history.
- Do not automatically mark finance clearance complete.
- Do not automatically finalize settlement.
- Do not delete employee records on exit.
- Employee employment status changes only through authorized completion.
- Account deactivation follows configurable access policy.

Reuse the Phase 2 onboarding checklist architecture where possible.

Use separate lifecycle rules for exit.

---

# 23. MODULE 19 – FULL & FINAL SETTLEMENT INTEGRATION

## Objective

Connect employee exit processing to Phase 4 Full & Final Settlement.

Do not create a second settlement engine.

## Settlement Inputs

- Last Working Date.
- Final Attendance.
- Unpaid Leave.
- Approved Overtime.
- Leave Encashment.
- Pending Salary.
- Arrears.
- Outstanding Advances.
- Loan Recoveries.
- Notice Period Recovery.
- Approved Asset Recovery.
- Other Authorized Adjustments.

## Integration Workflow

Exit clearance reaches finance stage.

HR confirms last working date.

Payroll retrieves approved exit inputs.

Phase 4 settlement engine calculates final amount.

Finance reviews and approves.

Settlement is finalized.

Payment is recorded or reconciled.

Exit module receives settlement status.

## Rules

- Preserve finalized payroll records.
- Prevent duplicate settlement runs.
- Do not process unauthorized recoveries.
- Maintain settlement approval history.
- Respect statutory and contractual requirements.
- Handle settlement corrections through approved adjustments.

---

# 24. EXIT LETTERS & CERTIFICATES

Reuse Phase 2 HR Letter templates and generation services.

Support:

- Resignation Acceptance Letter.
- Notice Period Confirmation.
- Relieving Letter.
- Experience Certificate.
- No Dues / Clearance Certificate.
- Other Configured Exit Documents.

## Letter Generation

Use verified employee employment history.

Fields may include:

- Employee Name.
- Employee ID.
- Legal Entity.
- Designation.
- Date of Joining.
- Last Working Date.
- Authorized Signatory.
- Issue Date.

Generated letters must preserve the values and template version used during issuance.

Do not generate an official final relieving letter before its configured release conditions are met.

---

# 25. EMPLOYEE SELF-SERVICE INTEGRATION

Extend existing ESS.

## My Applications

Show recruitment applications where the application user is securely linked to a candidate identity.

Do not expose candidate data merely because email addresses match.

## My Career

Display:

- Employment history.
- Promotion history.
- Transfer history.
- Confirmation information.
- Authorized HR letters.

## My Assets

Display:

- Allocated assets.
- Allocation dates.
- Expected return dates.
- Asset acknowledgements.
- Asset return requests.

## My Resignation

Allow:

- Submit resignation.
- View resignation status.
- View notice period.
- Request authorized withdrawal.
- Track approvals.

## My Exit

Display:

- Exit tasks.
- Handover status.
- Asset return requirements.
- Clearance progress.
- Final settlement status where authorized.
- Released exit documents.

Keep ESS simple and mobile-friendly.

---

# 26. DATABASE DESIGN

Inspect existing Phase 0–4 database schema.

Reuse:

- tenants
- employees
- employee_employments
- employee_assignments
- employee_history
- legal_entities
- branches
- departments
- designations
- job_grades
- user_accounts
- workflow_definitions
- workflow_instances
- hr_letter_templates
- document_metadata
- onboarding_templates
- payroll_runs
- salary_revisions
- final_settlements
- audit_logs

Use actual existing table names where different.

## Proposed New Entities

### Recruitment

- manpower_requisitions
- manpower_requisition_approvals
- job_openings
- recruitment_pipeline_definitions
- recruitment_pipeline_versions
- recruitment_pipeline_stages
- candidates
- candidate_applications
- candidate_stage_history
- candidate_documents
- recruitment_sources
- recruitment_activity_logs

### Interviews

- interview_rounds
- interview_schedules
- interview_interviewers
- interview_scorecard_templates
- interview_scorecard_criteria
- interview_evaluations
- interview_evaluation_scores

### Assessments

- recruitment_assessments
- candidate_assessment_assignments
- candidate_assessment_results

### Offers

- candidate_selections
- job_offers
- job_offer_versions
- candidate_employee_links

### Employee Lifecycle

- probation_reviews
- probation_extensions
- employee_confirmations
- promotion_requests
- transfer_requests
- employment_change_requests

### Assets

- asset_categories
- assets
- asset_allocations
- asset_returns
- asset_condition_history
- asset_acknowledgements

### Exit

- resignation_requests
- notice_period_policies
- notice_period_policy_versions
- notice_period_adjustments
- employee_exit_instances
- exit_checklist_templates
- exit_checklist_versions
- exit_tasks
- exit_clearances
- exit_handover_records

These are proposed logical entities.

Do not create duplicates when existing services or entities already satisfy the requirements.

## Database Requirements

- Tenant ID on all tenant-owned records.
- UUID identifiers.
- Tenant-aware foreign keys.
- Appropriate unique constraints.
- Effective-dated employment changes.
- Versioned workflows and templates.
- Immutable approval history.
- Idempotent lifecycle processing.
- Proper indexes.
- Flyway migrations.
- Controlled state transitions.
- Audit history.
- Strict tenant isolation.

---

# 27. BACKEND API REQUIREMENTS

Follow existing API conventions.

Suggested prefix:

`/api/v1/tenant/`

## Recruitment APIs

- GET/POST /manpower-requests
- GET/PATCH /manpower-requests/{id}
- GET/POST /job-openings
- GET/PATCH /job-openings/{id}
- GET/POST /candidates
- GET/PATCH /candidates/{id}
- GET/POST /candidate-applications
- GET /candidate-applications/{id}
- POST /candidate-applications/{id}/stage-transition
- GET /recruitment-pipelines
- POST /recruitment-pipelines

## Interview APIs

- GET/POST /interviews
- GET /interviews/{id}
- POST /interviews/{id}/reschedule
- POST /interviews/{id}/cancel
- POST /interviews/{id}/evaluations
- GET /interviews/{id}/evaluations

## Assessment APIs

- GET/POST /recruitment-assessments
- POST /candidate-assessments
- POST /candidate-assessments/{id}/result

## Offer APIs

- GET/POST /job-offers
- GET /job-offers/{id}
- POST /job-offers/{id}/submit
- POST /job-offers/{id}/release
- POST /job-offers/{id}/response
- POST /candidate-applications/{id}/convert-to-employee

## Employee Lifecycle APIs

- GET/POST /probation-reviews
- POST /probation-reviews/{id}/submit
- GET/POST /promotion-requests
- GET/POST /transfer-requests
- GET /employees/{id}/lifecycle-history

## Asset APIs

- GET/POST /assets
- GET/PATCH /assets/{id}
- GET/POST /asset-allocations
- POST /asset-allocations/{id}/return
- GET /employees/{id}/assets

## Resignation APIs

- GET/POST /resignations
- GET /resignations/{id}
- POST /resignations/{id}/submit
- POST /resignations/{id}/withdraw

## Exit APIs

- GET/POST /employee-exits
- GET /employee-exits/{id}
- GET /employee-exits/{id}/tasks
- POST /employee-exits/{id}/tasks/{taskId}/actions
- POST /employee-exits/{id}/complete
- GET /employee-exits/{id}/settlement-status

Use existing workflow APIs for approval actions.

## ESS APIs

- GET /me/career
- GET /me/assets
- GET /me/resignations
- POST /me/resignations
- GET /me/exit-status
- GET /me/exit-documents

## API Standards

- Request validation.
- Tenant isolation.
- Record-level authorization.
- Clear DTOs.
- Consistent error handling.
- Server-side filtering.
- Pagination.
- Sorting.
- Proper transaction handling.
- Idempotency.
- Audit events.
- OpenAPI documentation.

Do not expose database entities directly.

---

# 28. ROLES & PERMISSIONS

Extend existing permissions.

## Recruitment

- recruitment.requisition.view
- recruitment.requisition.create
- recruitment.requisition.manage
- recruitment.job.manage
- recruitment.candidate.view
- recruitment.candidate.manage
- recruitment.pipeline.manage
- recruitment.interview.schedule
- recruitment.interview.evaluate
- recruitment.offer.create
- recruitment.offer.approve
- recruitment.offer.release

## Employee Lifecycle

- employee.probation.view
- employee.probation.review
- employee.confirmation.manage
- employee.promotion.create
- employee.promotion.approve
- employee.transfer.create
- employee.transfer.approve

## Asset Management

- asset.view
- asset.create
- asset.update
- asset.allocate
- asset.return
- asset.clearance.manage

## Resignation & Exit

- employee.resignation.create
- employee.resignation.view
- employee.resignation.manage
- employee.notice.manage
- employee.exit.view
- employee.exit.manage
- employee.exit.clearance.approve
- employee.exit.complete

## Reports

- recruitment.report.view
- lifecycle.report.view
- asset.report.view
- exit.report.view

## Permission Requirements

- Use existing Phase 0 role and permission architecture.
- Enforce legal entity, branch, department and record scopes.
- Protect candidate salary expectations and compensation offers.
- Restrict confidential interview evaluations.
- Prevent unauthorized employee history modifications.
- Ensure employees access only their own authorized records.
- Prevent cross-tenant document access.
- Separate HR, Finance and IT clearance responsibilities.

---

# 29. FRONTEND UX/UI REQUIREMENTS

Follow the existing ERP design system.

## Recruitment Dashboard

Show:

- KPI Cards.
- Recruitment Pipeline.
- Upcoming Interviews.
- Pending Approvals.
- Recent Candidates.
- Vacancy Summary.

## Candidate Directory

Use a compact searchable table.

Candidate profile should have tabs:

- Overview.
- Applications.
- Resume & Documents.
- Interviews.
- Assessments.
- Evaluations.
- Offers.
- Activity History.

## Recruitment Pipeline

Use a Kanban-style pipeline where practical.

Provide a list view as an accessible alternative.

Avoid forcing drag-and-drop for essential recruitment actions.

## Employee Lifecycle

Use consistent list screens for:

- Probation Reviews.
- Promotions.
- Transfers.
- Resignations.
- Exit Processing.

## Employee Exit Detail

Use a clear progress tracker:

Resignation → Notice → Handover → Assets → Clearance → Settlement → Completion.

Show responsible users and incomplete tasks.

## Asset Management

Use:

- Asset summary cards.
- Asset list.
- Allocation history.
- Employee allocation.
- Return workflow.
- Clearance status.

## General UX Rules

- Reuse existing components.
- Use compact forms.
- Avoid long unstructured forms.
- Use step-based workflows where helpful.
- Provide clear status labels.
- Show approval history.
- Use actual backend APIs.
- Handle loading and empty states.
- Maintain mobile responsiveness.
- Respect permissions.
- Avoid duplicate navigation and screens.

---

# 30. REQUIRED DEVELOPMENT ORDER

Implement Phase 5 in the following stages.

## Stage 1 – Existing Project Analysis

Inspect all Phase 0–4 modules.

Identify reusable services and integration points.

Prepare the implementation checklist.

## Stage 2 – Recruitment Foundation

Develop:

- Manpower Requisition.
- Job Openings.
- Recruitment Source Master.
- Recruitment Pipeline Definitions.
- Recruitment Dashboard Foundation.

## Stage 3 – Candidate Management & ATS

Develop:

- Candidate Directory.
- Candidate Profile.
- Applications.
- Pipeline Stages.
- Candidate History.
- Stage Transitions.

## Stage 4 – Interviews & Evaluations

Develop:

- Interview Scheduling.
- Interview Rounds.
- Scorecard Templates.
- Interview Evaluation.
- Candidate Assessments.

## Stage 5 – Selection, Offers & Conversion

Develop:

- Candidate Selection.
- Offer Approval.
- Offer Letter Generation.
- Offer Response Tracking.
- Candidate-to-Employee Conversion.
- Onboarding Integration.

## Stage 6 – Probation & Confirmation

Develop:

- Probation Policy Integration.
- Reviews.
- Extensions.
- Confirmations.
- Letters.
- Notifications.

## Stage 7 – Promotions & Transfers

Develop:

- Promotion Requests.
- Transfer Requests.
- Approvals.
- Effective-dated Employee Updates.
- Salary Revision Integration.
- Employment History.

## Stage 8 – Asset Management

Develop:

- Asset Categories.
- Asset Register.
- Asset Allocation.
- Asset Return.
- Asset History.
- Onboarding Integration.

## Stage 9 – Resignation & Notice Period

Develop:

- Resignation Submission.
- Resignation Approvals.
- Notice Period Calculation.
- Waiver/Extension Requests.
- ESS Integration.

## Stage 10 – Exit & Clearance

Develop:

- Exit Templates.
- Exit Checklist.
- Handover.
- IT Clearance.
- Asset Clearance.
- HR Clearance.
- Finance Clearance.
- Exit Completion.

## Stage 11 – Payroll Settlement Integration

Develop:

- Exit-to-Payroll Integration.
- Settlement Inputs.
- Settlement Status.
- Exit Documents.
- Final Employment Status Update.

## Stage 12 – Reports & Final QA

Develop:

- Recruitment Reports.
- Employee Lifecycle Reports.
- Asset Reports.
- Exit Reports.
- HR Dashboard Updates.
- Cross-module Integration Tests.
- Tenant Isolation Tests.
- Authorization Tests.
- Phase 0–4 Regression Tests.

---

# 31. CRITICAL TEST SCENARIOS

Create automated tests covering at least:

1. Client A cannot access Client B recruitment records.
2. A manager cannot approve unauthorized requisitions.
3. A job opening cannot exceed approved manpower without authorization.
4. Candidate submits applications to multiple jobs.
5. Candidate duplicates are detected correctly.
6. Candidate stage transitions follow pipeline rules.
7. Candidate interview is rescheduled.
8. Unauthorized interviewer cannot access evaluations.
9. Interview scorecards use the correct rating scheme.
10. Candidate selection requires configured approvals.
11. Released offers preserve their version.
12. Accepted offer converts to employee only once.
13. Candidate-to-employee conversion preserves candidate history.
14. Employee onboarding starts using existing Phase 2 infrastructure.
15. Probation review is submitted and approved.
16. Probation extension preserves previous dates.
17. Employee confirmation updates the correct employment status.
18. Promotion updates effective-dated designation history.
19. Promotion requiring salary change uses Phase 4 salary revision.
20. Employee branch transfer updates assignment history.
21. Transfer does not corrupt finalized attendance.
22. Legal-entity transfer validates payroll implications.
23. Transfer cannot create a circular manager relationship.
24. An asset cannot be allocated to two employees simultaneously.
25. Asset return preserves allocation history.
26. Employee resignation follows configured approval workflow.
27. Employee cannot create duplicate active resignation requests.
28. Notice period is calculated using the applicable policy.
29. Notice waiver requires authorized approval.
30. Mandatory exit tasks block exit completion.
31. Pending asset return blocks clearance where configured.
32. Finance clearance does not automatically finalize payroll settlement.
33. Full & Final settlement cannot be duplicated.
34. Exit completion updates employee status correctly.
35. Employee account deactivation follows configured policy.
36. Employee can access only authorized exit documents.
37. HR users are restricted to authorized branches.
38. Sensitive offer compensation data is protected.
39. Reports respect tenant and organization scopes.
40. Background jobs preserve tenant context.
41. Existing Phase 0–4 functionality remains operational.

---

# 32. PHASE 5 COMPLETION CHECKLIST

- [ ] Recruitment Dashboard.
- [ ] Manpower Requisition.
- [ ] Manpower Approval.
- [ ] Job Opening Management.
- [ ] Recruitment Pipeline Configuration.
- [ ] Candidate Management.
- [ ] Candidate Applications.
- [ ] ATS Pipeline.
- [ ] Interview Scheduling.
- [ ] Interview Scorecards.
- [ ] Candidate Assessments.
- [ ] Candidate Selection.
- [ ] Offer Management.
- [ ] Offer Letter Generation.
- [ ] Candidate-to-Employee Conversion.
- [ ] Onboarding Integration.
- [ ] Probation Management.
- [ ] Employee Confirmation.
- [ ] Promotion Management.
- [ ] Employee Transfers.
- [ ] Employment History Integration.
- [ ] Salary Revision Integration.
- [ ] Asset Register.
- [ ] Asset Allocation.
- [ ] Asset Return.
- [ ] Resignation Management.
- [ ] Notice Period Management.
- [ ] Exit Checklist Configuration.
- [ ] Exit Clearance.
- [ ] Full & Final Settlement Integration.
- [ ] Relieving & Experience Letters.
- [ ] Employee Self-Service Integration.
- [ ] Recruitment Reports.
- [ ] Employee Lifecycle Reports.
- [ ] Asset Reports.
- [ ] Exit Reports.
- [ ] Tenant Isolation Tests.
- [ ] Permission Tests.
- [ ] Database Migrations.
- [ ] Phase 0–4 Regression Tests.

Do not mark the phase complete while critical workflows remain broken or untested.

---

# 33. FINAL AI AGENT INSTRUCTIONS

Begin by thoroughly inspecting the completed Phase 0, Phase 1, Phase 2, Phase 3 and Phase 4 implementations.

Before writing code:

1. Review existing modules.
2. Identify shared services.
3. Inspect database entities.
4. Identify existing lifecycle functionality.
5. Review document and letter templates.
6. Review onboarding workflows.
7. Review employee employment history.
8. Review payroll settlement APIs.
9. Review frontend design patterns.
10. Prepare an implementation checklist mapped to actual project files.

Then develop Phase 5 stage by stage.

For each stage:

1. Inspect existing code.
2. Define required changes.
3. Create necessary database migrations.
4. Implement backend services and APIs.
5. Implement frontend screens.
6. Integrate existing workflows and services.
7. Add validation and authorization.
8. Add audit logging.
9. Write tests.
10. Run builds and regression tests.
11. Fix identified issues.
12. Provide a completion report.

Report:

- Completed functionality.
- Created files.
- Modified files.
- Database migrations.
- Implemented APIs.
- Completed screens.
- Tests executed.
- Remaining issues.
- Next stage.

Do not implement Phase 6 Performance Management, Phase 7 Training/Discipline/Grievances, or Phase 8 Engagement/Advanced Analytics during this task.

## Expected Final Outcome

A fully integrated Recruitment and Employee Lifecycle Management module supporting:

**Recruitment → Hiring → Offer → Employee Creation → Onboarding → Probation → Confirmation → Promotion/Transfer → Asset Management → Resignation → Notice Period → Exit Clearance → Full & Final Settlement → Employee Exit.**

The same product must support multiple tenants with configurable recruitment pipelines, approval workflows, employee policies, and organizational structures.

Maintain strict tenant isolation, consistent UI/UX, accurate employment history, and seamless integration with the existing HR ERP.

**Complete Phase 5 without breaking the functionality delivered in Phases 0–4.**
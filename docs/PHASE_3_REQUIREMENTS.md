# HR MANAGEMENT ERP
## PHASE 3 – ATTENDANCE, SHIFT, HOLIDAY & LEAVE MANAGEMENT
### Complete AI Agent Development Prompt

**Project:** Multi-Tenant HR Management ERP  
**Phase:** 3 – Time, Attendance & Leave  
**Previous Phases:** Phase 0, Phase 1 and Phase 2  
**Technology:** Java Spring Boot + React + TypeScript + PostgreSQL  
**Deployment:** Shared SaaS + Dedicated Client Deployments  
**Initial Market:** India, expansion-ready

---

# 1. YOUR ROLE

Act as a Senior HRMS Product Architect, Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, Security Engineer, and UI/UX Designer.

Develop Phase 3 of our existing HR Management ERP.

Your responsibility is to implement a configurable, production-oriented Attendance, Shift, Holiday, and Leave Management system.

**Before changing any code, inspect the existing application and understand the functionality developed in Phases 0, 1, and 2.**

Do not develop a separate application.

Do not rewrite completed modules unnecessarily.

## Mandatory development rules

1. Reuse existing multi-tenant architecture.
2. Reuse employee records and employment assignments.
3. Reuse legal entity, branch, department, and designation masters.
4. Reuse existing authentication and roles.
5. Reuse existing permissions and organizational data scopes.
6. Reuse the existing workflow engine.
7. Reuse notifications and reminders.
8. Reuse employee self-service screens and navigation.
9. Reuse audit logging and existing UI components.
10. Reuse the existing tenant configuration engine.
11. Do not duplicate database entities or APIs.
12. Maintain strict tenant isolation.
13. Support client-specific policies through configuration.
14. Build actual working frontend/backend functionality.
15. Do not use mock attendance or leave records in production screens.
16. Do not implement payroll processing in this phase.
17. Ensure historical attendance and leave records remain accurate when policies change.

---

# 2. BUSINESS OBJECTIVE

Build a flexible system that can handle different attendance and leave requirements for different client organizations.

## Example Client A – IT Company

- Flexible working hours.
- Monday–Friday working schedule.
- Optional remote work.
- 15-minute late grace.
- Monthly leave accrual.
- Manager approval for leave.
- Attendance regularization allowed.

## Example Client B – Educational Institution

- Fixed working hours.
- Monday–Saturday workweek.
- Public holidays and institution holidays.
- Faculty-specific schedules.
- Separate leave policies for teaching and administrative staff.
- Department Head → HR leave approval.

## Example Client C – Retail Business

- Rotational shifts.
- Multiple working locations.
- Overnight shifts.
- Rotational weekly offs.
- Overtime eligibility based on employee category.
- Store Manager approval.

These are examples.

Every rule must be configurable through tenant settings, policies, work calendars, shift definitions, and assignments.

Do not hardcode these examples as permanent business rules.

---

# 3. PHASE 3 MODULES

Develop:

1. Holiday Calendar Management.
2. Workweek & Weekly Off Management.
3. Shift Master.
4. Shift Scheduling.
5. Employee Shift Assignment.
6. Attendance Policy Configuration.
7. Attendance Punch Management.
8. Daily Attendance Processing.
9. Attendance Regularization.
10. Attendance Approval & Finalization.
11. Leave Type Management.
12. Leave Policy Configuration.
13. Leave Allocation & Accrual.
14. Leave Balance Management.
15. Leave Application & Approval.
16. Leave Cancellation.
17. Overtime Management.
18. Compensatory Off Management.
19. ESS Attendance & Leave.
20. Attendance & Leave Reporting.

Use a shared Time & Attendance domain where practical, but preserve clear boundaries between scheduling, raw punches, calculated attendance, leave, and overtime.

---

# 4. NAVIGATION STRUCTURE

Integrate with the existing ERP sidebar.

Suggested navigation:

TIME & ATTENDANCE
- Attendance Overview
- Daily Attendance
- Attendance Calendar
- Shift Schedule
- Regularization Requests
- Overtime Requests

LEAVE MANAGEMENT
- Leave Dashboard
- Leave Applications
- Leave Calendar
- Leave Balances
- Leave Adjustments

CONFIGURATION
- Shift Master
- Work Calendars
- Holiday Calendars
- Attendance Policies
- Leave Types
- Leave Policies
- Overtime Policies

REPORTS
- Attendance Reports
- Leave Reports
- Overtime Reports

EMPLOYEE SELF-SERVICE
- My Attendance
- My Schedule
- My Leave
- My Leave Balance
- My Requests
- My Calendar

Only show authorized and enabled modules.

Avoid duplicating existing menus.

---

# 5. HOLIDAY CALENDAR MANAGEMENT

## Objective

Allow each tenant to configure company-specific holiday calendars.

## Holiday Calendar List

Display:

- Calendar Name.
- Calendar Code.
- Country.
- State/Region.
- Applicable Legal Entity.
- Applicable Branch.
- Calendar Year.
- Active Status.
- Actions.

## Create Holiday Calendar

Fields:

- Calendar Name.
- Calendar Code.
- Year.
- Country.
- State.
- Applicable branches.
- Description.
- Status.

## Add Holidays

Fields:

- Holiday Name.
- Holiday Date.
- Holiday Type.
- Full Day / Half Day.
- Optional / Mandatory.
- Applicable Scope.
- Description.

Suggested holiday types:

- National Holiday.
- Regional Holiday.
- Company Holiday.
- Optional Holiday.
- Special Holiday.

## Requirements

- Support different calendars for different branches.
- Support multiple holiday calendars per tenant.
- Allow calendar duplication for a new year.
- Prevent unintended duplicate holidays.
- Support optional holidays.
- Allow employee-specific holiday-calendar assignments where needed.
- Support holiday applicability based on effective dates.
- Do not automatically overwrite holidays already used in finalized attendance.
- Support holidays falling on weekly offs.
- Define configurable rules for holiday and weekly-off overlap.
- Support eligible employees choosing optional holidays within policy limits.

Use explicit country/region configuration.

Do not hardcode Indian holiday lists.

---

# 6. WORKWEEK & WEEKLY OFF MANAGEMENT

## Objective

Support different working-day structures across organizations.

## Work Calendar Configuration

Fields:

- Work Calendar Name.
- Calendar Code.
- Working Days.
- Weekly Off Days.
- Effective From.
- Effective To.
- Applicable Branch.
- Applicable Employee Category.
- Status.

Examples:

IT Company:

Monday–Friday working, Saturday/Sunday off.

Educational Institution:

Monday–Saturday working, Sunday off.

Retail:

Rotational weekly offs.

## Requirements

- Fixed weekly offs.
- Rotational weekly offs.
- Alternate Saturday rules.
- Custom weekly off patterns.
- Different workweek patterns by branch.
- Different workweek patterns by employee category.
- Effective-dated assignments.
- Exceptions for individual dates.
- Working calendar preview.

Do not assume Saturday and Sunday are always weekends.

---

# 7. SHIFT MANAGEMENT

## Objective

Build configurable shift definitions.

## Shift Master Screen

Columns:

- Shift Code.
- Shift Name.
- Shift Type.
- Start Time.
- End Time.
- Expected Hours.
- Break Duration.
- Applicable Scope.
- Status.

## Create/Edit Shift

Fields:

- Shift Name.
- Shift Code.
- Shift Type.
- Start Time.
- End Time.
- Break Rules.
- Expected Working Hours.
- Grace Time.
- Applicable Policy.
- Applicable Organization.
- Active Status.

## Shift Types

Support:

1. Fixed Shift.
2. Flexible Shift.
3. Rotational Shift.
4. Overnight Shift.
5. Split Shift.

## Example

| Shift | Start | End |
|---|---|---|
| General | 09:00 | 18:00 |
| Morning | 06:00 | 14:00 |
| Evening | 14:00 | 22:00 |
| Night | 22:00 | 06:00 |
| Flexible | Configured window | Configured window |

These are examples only.

## Shift Rules

- Define expected working hours.
- Support paid and unpaid breaks.
- Support clock-in allowance windows.
- Support clock-out allowance windows.
- Support overnight boundary logic.
- Support minimum rest between shifts, where configured.
- Prevent conflicting assigned shifts unless explicitly permitted.
- Validate applicable legal and policy constraints.

## Overnight Shift Example

Employee shift:

22:00 on Monday to 06:00 on Tuesday.

Do not split this into two unrelated attendance days.

Associate worked hours with the correct scheduled shift and attendance work date.

Use timezone-aware timestamps.

---

# 8. SHIFT SCHEDULING & ASSIGNMENT

## Objective

Assign employee shifts and work schedules.

## Shift Schedule Screen

Provide:

- Day view.
- Week view.
- Month view.
- Employee filter.
- Department filter.
- Branch filter.
- Shift filter.

## Assignment Methods

### Individual Assignment

Select:

- Employee.
- Shift.
- Date or Date Range.
- Applicable Work Calendar.
- Reason/Remarks.

### Bulk Assignment

Select:

- Legal entity.
- Branch.
- Department.
- Employees.
- Shift.
- Date range.

### Recurring Assignment

Support:

- Weekly recurrence.
- Rotational schedules.
- Effective start/end dates.

## Requirements

- Store actual resolved employee schedules.
- Prevent schedule conflicts.
- Allow authorized shift changes.
- Preserve historical schedules.
- Support shift swaps as a future or optional workflow.
- Use effective-dated employment assignments.
- Handle employee transfers and department changes.
- Preview schedule conflicts before saving.

## Important

A change in today's shift configuration must not silently change previously finalized attendance.

---

# 9. ATTENDANCE POLICY MANAGEMENT

## Objective

Build a configurable Attendance Policy engine.

## Attendance Policy Master

Fields:

- Policy Name.
- Policy Code.
- Description.
- Applicable Legal Entity.
- Applicable Branch.
- Applicable Employee Category.
- Effective Date.
- Status.

## Configurable Rules

### Working Hours

- Required daily hours.
- Required half-day hours.
- Minimum full-day hours.
- Break deduction rules.

### Late Arrival

- Grace minutes.
- Late threshold.
- Repeated lateness rules.
- Late-to-half-day conversion if supported by policy.

### Early Departure

- Grace minutes.
- Early-out threshold.
- Required approval rules.

### Missing Punches

- Missing punch detection.
- Missing punch correction availability.
- Correction deadline.
- Approval workflow.

### Attendance Status Rules

Support calculated statuses such as:

- PRESENT.
- ABSENT.
- HALF_DAY.
- WEEKLY_OFF.
- HOLIDAY.
- ON_LEAVE.
- INCOMPLETE.
- NOT_SCHEDULED.

Track exceptions separately:

- LATE.
- EARLY_OUT.
- MISSING_IN.
- MISSING_OUT.
- UNDER_HOURS.
- OVERTIME_CANDIDATE.

One employee may be PRESENT and LATE on the same day.

Do not use mutually exclusive statuses for independent attendance exceptions.

## Policy Versioning

- Version all significant rules.
- Store effective dates.
- Maintain policy history.
- Prevent changes from retroactively modifying finalized attendance.
- Allow controlled recalculation for open attendance periods.

---

# 10. ATTENDANCE PUNCH MANAGEMENT

## Objective

Capture attendance events from multiple sources.

## Supported Sources

- Web punch.
- Mobile punch.
- Manual HR entry.
- Biometric device import.
- CSV/Excel import.
- External integration API.

GPS or face recognition should be optional future capabilities, not prerequisites for this phase.

## Raw Punch Record

Each event must include:

- Tenant.
- Employee.
- Source.
- Punch Type.
- Timestamp.
- Device/Source Identifier.
- Imported/Recorded By.
- Idempotency Reference.
- Processing Status.

## Punch Types

- IN.
- OUT.
- UNKNOWN, when imported source does not provide direction.

Do not assume imported device records always have a correct IN/OUT flag.

## Critical Architecture

Separate:

1. Raw attendance events.
2. Normalized punches.
3. Shift association.
4. Calculated attendance.
5. Approved corrections.

Raw punch data must remain immutable.

Corrections should create audited adjustments, not overwrite the original event.

## Duplicate Handling

Handle:

- Repeated biometric device events.
- Repeated imports.
- Network retries.
- Duplicate punch IDs.
- Near-duplicate timestamps according to configurable rules.

Use idempotency and source-specific deduplication.

---

# 11. DAILY ATTENDANCE PROCESSING

## Objective

Calculate attendance using:

- Employee schedule.
- Effective shift.
- Work calendar.
- Holiday calendar.
- Raw punches.
- Approved corrections.
- Attendance policy.
- Approved leave.

## Processing Workflow

1. Identify employee and attendance work date.
2. Resolve employment assignment effective for that date.
3. Resolve work schedule and shift.
4. Identify applicable holiday/weekly off.
5. Load raw attendance events.
6. Apply approved regularizations.
7. Match valid IN/OUT pairs.
8. Calculate gross worked time.
9. Deduct unpaid breaks.
10. Calculate net worked time.
11. Apply grace and working-hour rules.
12. Determine attendance status.
13. Record independent exceptions.
14. Link applicable approved leave.
15. Save calculation details and policy version.
16. Flag unresolved records for HR review.

## Daily Attendance Screen

Columns:

- Employee.
- Employee ID.
- Department.
- Branch.
- Date.
- Shift.
- First IN.
- Last OUT.
- Worked Hours.
- Attendance Status.
- Exceptions.
- Approval Status.
- Actions.

Provide:

- Date selection.
- Branch filters.
- Department filters.
- Employee search.
- Attendance status filters.
- Exception filters.
- Pagination.
- Bulk authorized operations.
- Export.

## Attendance Detail View

Show:

- Scheduled hours.
- Actual punch events.
- Matched punch pairs.
- Break deductions.
- Worked hours.
- Late/early details.
- Applied policy.
- Calculation version.
- Correction history.
- Approval history.

Do not reduce attendance processing to only first punch and last punch; account for multiple punch intervals and breaks.

---

# 12. ATTENDANCE REGULARIZATION

## Objective

Allow authorized corrections for missing or inaccurate attendance.

## ESS Request Form

Fields:

- Attendance Date.
- Correction Type.
- Requested IN/OUT Time.
- Reason.
- Supporting Attachment (optional).
- Remarks.

## Correction Types

- Missing Punch In.
- Missing Punch Out.
- Incorrect Punch Time.
- Attendance Status Review.
- Other Configured Correction.

## Workflow

Employee submits request.

Reporting Manager or configured approver reviews.

HR performs final review if required.

Approved correction is applied.

Attendance is recalculated when the period is open.

Employee receives notification.

## Rules

- Reuse Phase 0 approval engine.
- Use existing HR Request Center where applicable.
- Enforce configurable correction deadlines.
- Prevent duplicate pending requests for the same correction.
- Prevent employees from directly modifying raw punches.
- Require authorization to reopen finalized attendance.
- Record changes, reason, actor and timestamp.

---

# 13. ATTENDANCE PERIOD FINALIZATION

## Objective

Prepare reliable attendance data for future payroll.

## Attendance Period

Define:

- Period Name.
- Legal Entity.
- Start Date.
- End Date.
- Processing Status.
- Approved By.
- Finalized At.

## Statuses

- OPEN.
- PROCESSING.
- READY_FOR_REVIEW.
- FINALIZED.
- REOPENED.

## Finalization Rules

- Flag unresolved punches.
- Flag unapproved correction requests.
- Identify missing shift assignments.
- Identify conflicting leave.
- Generate period summary.
- Require authorized HR review.
- Prevent uncontrolled changes after finalization.
- Maintain a finalized snapshot or reproducible calculation version.
- Support controlled reopen with reason and audit.

This is not payroll processing.

It only prepares trusted attendance results.

---

# 14. LEAVE TYPE MANAGEMENT

## Objective

Allow each tenant to define leave types.

## Examples

- Casual Leave.
- Sick Leave.
- Earned Leave.
- Annual Leave.
- Maternity Leave.
- Paternity Leave.
- Loss of Pay.
- Compensatory Off.
- Other Company-Specific Leave.

Do not hardcode leave entitlement amounts.

## Leave Type Fields

- Code.
- Name.
- Description.
- Paid/Unpaid.
- Balance Tracked.
- Approval Required.
- Supporting Document Required.
- Allow Half Day.
- Allow Carry-Forward.
- Allow Encashment.
- Display Order.
- Active Status.

Leave types must be configurable and tenant-specific.

---

# 15. LEAVE POLICY MANAGEMENT

## Objective

Build a versioned Leave Policy engine.

## Policy Fields

- Policy Name.
- Policy Code.
- Leave Type.
- Applicable Legal Entity.
- Applicable Branch.
- Applicable Employee Category.
- Applicable Employment Type.
- Effective Date.
- Status.

## Policy Configuration

### Entitlement

- Annual entitlement.
- Monthly entitlement.
- Accrual frequency.
- Prorated entitlement.
- Joining-date eligibility.
- Probation eligibility.

### Application Rules

- Minimum leave duration.
- Maximum consecutive leave days.
- Advance notice.
- Backdated application allowance.
- Half-day allowance.
- Supporting document threshold.
- Maximum pending requests.

### Balance Rules

- Opening balance.
- Accrual.
- Carry-forward.
- Carry-forward limit.
- Expiry.
- Negative balance allowance.
- Encashment eligibility.

### Calendar Rules

- Include/exclude weekly offs.
- Include/exclude holidays.
- Sandwich leave rules, where configured.
- Half-day calculation.
- Different employee work schedules.

### Approval Rules

- Required approval workflow.
- Cancellation approval.
- Delegation.
- Escalation.

## Policy Assignment

Support assignment by:

- Legal Entity.
- Branch.
- Department.
- Employee Category.
- Employment Type.
- Individual Employee, where authorized.

Define deterministic policy precedence.

Prevent ambiguous policy assignments.

---

# 16. LEAVE BALANCE ENGINE

## Objective

Maintain accurate leave balances.

Do not store only a manually updated balance number.

Implement a transaction/ledger-based design.

## Leave Ledger Events

Examples:

- OPENING_BALANCE.
- ACCRUAL.
- ALLOCATION.
- APPLICATION_RESERVATION.
- APPROVED_USAGE.
- CANCELLATION_REVERSAL.
- MANUAL_ADJUSTMENT.
- CARRY_FORWARD.
- EXPIRY.
- COMP_OFF_CREDIT.
- ENCASHMENT_DEBIT.

Use a consistent approach to reservations and approved deductions so that a leave request is not charged twice.

## Balance Calculation

For each employee and leave type, maintain auditable values for:

- Opening balance.
- Earned/accrued credits.
- Adjustments.
- Used leave.
- Pending reservations.
- Expired leave.
- Available balance.

## Example

Annual leave:

Opening balance: 10 days.

Accrued: 2 days.

Used: 3 days.

Pending reserved: 1 day.

Available: 8 days.

This is an illustrative calculation.

## Requirements

- Ledger entries should be immutable.
- Adjustments should create compensating entries.
- Accrual jobs must be idempotent.
- Prevent duplicate monthly accrual.
- Preserve original policy version references.
- Handle employee joining and exit dates.
- Handle changes of leave policy.
- Support controlled negative balances.
- Support fractional balances.
- Avoid floating-point errors; use appropriate decimal precision.

---

# 17. LEAVE APPLICATION

## ESS Apply Leave Screen

Fields:

- Leave Type.
- From Date.
- To Date.
- Full Day / Half Day.
- Half-Day Session (if applicable).
- Reason.
- Attachment (if required).

Display:

- Available balance.
- Requested leave days.
- Holidays in range.
- Weekly offs in range.
- Approval flow.
- Remaining projected balance.

## Validation

- Employee eligible for leave type.
- Policy active for selected dates.
- No conflicting approved leave.
- No invalid overlapping requests.
- Balance sufficient, unless negative allowed.
- Supporting document present if required.
- Dates within permitted rules.
- Half-day allowed.
- Notice period rules satisfied.

## Approval Workflow

1. Employee creates draft.
2. Employee submits request.
3. Workflow assigns approvers.
4. Approver reviews.
5. Request approved or rejected.
6. Leave ledger updated consistently.
7. Daily attendance reflects approved leave.
8. Employee notified.

Use the existing Phase 0 workflow engine.

Do not implement separate approval logic in the Leave module.

## Leave Request Status

- DRAFT.
- SUBMITTED.
- PENDING_APPROVAL.
- APPROVED.
- REJECTED.
- CANCELLED.

Handle partial approval only if explicitly supported by the configured workflow.

---

# 18. LEAVE CANCELLATION

## Objective

Allow employees to request cancellation of approved leave.

## Requirements

- Tenant policy determines cancellation eligibility.
- Support full cancellation.
- Support partial cancellation where configured.
- Use cancellation approval workflow if required.
- Reverse leave ledger usage only after authorized cancellation.
- Recalculate affected attendance when period is open.
- Preserve previous request and cancellation history.
- Do not silently change finalized attendance.

Create compensating transactions rather than deleting original leave records.

---

# 19. OVERTIME MANAGEMENT

## Objective

Track overtime separately from standard working hours.

## Overtime Policy

Fields:

- Policy name.
- Applicable employee categories.
- Overtime eligibility.
- Minimum eligible overtime.
- Rounding rules.
- Maximum permitted overtime.
- Prior approval requirement.
- Overtime calculation rule.
- Comp-off eligibility.
- Effective date.

## Overtime Request

Fields:

- Employee.
- Date.
- Requested Start Time.
- Requested End Time.
- Reason.
- Approval workflow.

## Overtime Calculation

Use actual approved attendance and applicable policy.

Support:

- Overtime requested.
- Overtime worked.
- Overtime approved.
- Overtime eligible for compensation.
- Overtime converted to comp-off.

Do not calculate or disburse overtime salary in Phase 3.

Prepare the approved overtime result for future Payroll integration.

---

# 20. COMPENSATORY OFF MANAGEMENT

## Objective

Allow authorized overtime or holiday work to generate compensatory leave.

## Example

Employee works an approved holiday shift.

Eligible overtime is approved.

Applicable policy grants one compensatory leave day.

The system credits the employee's comp-off balance.

## Rules

- Require approved qualifying work.
- Use policy-defined eligibility.
- Prevent duplicate credits for the same qualifying event.
- Set expiry date if configured.
- Track comp-off usage.
- Track balance.
- Preserve transaction history.
- Avoid double compensation through both comp-off and overtime payment unless policy explicitly allows it.

Use leave ledger infrastructure where possible.

---

# 21. EMPLOYEE SELF-SERVICE

Extend the existing Phase 2 ESS portal.

## My Attendance

Display:

- Today's shift.
- Today's attendance status.
- First IN.
- Last OUT.
- Worked hours.
- Late/early exceptions.
- Punch history.

Actions:

- Punch In.
- Punch Out.
- Request Regularization.
- View Attendance Calendar.

Show punch actions only when permitted by policy.

## My Schedule

Display:

- Assigned shifts.
- Weekly offs.
- Holidays.
- Upcoming schedule.
- Work location.

## My Leave

Display:

- Leave balance summary.
- Apply Leave.
- My Applications.
- Pending Approvals.
- Approved Leave.
- Rejected Leave.
- Cancellation Requests.
- Leave History.

## My Calendar

Use one calendar to display:

- Shifts.
- Weekly offs.
- Holidays.
- Approved leave.
- Attendance status.

Ensure colors and labels are consistent.

---

# 22. MANAGER & HR APPROVAL INTEGRATION

Extend existing approval inbox.

Managers should be able to review:

- Leave requests.
- Attendance corrections.
- Overtime requests.
- Comp-off requests.
- Leave cancellation requests.

## Approval screen

Display:

- Employee.
- Department.
- Branch.
- Request type.
- Date range.
- Reason.
- Applicable policy.
- Relevant attendance/leave balance.
- Approval history.

Actions:

- Approve.
- Reject.
- Add remarks.

Apply role and organizational scope checks.

Never authorize an approval solely because a user knows a request ID.

---

# 23. REPORTS & ANALYTICS

## Attendance Reports

- Daily Attendance.
- Monthly Attendance.
- Late Arrival.
- Early Departure.
- Missing Punch.
- Absence.
- Shift-wise Attendance.
- Branch-wise Attendance.
- Department-wise Attendance.
- Overtime Summary.

## Leave Reports

- Leave Balance.
- Leave Utilization.
- Leave Application History.
- Pending Leave Approvals.
- Leave by Department.
- Leave by Branch.
- Leave Accrual.
- Carry-Forward and Expiry.
- Comp-Off Balance.

## Dashboard KPIs

- Present Today.
- Absent Today.
- On Leave Today.
- Late Arrivals Today.
- Missing Punch Records.
- Pending Regularization.
- Pending Leave Approvals.
- Employees on Overtime.
- Leave Utilization.

## Report requirements

- Tenant-aware data.
- Branch and department scope.
- Date filters.
- Employee search.
- Server-side pagination.
- CSV/Excel export using approved infrastructure.
- Permission-aware columns.
- Consistent calculations.

Avoid expensive row-by-row queries for dashboard summaries.

---

# 24. DATABASE DESIGN

Analyze existing database architecture first.

Reuse existing:

- Tenant.
- Employee.
- Employment.
- Employee Assignments.
- Legal Entities.
- Branches.
- Departments.
- Configuration.
- Workflow.
- Notifications.
- Audit.
- HR Requests.

## Proposed new entities

### Scheduling

- work_calendars
- work_calendar_rules
- work_calendar_assignments
- holiday_calendars
- holidays
- holiday_calendar_assignments
- shift_definitions
- shift_patterns
- employee_shift_assignments
- employee_shift_occurrences

### Attendance

- attendance_policies
- attendance_policy_versions
- attendance_policy_assignments
- attendance_raw_events
- attendance_normalized_punches
- attendance_daily_records
- attendance_punch_pairs
- attendance_exceptions
- attendance_regularization_requests
- attendance_adjustments
- attendance_processing_runs
- attendance_periods
- attendance_period_snapshots

### Leave

- leave_types
- leave_policies
- leave_policy_versions
- leave_policy_assignments
- employee_leave_enrollments
- leave_requests
- leave_request_days
- leave_cancellation_requests
- leave_ledger_entries
- leave_accrual_runs
- leave_balance_snapshots

### Overtime

- overtime_policies
- overtime_policy_versions
- overtime_requests
- overtime_approved_records
- comp_off_credits

## Database requirements

- Tenant ID on tenant-owned records.
- Tenant-aware foreign keys.
- UUID primary keys.
- Unique business keys.
- Appropriate indexes.
- Effective-dated policies.
- Timezone-aware timestamps.
- Immutable raw punch events.
- Immutable leave ledger entries.
- Versioned attendance calculations.
- Idempotent processing jobs.
- Audit trails.
- Flyway migrations.

Avoid creating duplicate entities where Phase 0 configuration or Phase 2 request/workflow infrastructure already supports the requirement.

---

# 25. BACKEND API REQUIREMENTS

Follow the existing versioned API conventions.

Use the application's established tenant routing.

Suggested API groups:

## Calendars

- GET/POST /work-calendars
- GET/PATCH /work-calendars/{id}
- GET/POST /holiday-calendars
- GET/POST /holidays

## Shifts

- GET/POST /shifts
- GET/PATCH /shifts/{id}
- GET/POST /shift-assignments
- GET /shift-schedules
- POST /shift-assignments/bulk

## Attendance

- GET /attendance/daily
- GET /attendance/summary
- GET /attendance/employees/{employeeId}
- POST /attendance/punches
- GET /attendance/punches
- POST /attendance/regularization
- GET /attendance/regularization
- POST /attendance/process
- POST /attendance/periods/{id}/finalize
- POST /attendance/periods/{id}/reopen

## Leave

- GET/POST /leave-types
- GET/POST /leave-policies
- GET /leave-balances
- GET /leave-balances/{employeeId}
- GET/POST /leave-requests
- GET /leave-requests/{id}
- POST /leave-requests/{id}/submit
- POST /leave-requests/{id}/cancel
- GET /leave-calendar
- POST /leave-adjustments

## Overtime

- GET/POST /overtime-policies
- GET/POST /overtime-requests
- GET /overtime-summary
- GET /comp-off-balances

## ESS

- GET /me/attendance
- GET /me/shifts
- GET /me/leave-balances
- GET /me/leave-requests
- POST /me/leave-requests
- GET /me/time-calendar

Use existing workflow APIs for approval actions.

## API rules

- Request validation.
- Tenant isolation.
- Record-level authorization.
- Appropriate transactions.
- Idempotency where needed.
- Consistent error format.
- Pagination.
- Filtering.
- OpenAPI documentation.
- Audit logging.
- No direct JPA entity exposure.

Do not allow arbitrary bulk attendance recalculation or period reopening without privileged authorization.

---

# 26. FRONTEND UI/UX REQUIREMENTS

Use the existing Phase 0–2 design system.

## Attendance screen

Provide:

- Summary KPI cards.
- Date selector.
- Employee search.
- Department/branch filters.
- Attendance table.
- Status indicators.
- Exception indicators.
- Attendance detail drawer or modal.
- Authorized correction actions.

## Shift scheduling screen

Provide:

- Calendar view.
- Day/Week/Month modes.
- Employee and department filters.
- Shift assignments.
- Conflict indicators.
- Bulk assignment controls.

Do not make basic scheduling dependent on drag-and-drop.

A simple, reliable schedule assignment form is mandatory.

## Leave management screen

Provide:

- Leave balance cards.
- Application table.
- Pending approval indicators.
- Leave calendar.
- Apply Leave button.
- Leave request details.

## Configuration screens

Use compact, sectioned forms for policies.

Avoid one enormous policy form.

Suggested sections:

- General.
- Eligibility.
- Calculation Rules.
- Approval Rules.
- Carry-Forward / Expiry.
- Assignment.
- Review.

Provide policy summaries so HR administrators can understand the configured effect before activation.

## ESS

Keep employee interactions simple and mobile-friendly.

An employee should be able to apply for leave and view attendance without navigating through complex HR configuration screens.

---

# 27. REQUIRED DEVELOPMENT ORDER

Implement Phase 3 in the following order.

## Stage 1 – Existing System Analysis

Inspect Phase 0–2 implementations.

Identify existing configuration, workflow, employee, HR request, notification, and audit infrastructure.

Document reuse opportunities and required extensions.

## Stage 2 – Calendar & Shift Foundation

Develop work calendars, holidays, shift definitions, and shift assignments.

Test fixed, rotational, and overnight schedules.

## Stage 3 – Attendance Policy Engine

Develop attendance policy definitions, versions, assignments, and rule resolution.

## Stage 4 – Attendance Events & Calculation

Develop punch capture, import normalization, shift matching, attendance calculation, and exception detection.

## Stage 5 – Attendance UI & Regularization

Develop daily attendance, attendance detail, employee punches, correction requests, approvals, and recalculation.

## Stage 6 – Leave Policies & Balances

Develop leave types, policies, assignments, accrual, leave ledger, and balance calculation.

## Stage 7 – Leave Applications & Approval

Develop ESS applications, overlap validation, approval integration, cancellation, and attendance synchronization.

## Stage 8 – Overtime & Comp-Off

Develop policies, requests, approvals, overtime records, and comp-off credits.

## Stage 9 – Period Finalization & Reports

Develop attendance period processing, finalization, reports, dashboards, and exports.

## Stage 10 – Full Integration & QA

Run all module tests, integration tests, tenant isolation tests, security tests, and Phase 0–2 regression tests.

Do not mark the phase complete unless all critical business workflows function.

---

# 28. CRITICAL TEST SCENARIOS

Create automated tests for at least the following:

1. Two tenants have different attendance policies.
2. Tenant A cannot access Tenant B attendance or leave.
3. Employee changes branch during the month.
4. Employee changes attendance policy during the month.
5. Night shift crosses midnight.
6. Multiple punches occur in one shift.
7. Punch-out is missing.
8. Duplicate biometric events arrive.
9. Employee works on a holiday.
10. Employee works on a weekly off.
11. Employee arrives late within grace.
12. Employee arrives late beyond grace.
13. Employee leaves early.
14. Employee requests attendance correction.
15. Unauthorized manager attempts approval.
16. Approved correction recalculates open attendance.
17. Finalized attendance is not silently altered.
18. Monthly leave accrual executes twice without double credit.
19. Employee joins halfway through a leave year.
20. Leave balance is insufficient.
21. Leave request overlaps approved leave.
22. Leave request overlaps another pending request.
23. Half-day leave is requested.
24. Leave crosses a holiday.
25. Leave crosses a weekly off.
26. Leave cancellation reverses usage once.
27. Policy changes after leave approval.
28. Employee transfers to another branch with a different leave policy.
29. Approved overtime generates comp-off when permitted.
30. Comp-off credit cannot be duplicated.
31. Two simultaneous leave approvals cannot overdraw balances unintentionally.
32. Branch HR cannot see another branch's records.
33. Employee cannot see another employee's leave balance.
34. Reports reconcile with detailed transactions.
35. Background jobs preserve tenant context.
36. Existing Phase 0–2 functionality still works.

---

# 29. PHASE 3 COMPLETION CHECKLIST

- [ ] Work calendar management.
- [ ] Holiday calendar management.
- [ ] Shift master.
- [ ] Employee shift scheduling.
- [ ] Attendance policy configuration.
- [ ] Raw attendance event storage.
- [ ] Web punch-in/punch-out.
- [ ] Attendance processing engine.
- [ ] Overnight shift handling.
- [ ] Late and early departure detection.
- [ ] Missing punch detection.
- [ ] Attendance regularization.
- [ ] Attendance approval integration.
- [ ] Attendance period finalization.
- [ ] Leave type management.
- [ ] Leave policy configuration.
- [ ] Leave accrual processing.
- [ ] Leave ledger and balance calculation.
- [ ] Leave application.
- [ ] Leave approval.
- [ ] Leave cancellation.
- [ ] Overtime management.
- [ ] Compensatory off.
- [ ] ESS attendance.
- [ ] ESS leave.
- [ ] Manager approval inbox integration.
- [ ] Attendance dashboard.
- [ ] Leave dashboard.
- [ ] Attendance and leave reports.
- [ ] Tenant isolation verified.
- [ ] Permission enforcement verified.
- [ ] Database migrations successful.
- [ ] Existing functionality preserved.
- [ ] Critical automated tests passing.

---

# 30. FINAL AI AGENT INSTRUCTIONS

Start with a full inspection of the existing Phase 0, Phase 1, and Phase 2 codebase.

Prepare a development checklist mapped to actual files, modules, database tables, and APIs.

Then implement Phase 3 in the specified stages.

For each stage:

1. Review existing implementations.
2. Identify reusable services and components.
3. Create required database migrations.
4. Implement backend entities and services.
5. Implement APIs.
6. Implement frontend screens.
7. Integrate workflow and notification systems.
8. Enforce tenant isolation and permissions.
9. Add tests.
10. Run build and relevant regression tests.
11. Fix detected issues.
12. Report completed and remaining work.

Do not delete unrelated code.

Do not rewrite Phase 0–2 modules unnecessarily.

Do not create mock functionality and label it complete.

Do not bypass tenant isolation or authorization for convenience.

Do not implement Payroll, Recruitment, Performance Management, or unrelated HR modules in this phase.

**Expected final result:**

A complete, configurable, multi-tenant Attendance, Shift Scheduling, Holiday, Leave, Overtime, and Compensatory Off system integrated with the existing HR ERP.

The completed phase must provide reliable attendance and leave records that can be used by the future Payroll module without redesigning the underlying data model.
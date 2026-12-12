# HR MANAGEMENT ERP
## PHASE 4 – PAYROLL & SALARY MANAGEMENT
### Complete AI Agent Development Prompt

**Project:** Multi-Tenant HR Management ERP  
**Phase:** 4 – Payroll & Salary Management  
**Previous Phases:** Phase 0, Phase 1, Phase 2 and Phase 3 completed  
**Technology:** Java Spring Boot + React + TypeScript + PostgreSQL  
**Deployment:** Shared SaaS + Dedicated Client Deployments  
**Initial Market:** India, expansion-ready  

---

# 1. YOUR ROLE

Act as a Senior HRMS & Payroll Product Architect, Java Spring Boot Developer, React Developer, PostgreSQL Database Architect, Payroll Calculation Engineer, Security Engineer, and UI/UX Designer.

Your task is to develop **Phase 4 – Payroll & Salary Management** inside our existing HR Management ERP application.

Phase 0, Phase 1, Phase 2 and Phase 3 have already been developed.

You must first inspect the existing codebase to understand what functionality is available and how it works.

Do not develop a separate payroll application.

Do not recreate employee management, attendance, leave, approvals, notifications, documents, or other existing services.

Extend the existing ERP architecture.

## Critical development instructions

1. Reuse the existing multi-tenant foundation.
2. Reuse employee master and employment history.
3. Reuse organization, branch and legal-entity masters.
4. Reuse attendance and attendance-period finalization.
5. Reuse leave balances, approved leave and loss-of-pay records.
6. Reuse overtime and compensatory-off records.
7. Reuse the existing workflow and approval engine.
8. Reuse employee self-service.
9. Reuse existing document generation and storage services.
10. Reuse notifications and audit logging.
11. Reuse the configuration engine and UI components.
12. Do not duplicate existing database entities.
13. Do not hardcode salary components or tax rates.
14. Keep payroll rules configurable by tenant and legal entity.
15. Preserve historical payroll calculations.
16. Never silently modify finalized payroll.
17. Ensure strict tenant isolation and field-level authorization.
18. Use precise decimal calculations, not floating-point arithmetic.
19. Implement real backend/frontend functionality.
20. Do not implement unrelated HR modules.

**Payroll correctness, data privacy, auditability, and reproducibility are mandatory.**

---

# 2. BUSINESS OBJECTIVE

Build a flexible Payroll Management system suitable for different types of organizations.

Examples:

### Client A – IT Company

- Monthly salaries.
- Basic salary.
- House Rent Allowance (HRA).
- Special allowance.
- Performance incentives.
- Attendance-based loss of pay.
- Applicable statutory deductions.
- Monthly payslips.

### Client B – Educational Institution

- Monthly faculty and administrative salaries.
- Different salary structures by employee category.
- Approved additional duty allowances.
- Leave-related deductions.
- Department-wise payroll reports.

### Client C – Retail Business

- Monthly salary.
- Shift-based attendance inputs.
- Approved overtime compensation.
- Incentives.
- Unpaid leave deductions.
- Branch-wise payroll processing.

These are examples only.

The system must not assume every organization has the same salary components or statutory obligations.

Every tenant should be able to configure supported pay structures, calculation policies, payroll periods, approval workflows, and reporting preferences.

---

# 3. PHASE 4 MODULES

Develop the following modules:

1. Payroll Dashboard.
2. Payroll Settings.
3. Payroll Calendar & Pay Periods.
4. Salary Component Master.
5. Salary Structure Management.
6. Employee Salary Assignment.
7. Statutory Deduction Configuration.
8. Payroll Input Management.
9. Attendance & Leave Payroll Integration.
10. Payroll Calculation Engine.
11. Payroll Processing.
12. Payroll Validation & Exceptions.
13. Payroll Review & Approval.
14. Payslip Generation.
15. Salary Payment Management.
16. Salary Revisions & Arrears.
17. Salary Advance & Loan Management.
18. Full & Final Settlement.
19. Employee Payroll Self-Service.
20. Payroll Reports & Analytics.

Support all modules using the existing ERP architecture.

---

# 4. PAYROLL NAVIGATION

Integrate payroll into the existing sidebar.

Suggested navigation:

PAYROLL
- Dashboard
- Payroll Runs
- Payroll Inputs
- Salary Structures
- Employee Salaries
- Salary Revisions
- Payslips
- Payments
- Loans & Advances
- Full & Final Settlement

CONFIGURATION
- Salary Components
- Payroll Calendars
- Payroll Policies
- Statutory Settings
- Approval Workflows

REPORTS
- Salary Register
- Payroll Summary
- Deductions
- Employer Cost
- Statutory Reports
- Payment Reports

EMPLOYEE SELF-SERVICE
- My Salary
- My Payslips
- Salary Advance Requests
- Tax Declarations (where supported)

Reuse existing navigation components.

Only show authorized modules and actions.

---

# 5. PAYROLL SETTINGS

## Objective

Allow each tenant or legal entity to configure payroll processing rules.

## Payroll Settings Screen

Fields:

- Payroll Name.
- Payroll Code.
- Legal Entity.
- Payroll Frequency.
- Currency.
- Payroll Start Day.
- Payroll End Day.
- Attendance Cutoff Date.
- Payroll Processing Date.
- Expected Payment Date.
- Working Day Calculation Method.
- Salary Proration Method.
- Rounding Policy.
- Default Approval Workflow.
- Active Status.

## Payroll Frequencies

Support configurable frequencies such as:

- Monthly.
- Semi-Monthly.
- Biweekly.
- Weekly.

For the initial commercial release, fully implement monthly payroll first.

Other frequencies should only be enabled when their calculation and validation logic is complete.

## Example

Payroll: Monthly Employees

Period: 1 November – 30 November.

Attendance cutoff: 30 November.

Processing date: 1 December.

Expected payment date: 5 December.

These dates are examples.

The values must come from client configuration.

## Rules

- A legal entity may have multiple payroll groups.
- Employees must have an applicable payroll group.
- Payroll dates must be validated.
- Prevent overlapping payroll periods for the same group.
- Support different payment schedules.
- Preserve historical payroll configuration.
- Support tenant time zones.
- Do not apply new settings retrospectively to finalized payroll.

---

# 6. SALARY COMPONENT MASTER

## Objective

Allow tenants to define earnings, deductions, employer contributions, and informational components.

## Salary Component List

Columns:

- Component Code.
- Component Name.
- Component Type.
- Calculation Method.
- Tax Treatment.
- Recurrence.
- Status.
- Actions.

## Component Types

### Earnings

Examples:

- Basic Salary.
- House Rent Allowance.
- Conveyance Allowance.
- Special Allowance.
- Medical Allowance.
- Other Allowances.
- Overtime Pay.
- Incentive.
- Performance Bonus.
- Arrears.

### Employee Deductions

Examples:

- Provident Fund contribution.
- Employee State Insurance contribution.
- Professional Tax.
- Income Tax/TDS.
- Loss of Pay.
- Salary Advance Recovery.
- Loan Repayment.
- Other Authorized Deductions.

### Employer Contributions

Examples:

- Employer PF Contribution.
- Employer ESI Contribution.
- Other Applicable Employer Contributions.

### Informational Components

Examples:

- Annual CTC.
- Employer Cost.
- Non-Payable Benefits.

Employer contributions and informational components must not automatically increase employee take-home salary.

## Create/Edit Salary Component

Fields:

- Component Name.
- Component Code.
- Type.
- Description.
- Calculation Method.
- Fixed/Variable.
- Recurring/One-Time.
- Included in Gross Earnings.
- Included in Net Pay.
- Included in Employer Cost.
- Proration Eligible.
- Overtime Eligible.
- Tax Classification.
- Effective Date.
- Status.

## Calculation Methods

Support:

- Fixed Amount.
- Percentage of a Defined Component or Base.
- Formula-Based.
- Attendance-Based.
- Manual Payroll Input.
- Statutory Rule.

## Example

Basic Salary = ₹25,000.

HRA = 40% of Basic = ₹10,000.

Special Allowance = ₹5,000.

Gross Earnings = ₹40,000.

This is only a salary-component example, not a statutory calculation.

## Formula Engine

Develop a safe, validated formula engine.

Example:

HRA = BASIC × 0.40

Special Allowance = FIXED_AMOUNT

Do not allow arbitrary Java, JavaScript, SQL, or script execution from tenant-supplied formulas.

Requirements:

- Whitelisted arithmetic operations.
- Approved component references.
- Formula validation.
- Circular dependency detection.
- Defined calculation order.
- Decimal precision.
- Rounding configuration.
- Formula versioning.
- Human-readable calculation explanations.

---

# 7. SALARY STRUCTURE MANAGEMENT

## Objective

Combine salary components into reusable salary structures.

## Salary Structure List

Display:

- Structure Code.
- Structure Name.
- Applicable Legal Entity.
- Employment Category.
- Number of Components.
- Active Version.
- Status.
- Actions.

## Create Salary Structure

Fields:

- Structure Name.
- Structure Code.
- Description.
- Applicable Legal Entity.
- Applicable Employee Category.
- Effective Date.
- Components.
- Calculation Rules.
- Status.

## Example Salary Structure

**IT Employee – Standard Monthly**

| Component | Calculation |
|---|---|
| Basic | Fixed / configured |
| HRA | Percentage of basic |
| Special Allowance | Fixed |
| Conveyance | Fixed |
| Employee PF | Applicable statutory rule |
| ESI | Applicable statutory rule |
| Professional Tax | Applicable statutory rule |
| TDS | Applicable tax calculation |

Do not hardcode these components or assume all apply to every employee.

## Requirements

- Create salary structure.
- Clone salary structure.
- Edit draft structure.
- Validate formulas.
- Preview calculations.
- Activate structure version.
- Deactivate structure.
- Assign structure to employees.
- Preserve historical versions.

Once a salary structure version is used in finalized payroll, its calculation definition must remain reproducible.

Do not modify published historical versions directly.

---

# 8. EMPLOYEE SALARY ASSIGNMENT

## Objective

Assign salary structures to employees.

Reuse Phase 1 Employee Management and employment assignments.

## Employee Salary Screen

Display:

- Employee Name.
- Employee ID.
- Legal Entity.
- Branch.
- Department.
- Designation.
- Salary Structure.
- Gross Salary.
- CTC, if applicable.
- Effective Date.
- Status.

Sensitive salary columns must be visible only to authorized users.

## Assign Employee Salary

Fields:

- Employee.
- Payroll Group.
- Salary Structure.
- Effective From.
- Effective To, if applicable.
- Salary Basis.
- Component Values.
- Remarks.

## Salary Basis

Support:

- Monthly fixed salary.
- Daily rate.
- Hourly rate.

Implement and test monthly fixed salary first.

Enable other bases only when fully supported.

## Important Requirements

- Salary assignments must be effective-dated.
- Prevent invalid overlapping assignments.
- Support employees joining mid-period.
- Support salary changes during a month.
- Support branch and legal-entity transfers.
- Preserve previous salary assignments.
- Require authorized approval for sensitive revisions.
- Do not overwrite the original salary structure when assigning employee-specific values.

## Example

Employee joins on 15 November.

Payroll period: 1–30 November.

Salary: ₹30,000 monthly.

The engine must determine salary proration according to the assigned payroll policy.

Do not assume a universal divisor or fixed 30-day calculation.

---

# 9. STATUTORY & TAX CONFIGURATION

## Objective

Build an extensible framework for country- and jurisdiction-specific statutory calculations.

Initial market: India.

Support applicable statutory categories such as:

- Employees' Provident Fund.
- Employees' State Insurance.
- Professional Tax.
- Income Tax/TDS.
- Labour Welfare Fund, where applicable.
- Other legally required contributions or deductions.

## Critical instruction

**Do not hardcode statutory percentages, thresholds, ceilings, wage definitions, tax slabs, due dates, or eligibility rules from memory.**

Before implementing statutory calculations:

1. Identify the applicable Indian central and state-level requirements.
2. Verify the relevant law, notification, scheme, and effective date using authoritative sources.
3. Identify employer registration and employee eligibility requirements.
4. Define the applicable wage base.
5. Define rounding and calculation methods.
6. Define employer and employee contributions separately.
7. Confirm legal-entity and jurisdiction applicability.
8. Store versioned rules.
9. Create calculation test cases.
10. Document source references and assumptions.

If any required legal rule cannot be verified, implement the configuration and integration framework but do not claim the corresponding statutory calculation is production-ready.

## Statutory Settings Screens

- Statutory Registrations.
- PF Settings.
- ESI Settings.
- Professional Tax Settings.
- Income Tax/TDS Settings.
- Other Statutory Rules.
- Statutory Calculation History.

## General Statutory Rule Fields

- Country.
- State/Region.
- Legal Entity.
- Rule Type.
- Effective From.
- Effective To.
- Eligibility Conditions.
- Wage Base Definition.
- Employee Rate.
- Employer Rate.
- Applicable Limits.
- Rounding Rule.
- Rule Version.
- Source Reference.
- Verification Status.

Implement a country adapter architecture to support additional jurisdictions later.

Do not mix statutory logic with the general salary component engine.

---

# 10. ATTENDANCE & LEAVE INTEGRATION

## Objective

Use finalized Phase 3 attendance and approved leave information to calculate payroll.

## Required Payroll Inputs

- Payroll Period.
- Employee Employment Status.
- Joining Date.
- Exit Date, if applicable.
- Applicable Shift/Work Calendar.
- Attendance Days.
- Payable Days.
- Unpaid Leave Days.
- Approved Overtime.
- Holidays.
- Weekly Offs.
- Approved Attendance Corrections.
- Applicable Salary Assignment.
- Salary Revisions.

## Example

Monthly Salary: ₹30,000.

Payroll period: November.

Applicable policy determines the proration divisor.

Employee has 2 days of unpaid leave.

Payroll must calculate the deduction using that policy and the approved attendance/leave data.

## Integration Rules

1. Use effective-dated employment data.
2. Read finalized attendance records for the payroll period.
3. Use approved leave data.
4. Identify unpaid leave according to payroll policy.
5. Avoid double-counting overlapping unpaid leave and absence.
6. Use approved overtime only.
7. Handle employees with no assigned shift according to policy.
8. Detect incomplete attendance.
9. Block or flag payroll if required attendance is unresolved.
10. Preserve the source attendance snapshot used for payroll.

Do not directly update attendance or leave records from payroll processing.

Corrections to finalized inputs must follow an authorized correction process and result in controlled payroll adjustment or recalculation.

---

# 11. PAYROLL INPUT MANAGEMENT

## Objective

Support authorized recurring and one-time payroll adjustments.

## Payroll Input Types

- Incentive.
- Bonus.
- Overtime Adjustment.
- Allowance.
- Reimbursement, if applicable.
- Other Earnings.
- Authorized Deduction.
- Recovery.
- Arrears.
- Manual Correction.

## Payroll Input Screen

Display:

- Employee.
- Payroll Period.
- Component.
- Amount.
- Effective Date.
- Reason.
- Approval Status.
- Created By.

## Requirements

- Create payroll input.
- Bulk import.
- Edit draft inputs.
- Submit for approval.
- Approve/reject.
- Prevent duplicate processing.
- Preserve history.
- Lock processed inputs.

Reuse the Phase 0 workflow engine.

Do not allow unrestricted manual deductions.

Manual adjustments require appropriate permissions, validation, supporting reason, and audit tracking.

---

# 12. PAYROLL CALCULATION ENGINE

## Objective

Build a reusable calculation engine independent of the frontend.

The engine must support:

- Multiple tenants.
- Multiple legal entities.
- Multiple payroll groups.
- Different salary structures.
- Different salary components.
- Effective-dated salaries.
- Attendance-based proration.
- Loss of pay.
- Overtime earnings.
- Incentives.
- Bonuses.
- Statutory deductions.
- Approved manual adjustments.
- Salary advances.
- Arrears.
- Employer contributions.

## Recommended Calculation Pipeline

1. Resolve payroll period.
2. Identify eligible employees.
3. Resolve effective employment and legal entity.
4. Resolve applicable salary assignments.
5. Resolve salary structure and component versions.
6. Load approved payroll inputs.
7. Load finalized attendance and leave data.
8. Calculate payable salary basis.
9. Apply proration and loss of pay.
10. Calculate recurring earnings.
11. Calculate overtime and variable earnings.
12. Apply approved adjustments.
13. Calculate applicable statutory contributions and taxes.
14. Apply loans and advances.
15. Calculate employee deductions.
16. Calculate gross earnings.
17. Calculate net payable salary.
18. Calculate employer contributions and employer cost separately.
19. Validate calculations.
20. Save a detailed calculation snapshot.

## Core Formula

Gross Earnings = Sum of Payable Earnings.

Net Pay = Gross Earnings − Employee Deductions.

Employer Cost = Gross Earnings + Applicable Employer Contributions + Other Employer Costs.

These are conceptual formulas. Actual payroll definitions and included components must follow the configured policies and applicable requirements.

## Calculation Rules

- Use BigDecimal for monetary calculations.
- Do not use float/double for salary amounts.
- Apply consistent currency precision and rounding rules.
- Determine component dependency order.
- Prevent circular calculations.
- Record input values.
- Record calculation rules and versions.
- Record calculated component results.
- Record warnings and errors.
- Prevent unauthorized recalculation.
- Support deterministic replay of historical calculation snapshots.

Calculation retries must not create duplicate payroll items.

---

# 13. PAYROLL PROCESSING

## Objective

Provide a guided monthly payroll process.

## Payroll Runs Screen

Display:

- Payroll Period.
- Payroll Group.
- Legal Entity.
- Employee Count.
- Gross Earnings.
- Total Deductions.
- Net Pay.
- Status.
- Processing Date.
- Actions.

## Payroll Processing Wizard

### Step 1 – Select Payroll Period

Choose:

- Legal Entity.
- Payroll Group.
- Payroll Month.
- Payroll Year.
- Processing Type.

### Step 2 – Validate Source Data

Check:

- Eligible employees.
- Active salary assignments.
- Finalized attendance.
- Approved unpaid leave.
- Pending regularizations.
- Missing salary structures.
- Conflicting salary assignments.
- Missing statutory configuration.
- Duplicate payroll runs.
- Pending payroll inputs.

Display blockers and warnings separately.

### Step 3 – Calculate Payroll

Calculate employee salaries.

Store the calculation results as a draft payroll version.

### Step 4 – Review Payroll

Display:

- Employee.
- Gross Earnings.
- Deductions.
- Net Pay.
- Employer Contributions.
- Exceptions.
- Actions.

Allow detailed employee calculation inspection.

### Step 5 – Approval

Submit to configured payroll approval workflow.

Example:

Payroll Officer → HR Manager → Finance Approver.

### Step 6 – Finalize Payroll

After required approvals:

- Lock the approved calculation.
- Record finalized snapshot.
- Generate payslip records.
- Make payroll ready for payment processing.
- Record audit events.

Do not automatically mark salary payments as completed.

---

# 14. PAYROLL STATUS MANAGEMENT

Use a controlled payroll lifecycle.

Suggested statuses:

- DRAFT.
- VALIDATING.
- VALIDATION_FAILED.
- READY_TO_CALCULATE.
- CALCULATING.
- CALCULATED.
- UNDER_REVIEW.
- PENDING_APPROVAL.
- APPROVED.
- FINALIZED.
- CANCELLED.

Payment status must be separate from payroll status.

Example:

Payroll Status: FINALIZED.

Payment Status: PENDING.

Do not use a single status field for both payroll calculation and bank payment completion.

## Important Rules

- Only authorized users can finalize payroll.
- Finalized payroll must be immutable.
- Changes require an approved adjustment, reversal or supplementary run.
- All transitions must be validated.
- Every state change must be auditable.
- Prevent concurrent payroll finalization.
- Prevent duplicate finalized runs for the same payroll group and period unless an explicit supplementary-run type is used.

---

# 15. PAYROLL REVIEW & EXCEPTION MANAGEMENT

## Objective

Allow HR and Finance to identify problems before paying employees.

## Exception Types

- Missing salary assignment.
- Invalid salary component.
- Missing attendance finalization.
- Unapproved leave correction.
- Negative net pay.
- Unexpected salary change.
- Duplicate payroll input.
- Invalid statutory configuration.
- Invalid account information.
- Unprocessed employee transfer.
- Missing joining/exit information.

## Exception Severity

- BLOCKER.
- WARNING.
- INFORMATION.

Block payroll finalization for unresolved mandatory errors.

Allow authorized overrides only for explicitly overrideable warnings.

Every override must include:

- User.
- Reason.
- Timestamp.
- Original warning.
- Approval reference, if required.

Provide clear explanations rather than generic calculation errors.

---

# 16. PAYSLIP GENERATION

## Objective

Generate professional payslips using finalized payroll data.

## Payslip Content

- Company name and logo.
- Legal entity details.
- Employee name.
- Employee ID.
- Department.
- Designation.
- Payroll month.
- Pay period.
- Payable days.
- Earnings.
- Deductions.
- Net pay.
- Employer contributions where included by template.
- Payment information, appropriately masked.
- Generated date.

## Payslip Features

- Generate PDF.
- Preview.
- Download.
- Authorized bulk generation.
- Employee ESS download.
- Payslip history.
- Tenant-specific branding.
- Configurable templates.

## Important Rules

- Generate payslips from finalized payroll snapshots.
- Do not recalculate salary during PDF generation.
- Preserve the exact component amounts used in payroll.
- Restrict access to the employee and authorized payroll users.
- Do not expose public document links.
- Version generated payslips when formally corrected.

Reuse existing Phase 2 document and letter generation infrastructure where possible.

---

# 17. SALARY PAYMENT MANAGEMENT

## Objective

Track salary disbursements after payroll finalization.

## Payment Batch Screen

Display:

- Payment Batch Number.
- Payroll Run.
- Legal Entity.
- Employee Count.
- Total Amount.
- Payment Date.
- Payment Method.
- Status.

## Payment Methods

- Bank Transfer.
- Manual Transfer.
- Other Configured Methods.

## Initial Scope

Implement:

- Payment batch generation.
- Bank transfer export.
- Payment reference recording.
- Payment status update.
- Reconciliation.
- Failed payment tracking.

Bank file formats must be configurable for supported integrations.

Do not invent a universal bank format.

Direct banking integrations should be implemented only after verified bank specifications and security controls are available.

## Payment Statuses

- PENDING.
- EXPORTED.
- PROCESSING.
- PAID.
- PARTIALLY_PAID.
- FAILED.
- CANCELLED.

Payment completion must require reliable confirmation or authorized reconciliation evidence.

Do not equate CSV export with successful payment.

---

# 18. SALARY REVISIONS & ARREARS

## Objective

Manage salary increases and effective-dated revisions.

## Salary Revision Screen

Fields:

- Employee.
- Current Salary.
- New Salary.
- Effective Date.
- Revision Reason.
- Applicable Salary Structure.
- Remarks.
- Approval Workflow.

## Example

Old salary: ₹40,000.

New salary: ₹45,000.

Effective date: 15 November.

The payroll engine must calculate the relevant salary segments using the configured proration method.

## Requirements

- Maintain revision history.
- Support future-dated revisions.
- Support backdated revisions.
- Prevent conflicting salary assignments.
- Support approval before activation.
- Calculate arrears where necessary.
- Avoid duplicate arrears.
- Link arrears to original payroll periods.
- Preserve original finalized payroll records.

Do not overwrite previously finalized salary calculations.

---

# 19. LOANS & SALARY ADVANCES

## Objective

Manage authorized salary advances and employee loans.

## Salary Advance Request

Fields:

- Employee.
- Requested Amount.
- Reason.
- Requested Date.
- Repayment Method.
- Number of Installments.
- Approval Workflow.

## Loan/Advance Management

Support:

- Advance request.
- Approval.
- Disbursement tracking.
- Repayment schedule.
- Monthly deduction.
- Outstanding balance.
- Adjustment.
- Settlement.
- Cancellation/reversal where appropriate.

## Example

Employee advance: ₹12,000.

Repayment: ₹3,000 per month for four months.

The repayment must be deducted only once per applicable payroll period.

## Important Rules

- Advance approval is different from actual disbursement.
- Loan repayment begins according to the approved schedule.
- Deductions must respect applicable legal and policy restrictions.
- Prevent duplicate deductions.
- Support early settlement.
- Preserve transaction history.
- Avoid negative balance errors.

---

# 20. FULL & FINAL SETTLEMENT

## Objective

Prepare the payroll calculation for employees leaving an organization.

Reuse existing employee lifecycle information.

Do not create a separate employee master.

## Full & Final Calculation

Include applicable:

- Final salary.
- Payable days.
- Unpaid leave adjustments.
- Approved overtime.
- Pending incentives.
- Reimbursements.
- Arrears.
- Leave encashment.
- Notice period adjustments.
- Loan/advance recovery.
- Asset recoveries, where authorized.
- Statutory deductions.
- Other approved adjustments.

## Workflow

1. Identify employee exit record.
2. Validate last working date.
3. Retrieve authorized clearance information.
4. Resolve pending payroll inputs.
5. Calculate settlement.
6. Review calculation details.
7. Submit for approval.
8. Finalize settlement.
9. Generate settlement statement.
10. Record payment status.

## Important

The full Employee Exit module is planned for a later phase.

During Phase 4, implement the settlement engine and a controlled manual exit-input process when the full exit workflow is unavailable.

Do not mark exit clearances complete automatically.

---

# 21. EMPLOYEE SELF-SERVICE – PAYROLL

Extend the existing Phase 2 Employee Self-Service portal.

## My Salary

Display authorized:

- Employee salary summary.
- Effective salary structure.
- Current salary information.
- Salary revision history.

Do not expose internal employer-only or confidential calculations unless explicitly permitted.

## My Payslips

Display:

- Month.
- Year.
- Net Pay.
- Payment Status.
- Download Payslip.

Only finalized and released payslips may be visible.

## Salary Advance

Allow employees to:

- Apply for advance.
- View applications.
- Track approval.
- View repayment schedule.
- View outstanding amount.

## Tax Information

Prepare employee tax declarations and proof collection as a configurable extension.

Only enable legally validated tax workflows.

---

# 22. PAYROLL REPORTS & ANALYTICS

## Required Reports

### Payroll Register

- Employee.
- Payroll Period.
- Earnings.
- Deductions.
- Net Pay.
- Employer Contributions.

### Salary Component Report

Breakdown of salary components.

### Department Payroll Report

Payroll totals grouped by department.

### Branch Payroll Report

Payroll totals grouped by branch.

### Employer Cost Report

Show payroll cost and employer contributions.

### Loss of Pay Report

Show approved unpaid leave and deductions.

### Overtime Payment Report

Show approved overtime and calculated compensation.

### Statutory Deduction Report

Show applicable contributions and deductions.

### Loan & Advance Report

Show advances, outstanding amounts, and repayments.

### Salary Revision Report

Show salary changes and effective dates.

### Full & Final Report

Show settlement transactions.

## Dashboard KPIs

- Employees in Payroll.
- Current Period Gross Pay.
- Current Period Net Pay.
- Total Deductions.
- Employer Contributions.
- Payroll Pending Approval.
- Payroll Exceptions.
- Payment Status.

## Requirements

- Tenant isolation.
- Legal-entity filtering.
- Branch/department filtering.
- Period filtering.
- Permission-aware salary visibility.
- Server-side pagination.
- Export CSV/Excel/PDF as appropriate.
- Reconciliation with finalized payroll data.

---

# 23. DATABASE DESIGN

Analyze existing Phase 0–3 entities before designing migrations.

Reuse existing:

- Tenants.
- Legal Entities.
- Branches.
- Departments.
- Employees.
- Employment Assignments.
- Employee History.
- Attendance Periods.
- Attendance Snapshots.
- Leave Records.
- Overtime Records.
- Workflow Engine.
- Notifications.
- Document Storage.
- Audit Logs.

## Proposed Payroll Entities

### Payroll Configuration

- payroll_groups
- payroll_calendars
- payroll_periods
- payroll_policies
- payroll_policy_versions

### Salary Components

- salary_components
- salary_component_versions
- salary_component_formulas
- salary_structures
- salary_structure_versions
- salary_structure_items

### Employee Salary

- employee_salary_assignments
- employee_salary_component_values
- employee_salary_revisions

### Statutory

- statutory_rule_definitions
- statutory_rule_versions
- legal_entity_statutory_registrations
- employee_statutory_assignments

### Payroll Processing

- payroll_runs
- payroll_run_versions
- payroll_run_employees
- payroll_employee_components
- payroll_calculation_snapshots
- payroll_inputs
- payroll_exceptions
- payroll_approval_references

### Payslips & Payments

- payslip_records
- payment_batches
- employee_salary_payments
- payment_reconciliation_records

### Advances & Loans

- employee_loans
- employee_advances
- repayment_schedules
- repayment_transactions

### Salary Revisions & Settlement

- payroll_arrears
- employee_final_settlements
- settlement_components
- settlement_approval_references

These are proposed entities, not mandatory duplicate tables.

Adjust based on the actual project schema and normalization requirements.

## Database Rules

- Tenant ID on all tenant-owned records.
- Tenant-aware foreign keys.
- UUID identifiers.
- Appropriate unique constraints.
- Effective-dated salary records.
- Versioned component definitions.
- Versioned statutory rules.
- Immutable finalized payroll snapshots.
- Idempotent payroll calculations.
- Decimal monetary columns.
- Audit history.
- Flyway migrations.
- Proper transactional boundaries.
- No cross-tenant data leakage.

---

# 24. BACKEND API REQUIREMENTS

Follow existing API conventions.

Suggested prefix:

`/api/v1/tenant/`

## Payroll Configuration APIs

- GET/POST /payroll-groups
- GET/PATCH /payroll-groups/{id}
- GET/POST /payroll-calendars
- GET/POST /payroll-policies
- GET/POST /salary-components
- GET/POST /salary-structures

## Employee Salary APIs

- GET /employee-salaries
- GET /employee-salaries/{employeeId}
- POST /employee-salaries/assign
- POST /salary-revisions
- GET /salary-revisions

## Payroll Processing APIs

- GET /payroll-runs
- POST /payroll-runs
- GET /payroll-runs/{id}
- POST /payroll-runs/{id}/validate
- POST /payroll-runs/{id}/calculate
- GET /payroll-runs/{id}/employees
- GET /payroll-runs/{id}/exceptions
- POST /payroll-runs/{id}/submit
- POST /payroll-runs/{id}/finalize

Approval actions must reuse the existing workflow engine.

## Payslip APIs

- GET /payslips
- GET /payslips/{id}
- GET /payslips/{id}/download
- POST /payroll-runs/{id}/generate-payslips

## Payment APIs

- GET/POST /payment-batches
- POST /payment-batches/{id}/export
- POST /payment-batches/{id}/reconcile
- GET /payment-batches/{id}/status

## Advance APIs

- GET/POST /salary-advances
- GET/POST /employee-loans
- GET /repayment-schedules

## Full & Final APIs

- GET/POST /final-settlements
- GET /final-settlements/{id}
- POST /final-settlements/{id}/calculate
- POST /final-settlements/{id}/submit
- POST /final-settlements/{id}/finalize

## ESS APIs

- GET /me/salary
- GET /me/payslips
- GET /me/salary-advances
- POST /me/salary-advances

## API Requirements

- Strict authorization.
- Tenant isolation.
- Salary field-level permissions.
- DTO validation.
- Transaction integrity.
- Idempotency controls.
- Standard error responses.
- Pagination and filtering.
- Audit logging.
- OpenAPI documentation.
- No unauthorized financial data exposure.

---

# 25. ROLES & PERMISSIONS

Extend the existing permission catalog.

## Payroll Configuration

- payroll.configuration.view
- payroll.configuration.manage
- payroll.component.manage
- payroll.structure.manage
- payroll.statutory.manage

## Employee Salary

- payroll.salary.view
- payroll.salary.assign
- payroll.salary.revise
- payroll.salary.approve

## Payroll Processing

- payroll.run.create
- payroll.run.validate
- payroll.run.calculate
- payroll.run.review
- payroll.run.approve
- payroll.run.finalize
- payroll.run.reopen

## Payments

- payroll.payment.view
- payroll.payment.export
- payroll.payment.reconcile

## Payslips

- payroll.payslip.generate
- payroll.payslip.view
- payroll.payslip.download

## Salary Advance

- payroll.advance.create
- payroll.advance.approve
- payroll.advance.manage

## Full & Final

- payroll.settlement.calculate
- payroll.settlement.approve
- payroll.settlement.finalize

## Reports

- payroll.report.view
- payroll.report.export

## Recommended Default Role Behavior

### Payroll Officer

- Prepare payroll.
- Manage authorized payroll inputs.
- Calculate draft payroll.
- Review calculation results.

### HR Manager

- Review payroll.
- Manage approved employee salary information.
- Approve assigned requests.

### Finance Manager

- Review authorized payroll totals.
- Approve payroll according to workflow.
- Manage payments.

### Tenant Admin

- Manage payroll configuration only when explicitly authorized.
- No automatic unrestricted salary visibility merely because the user is a tenant administrator.

### Employee

- View their own released payslips.
- View permitted salary information.
- Submit authorized salary advance requests.

## Security Rules

- Salary data requires restricted access.
- Payroll users can only access their permitted legal entities and payroll groups.
- Approval must respect separation of duties.
- Unauthorized users cannot export payroll registers.
- Platform administrators must not automatically access tenant payroll records.
- Payment information must be appropriately masked.
- Every sensitive change must be auditable.

---

# 26. FRONTEND UX/UI DESIGN

Follow the existing ERP design system.

Do not redesign unrelated modules.

## Payroll Dashboard

Top summary cards:

- Current Payroll Period.
- Employees.
- Gross Payroll.
- Net Payroll.
- Pending Approvals.
- Exceptions.

Below:

- Payroll runs.
- Approval status.
- Payment status.
- Alerts.
- Quick actions.

## Payroll Runs Screen

Provide:

- Period selector.
- Payroll group filter.
- Legal entity filter.
- Status filter.
- Employee count.
- Payroll totals.
- Run details.
- Processing action.

## Payroll Run Detail

Use tabs:

1. Overview.
2. Employees.
3. Earnings.
4. Deductions.
5. Exceptions.
6. Approvals.
7. Payslips.
8. Payments.

## Salary Structure Builder

Provide:

- Structure details.
- Component selection.
- Formula configuration.
- Calculation preview.
- Validation summary.
- Activate version action.

Use readable component rows.

Do not require administrators to write complex formulas for common fixed or percentage-based components.

## Employee Salary Screen

Provide:

- Employee selection.
- Current salary summary.
- Assigned structure.
- Component values.
- Effective dates.
- Revision history.

## General UX Rules

- Compact tables.
- Clear financial totals.
- Consistent monetary formatting.
- Appropriate decimal precision.
- Clear approval states.
- Visible calculation warnings.
- Confirmation for finalization.
- No confusing overlapping payroll actions.
- Responsive layout.
- Reuse forms, dialogs, filters and notifications.

---

# 27. REQUIRED DEVELOPMENT ORDER

Implement Phase 4 in the following sequence.

## Stage 1 – Existing Project Analysis

Inspect Phase 0–3 implementations.

Review:

- Multi-tenancy.
- Employees.
- Employment history.
- Attendance finalization.
- Leave.
- Overtime.
- Workflow approvals.
- Configuration.
- Document storage.
- Audit.
- UI components.

Prepare a reuse and dependency report.

## Stage 2 – Payroll Foundation

Implement:

- Payroll groups.
- Payroll calendars.
- Payroll periods.
- Payroll policies.
- Payroll configuration screens.

## Stage 3 – Salary Components

Implement:

- Component master.
- Calculation methods.
- Safe formula definitions.
- Dependency validation.
- Component versioning.

## Stage 4 – Salary Structures

Implement:

- Salary structure builder.
- Structure components.
- Formula previews.
- Structure versions.
- Activation.

## Stage 5 – Employee Salary

Implement:

- Employee salary assignment.
- Effective-dated salary records.
- Salary history.
- Employee payroll group mapping.

## Stage 6 – Attendance & Statutory Integration

Implement:

- Finalized attendance inputs.
- Loss-of-pay inputs.
- Overtime integration.
- Statutory rule framework.
- Verified applicable statutory calculations.

## Stage 7 – Payroll Engine

Implement:

- Calculation pipeline.
- Employee component calculation.
- Proration.
- Earnings.
- Deductions.
- Employer contributions.
- Validation.
- Snapshots.

## Stage 8 – Payroll Processing & Approval

Implement:

- Payroll run wizard.
- Validation.
- Calculation.
- Review.
- Approval.
- Finalization.
- Locking.

## Stage 9 – Payslips & Payments

Implement:

- PDF payslips.
- ESS payslip access.
- Payment batches.
- Bank exports.
- Payment reconciliation.

## Stage 10 – Salary Revisions, Advances & Settlement

Implement:

- Salary revisions.
- Arrears.
- Loans.
- Advances.
- Repayment schedules.
- Full & Final calculation.

## Stage 11 – Reports & Analytics

Implement:

- Payroll register.
- Payroll summary.
- Salary component reports.
- Deductions.
- Employer cost.
- Payment reports.
- Dashboard.

## Stage 12 – Testing & Final Integration

Run:

- Backend unit tests.
- Integration tests.
- Tenant isolation tests.
- Permission tests.
- Calculation tests.
- Statutory validation tests.
- Payslip tests.
- Payment tests.
- Phase 0–3 regression tests.

---

# 28. CRITICAL PAYROLL TEST CASES

Create automated tests for at least:

1. Two tenants have different salary structures.
2. Client A cannot access Client B payroll.
3. An employee joins in the middle of a month.
4. An employee exits in the middle of a month.
5. Salary changes during a payroll period.
6. Employee transfers between legal entities.
7. Employee transfers between branches.
8. Employee has unpaid leave.
9. Employee has approved overtime.
10. Attendance has missing punches.
11. Attendance period is not finalized.
12. Leave approval changes before payroll finalization.
13. Salary component formula references another component.
14. Formula has circular dependencies.
15. Fixed earnings calculation.
16. Percentage-based earnings calculation.
17. Manual payroll adjustment.
18. Duplicate payroll input.
19. Statutory rule changes by effective date.
20. Different professional tax configurations where applicable.
21. Statutory contribution ceiling is reached.
22. Applicable tax calculation with verified rules.
23. Negative net pay.
24. Employee has no salary assignment.
25. Employee has conflicting salary assignments.
26. Payroll calculation is retried.
27. Two users attempt to finalize payroll simultaneously.
28. Payroll calculation is approved.
29. Unauthorized user tries to finalize payroll.
30. Finalized payroll cannot be silently edited.
31. Payslip equals finalized payroll snapshot.
32. Employee can only access their own payslip.
33. Salary advance repayment is deducted once.
34. Loan is settled early.
35. Salary revision produces arrears.
36. Repeated arrears calculation does not double-pay.
37. Payment batch export does not mark payments as paid.
38. Partial payment reconciliation works.
39. Full & Final settlement deducts approved recoveries.
40. Payroll report totals reconcile with employee component totals.
41. Background jobs preserve tenant context.
42. Existing Phase 0–3 modules continue functioning.

For statutory calculations, test against verified authoritative examples and independently calculated expected results.

---

# 29. PHASE 4 COMPLETION CHECKLIST

- [ ] Payroll settings.
- [ ] Payroll calendars.
- [ ] Payroll groups.
- [ ] Salary component master.
- [ ] Salary formulas.
- [ ] Salary structure management.
- [ ] Salary structure versioning.
- [ ] Employee salary assignment.
- [ ] Salary history.
- [ ] Statutory rule configuration.
- [ ] Verified statutory calculations for declared supported scope.
- [ ] Attendance integration.
- [ ] Leave and loss-of-pay integration.
- [ ] Overtime integration.
- [ ] Payroll inputs.
- [ ] Payroll calculation engine.
- [ ] Payroll processing wizard.
- [ ] Payroll validation and exceptions.
- [ ] Payroll approval workflow.
- [ ] Payroll finalization and locking.
- [ ] Payslip generation.
- [ ] ESS payslip access.
- [ ] Salary payment batches.
- [ ] Payment reconciliation.
- [ ] Salary revisions.
- [ ] Arrears processing.
- [ ] Loans and advances.
- [ ] Full & Final settlement.
- [ ] Payroll reports.
- [ ] Payroll dashboard.
- [ ] Tenant isolation tests.
- [ ] Financial data security tests.
- [ ] Database migrations.
- [ ] Existing Phase 0–3 regression tests.

Do not declare statutory compliance complete without validation against applicable authoritative requirements.

---

# 30. FINAL AI AGENT INSTRUCTIONS

Start by inspecting the completed Phase 0, Phase 1, Phase 2 and Phase 3 codebase.

Do not blindly create new services, entities or components.

First identify:

- Existing employee and employment models.
- Existing finalized attendance outputs.
- Existing leave and overtime outputs.
- Existing approval services.
- Existing configuration framework.
- Existing document generation.
- Existing permission and audit infrastructure.
- Existing frontend patterns.

Then prepare an implementation checklist mapped to actual source files and database tables.

Implement Phase 4 stage by stage.

For every stage:

1. Review dependencies.
2. Design required database changes.
3. Create Flyway migrations.
4. Develop backend entities and services.
5. Develop APIs.
6. Implement frontend screens.
7. Connect real backend data.
8. Apply authorization and tenant isolation.
9. Add audit and notification integration.
10. Write tests.
11. Execute builds and tests.
12. Fix identified defects.

After each stage, report:

- Completed functionality.
- Created/modified files.
- Database migrations.
- APIs implemented.
- UI screens completed.
- Tests executed.
- Remaining problems.
- Next development stage.

**Do not implement Recruitment, Performance Management, Employee Engagement, or other unrelated future modules.**

## Expected Final Outcome

A secure, configurable, multi-tenant Payroll Management system integrated with the existing HR ERP.

The platform must support salary structures, employee compensation assignments, attendance-based payroll, authorized deductions, verified statutory calculations, payroll approvals, payslips, payment tracking, salary revisions, advances, and full-and-final settlements.

The same application must work for multiple clients with different payroll policies without requiring separate client-specific codebases.

**The completed Phase 4 must preserve accurate financial records and provide a reliable payroll foundation for future HR ERP modules.**
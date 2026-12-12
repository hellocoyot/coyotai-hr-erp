# Phase 4 payroll development and pending-work review

Reviewed against the original brief on 28 November 2026. **Phase 4 is partially implemented; it is not complete or production-accepted.** File presence, schema preparation and passing core tests do not imply completion of all 20 requested modules.

## Inspection and reuse

The original brief is preserved in `PHASE_4_REQUIREMENTS.md`. Earlier phases provide core functionality, not full acceptance of all original requirements. Payroll must not assume missing services exist.

- Reuse `TenantTransactions`, `AccessService`, PostgreSQL RLS and tenant-aware foreign keys.
- Reuse `employees`, dated `employee_employments`/`employee_assignments`, own-membership links and organization masters.
- Reuse finalized `attendance_periods`/snapshots, resolved schedules, approved leave and overtime. Payroll must retain exact source IDs and detect reopened or changed sources.
- Extend `WorkflowService` and domain handlers, retaining independent assignees, atomic audit and recipient notifications.
- Reuse frontend API/forms, permissions and the HR/ESS shell.
- At initial inspection, private document storage/PDF issuance, bank adapters, loans and payroll did not exist. A small private generated-PDF store has since been added for payslips. It is not a completed document-upload/scan service, a bank adapter or a statutory compliance engine.

## Ordered checklist

- [x] Stage 1: inspect dependencies and preserve requirements.
- [x] Stage 2 core: versioned payroll groups/rules, monthly calendar periods and configuration UI.
- [x] Stage 3 core: versioned components and bounded decimal arithmetic with dependency/cycle validation.
- [x] Stage 4 core: immutable published structures, clone-to-publication UI, calculation preview and activation status.
- [ ] Stage 4 remainder: persistent editable drafts, category selection in the UI, complete history and publication workflow UX.
- [x] Stage 5 core: approved dated salary assignments, immutable values and group mapping; My Salary projection.
- [ ] Stage 5 remainder: complete salary/revision history screens, flexible approved end/revision commands and complete employee search/pagination.
- [ ] Stage 6: attendance/leave integration is implemented; monetary overtime pricing and verified jurisdiction adapters are incomplete.
- [x] Stage 7 core: monthly calendar-day proration, earnings/deductions/employer cost, blockers and immutable source snapshots.
- [x] Stage 8 core: draft calculation, review, independent approval, finalization and stale-source/optimistic-lock checks.
- [ ] Stage 8 remainder: richer wizard/history, warning overrides and controlled payroll correction/reopen/adjustment workflows.
- [ ] Stage 9: private PDF generation/release/download APIs exist; payslip HR/ESS screens and payment workflows remain incomplete.
- [ ] Stage 10: revisions/arrears, loans/advances and controlled final settlement.
- [ ] Stage 11: scoped, reconciled reports and dashboard.
- [ ] Stage 12: payroll tests, Phase 0–3 regressions, builds and browser acceptance.

## Statutory support boundary

No Indian statutory calculation is currently declared supported. Applicable states, employer registrations and employee eligibility are required before enabling an adapter. Authoritative source discovery on 27 November 2026 identified the EPFO scheme repository and Income Tax Department guidance, including effective-date transitions; this does not independently verify every applicable notification or state rule. No rates, ceilings or tax slabs are seeded from memory.

Sources for subsequent verification: https://www.epfindia.nic.in/site_docs/PDFs/Downloads_PDFs/EPFScheme.pdf and https://www.incometax.gov.in/iec/foportal/help/all-topics/e-filing-services/tds-compliance . A pending user clarification requests first-release states/registrations. Unsupported statutory configurations must block commercial payroll rather than silently calculate zero.

## Observed verification

- Baseline through Phase 3: 88 passing tests.
- Prior Phase 4 configuration/run increment: **115 passing tests**, no failures/errors/skips; `.local/phase4-run-tests.log`. This covers the baseline plus 17 salary/attendance-pay calculator cases and 10 payroll database/HTTP cases. It predates the latest payslip/input acceptance additions and must not be reported as verification of those later changes.
- Latest Maven `verify`: **120 tests, 0 failures, 0 errors, 0 skipped**; `.local/phase4-reviewed-final-tests.log`, completed 28 November 2026. This is 86 real PostgreSQL/HTTP cases, 14 existing attendance-calculator cases, 17 salary/attendance-pay cases and 3 PDF cases. It includes all 88 Phase 0–3 regressions. Migrations V19–V21 succeeded in the disposable PostgreSQL 17 database with the restricted runtime role.
- New acceptance assertions cover reasoned manual-input submission/idempotency, independent approval, pending-input blocking, exact one-time inclusion, own-only salary projection, generated/released payslip access, PDF/finalized-amount agreement, retry-safe generation and private no-store downloads. A two-step payroll approval test revokes financial permissions between route publication and decision, verifies intermediate decisions/history are denied, then verifies the valid independent sequence.
- The 34 calculator/PDF tests are included in the 120 total. PDF tests verify exact amounts, pagination and explicit unsupported-font rejection. The preview was rendered and visually inspected at `backend/target/phase4-payslip-preview.png`; the source PDF is beside it.
- Docker was restarted after the overnight interruption before the final successful integration run. The successful log above is the current verification evidence.
- Current review frontend build: **passed**; `.local/phase4-current-review-frontend.log`. Vite reports a 505.92 kB main JavaScript chunk, so route-based code splitting remains a performance improvement to complete.

## Implemented functionality and source map

### Configuration, components and salary

`payroll/PayrollDtos`, `PayrollConfigurationService` and controller expose version publication/status, period creation, structure preview and salary assignment APIs under `/api/v1/tenant/{tenantId}/payroll`. `DecimalFormula` accepts bounded decimal arithmetic, parentheses and component identifiers only. `SalaryCalculator` validates dependencies/cycles and keeps earnings, employee deductions, employer contributions and information separate.

The React configuration screen supports groups, components, published structure revisions/cloning, previews, source-only statutory metadata and monthly periods. Employee Salaries submits dated assignments to the shared approval engine. Payroll Inputs submits positive, reasoned one-time amounts against manual components in an approved salary structure. These are real API forms, not sample payroll figures.

Only full calendar-month periods, monthly fixed salaries, calendar-day divisors and two-decimal currencies are enabled. Weekly/biweekly/semi-monthly pay, nonstandard monthly start days, daily/hourly salary bases and scheduled-work-day divisors are not enabled. Config publication currently requires tenant scope; complete payroll-group/branch scope administration remains pending.

Salary assignments must fit one dated employment/organization assignment, cannot overlap pending/approved assignments and require independent approval. Assignment values and published versions cannot be overwritten by the runtime role. Approved contractual salary summaries omit employer/information components from My Salary. They are not actual payslips or a tax calculation.

### Calculation and approvals

`PayrollRunService`, `PayrollRunDtos`, `PayrollAttendance` and controller read existing dated employment, salary assignments, finalized attendance snapshots, approved leave, approved overtime and authorized inputs. They do not mutate attendance or leave. A retained source hash detects changed or reopened inputs before submission/finalization. Repeated unchanged calculations reuse the revision. Payroll approval extends `WorkflowService` through domain handlers; it does not use a separate approval table.

Unpaid leave and absence are combined against the remaining work window to avoid double deduction. Calendar days outside eligible employment are prorated. Multiple salary segments with prorated fixed components are calculated separately. Non-prorated fixed components across salary changes require an explicit segment-allocation rule and are blocked. Approved manual inputs match exact component versions and are allocated once. Approved monetary overtime currently raises a pricing-adapter blocker; COMP_OFF is not paid again. Negative net, missing salary, unresolved attendance/leave/input and unverified statutory applicability block submission.

The HR run screen shows saved employee calculations, totals, blockers and versioned actions. Finalization requires independent approval and unchanged sources. Finalized runs and calculation snapshots cannot be silently edited. Payroll reopening/correction, arrears and post-payment reconciliation with source corrections remain pending.

The review also tightened the shared approval boundary: payroll routes validate approvers' domain-specific permission, every intermediate/final decision rechecks financial rights, and payroll history requires an assigned/requesting participant with the relevant salary/run/input visibility. Generic workflow access alone does not authorize financial approval or payroll comments.

### Payslips and payments

`PayslipService` and controller generate PDFs from finalized amounts, retain private document bytes/checksums, release with a reason and serve authenticated own-only downloads. `shared/document/FinancialPdf` renders the statement; `GeneratedDocumentStore` is an immutable database-backed store, with a two-megabyte PDF limit. Generation does not recalculate salaries. Employee access requires release and an active own-record link. Employer/information components are omitted from the current employee PDF.

**Payslip frontend pages/navigation are still missing.** Current PDF support uses a fixed template and a limited font; unsupported characters fail explicitly. Branding/logo templates, embedded multilingual fonts, richer employee/legal-entity detail, correction versions, payment-status display and bulk/preview UX need development.

Payment batch/line/evidence tables are schema preparation only. **There is no payment service, controller, reconciliation screen, export adapter or completed payment test.** No CSV is represented as a bank format or as successful payment.

### Database changes

- V19: payroll permission declarations, immutable definition versions, periods, dated salary assignments/public summaries and shared workflow domain extensions.
- V20: payroll runs/revisions, payroll input records, finalization/processed-input guards and read-only bridges to existing attendance/leave/overtime data.
- V21: private generated PDF documents, payslip metadata/release and initial payment-evidence schema.

V1–V18 are unchanged. Payroll permissions are **not granted automatically** to existing demo accounts. Phase 2–3 approval did not authorize new Phase 4 salary/payment rights. On 28 November 2026, the user requested application startup: `docker compose up -d --build` successfully deployed the current backend/frontend to the local demo. Website HTTP 200, backend UP, Keycloak discovery and all V1–V21 migrations were verified; the two existing tenants remain present. Build/start log: `.local/application-start.log`. No payroll role grants were applied. Phase 4 browser acceptance remains pending.

## Remaining development in priority order

1. Finish payslip HR/ESS pages, generation/release/download controls, multilingual/branding templates and payment-status presentation.
2. Implement payment batch APIs/UI, verified bank-format adapters, idempotent partial/failed reconciliation and immutable evidence. Export must never imply PAID.
3. Complete salary revision approval/activation, safe end-date changes, backdated arrears, links to original payroll and duplicate-payment prevention.
4. Implement loans/advances, independent approval, actual disbursement tracking, dated repayment schedules, exactly-once deductions and early settlement.
5. Implement controlled manual exit inputs and full/final settlement calculation, clearance evidence, approvals, statement and payment linkage.
6. Build the statutory adapter/registration/employee-eligibility framework and validate the declared Indian central/state scope using authoritative effective rules. Source metadata alone is insufficient.
7. Configure and verify monetary overtime pricing, broader proration/cutoff/frequency policies and source-correction adjustments.
8. Complete payroll register/component/LOP/employer-cost/statutory/payment/revision/loan/settlement reports, dashboard KPIs, filters and reconciled exports.
9. Add persistent structure drafts, richer approval context/history, complete pagination/search, payroll-group scope controls and required module entitlements.
10. Complete all applicable 42 critical scenarios, focused permission/field/scope/concurrency tests, volume/background-job coverage, browser/responsive acceptance and production deployment/restore checks.

No production payroll run, statutory compliance, bank disbursement, loan recovery or final settlement has been declared complete.

## Acceptance gaps that must not be inferred from the core tests

The brief's complete 42-scenario matrix is still open. In particular, actual payroll integration coverage is still needed for exits, salary revisions within a month, legal-entity/branch transfers, paid versus unpaid leave changes before finalization, priced overtime, missing/conflicting salary assignments across groups and simultaneous finalization. Existing Phase 3 transfer/leave tests and pure calculator tests are useful regressions but are not evidence for every corresponding payroll scenario.

Statutory effective-date/ceiling/state/tax examples, loans and early settlement, arrears deduplication, export-versus-payment state, partial payment reconciliation, approved final recoveries, report reconciliation and background tenant-context scenarios depend on modules that remain incomplete. Browser role/responsive journeys and production acceptance remain separate checks.

PDFBox 3.0.8 was selected from the Apache release listing: https://pdfbox.apache.org/download . The generated sample was visually checked; that does not certify tenant branding, multilingual templates or statutory content.

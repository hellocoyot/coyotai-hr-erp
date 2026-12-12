# Phase 3 development and acceptance

## Stage 1 — inspected system

The starting checkout has ten applied Flyway migrations, a Java/Spring modular monolith, React/TypeScript, and 49 real PostgreSQL + HTTP integration tests. Reuse `TenantTransactions`, `AccessService`, `EmployeeRepository`, `EmployeeSelfService.own`, `AuditService`, `NotificationService`, existing employee employment/assignment dates, and React Query/forms. Existing identity, employee, organization and notification entities must not be duplicated.

The brief assumes completed earlier phases. At initial inspection, shared approval workflows, HR requests, private documents, import infrastructure, scheduled reminders, subscription entitlements and administration UI were not implemented. The onboarding task state machine is not a shared approval engine. Approval-dependent features require a reusable shared foundation, not leave-specific shortcuts. Migrations declare permissions without granting existing users access; the later explicitly approved local demo grants are recorded below.

## Implementation checklist

- [x] Inspect existing modules, database security, identity links and regression tests; preserve the supplied brief.
- [x] Stage 2 core: versioned work/holiday calendars, fixed/flexible/rotational/overnight shift definitions, resolved employee schedules, dated scope, conflicts, rest windows and unused-schedule cancellation/replacement.
- [x] Stage 3 core: immutable attendance policy versions attached to resolved schedules.
- [x] Stage 4 core: immutable raw punches, retained normalization/association, multiple-interval calculation, independent exceptions and reproducible revisions.
- [x] Stage 5 core: HR and ESS attendance/schedule screens, server-time web punches, missing-punch regularization and shared approval integration.
- [x] Stage 6 core: versioned leave policies, dated enrollment/ending, immutable decimal ledger and idempotent monthly accrual through joining/exit dates.
- [x] Stage 7 core: shared sequential approvals, leave requests, reservation/usage/full cancellation and attendance synchronization.
- [x] Stage 8 core: finalized-work overtime eligibility, shared approval and exactly-once compensatory-leave credits.
- [x] Stage 9 core: controlled period finalization/reopen, retained snapshots and scoped CSV reports.
- [x] Stage 10 core checks: migrations, regression/domain/security tests, builds and the observed browser journeys listed below.
- [ ] Stage 10 full acceptance: remaining browser journeys, complete original scenario matrix, volume and production/deployment checks.

## File and API map

Extend migrations after V10. New scheduling/attendance code belongs in `time/`, shared approvals in `shared/workflow/`, leave in `leave/`; frontend in `frontend/src/time/` using existing shell/ESS routes and API helpers. Tenant business APIs retain `/api/v1/tenant/{tenantId}`. Scheduling must store resolved occurrences and their immutable version references. Attendance results must retain source events, matched pairs, deductions, calculation versions and independent exceptions. Leave must use compensating ledger events rather than mutable balances. Only completed and verified functionality will be marked complete below.

## Observed results

### Verified increment — 27 November 2026

Phase 3 **is not complete or production-accepted**. The checked items above describe implemented core workflows, not every requirement in each stage. The full supplied brief remains in `PHASE_3_REQUIREMENTS.md`; outstanding work is listed below and in `PENDING_WORK.md`.

- Latest Maven `verify`: **88 tests, 0 failures, 0 errors, 0 skipped**. This includes the original 49 Phase 0–2 cases, 25 additional database/HTTP cases and 14 deterministic attendance-calculator cases. Log: `.local/phase3-historical-tests.log`. Tests use actual PostgreSQL 17, Flyway, the restricted runtime role, signed JWTs, HTTP and disposable synthetic tenants.
- TypeScript/Vite production build passes. New frontend files are formatted using the existing cached formatter; no new runtime dependency was added.
- Migrations V11–V18 applied successfully in the final disposable test database. V1–V10 remain unchanged. New permissions are declared without automatic user-role grants.
- Covered workflows include distinct tenant policies and foreign-version denial; dated branch transfers; overnight work dates; multiple punch pairs, breaks, near duplicates and unknown directions; immutable raw/ledger tables; employee-only access; mandatory independent approval; rejection of unassigned approvers; missing-punch correction and recalculation; reservation/approval/withdrawal/full cancellation; concurrent requests competing for one balance; joining/exit proration and duplicate accrual; ending an enrollment and selecting the correct new policy; policy-boundary rejection; half-day and full-day attendance synchronization; finalized snapshots and controlled reopen; approved holiday overtime with one comp-off credit; unused schedule replacement; cancellation of approved future leave after exit; and no false absence for an unused shift after a dated exit.
- Report tests reconcile stored attendance with CSV output and deny employee export access. Four report families are implemented: attendance, applications, leave balances and approved overtime/comp-off. Large exports fail explicitly above 5,000 rows.
- A slower expanded run passed 83 tests but exposed a CPU-bound employee-directory query under the test dataset. Runtime connections now disable PostgreSQL JIT and enforce a configurable 30-second statement timeout; tests verify both settings. The subsequent 87-test run completed in approximately two minutes. This is an observed local run, not a production performance benchmark.

### Pending-work fixes completed in this increment

Enrollment ending now records the previous/new end date, actor and reason, rejects stale versions and pending applications beyond the new boundary, and permits a new nonoverlapping enrollment. Historical ledger entries and approved requests retain their original version references. Ending is prospective; historical balance corrections require explicit compensating adjustments.

Accrual counts eligible employment dates, skips dates after exit or outside policy applicability, prorates partial months when configured, and records a zero credit for an ineligible partial month when only full months qualify. Each enrollment/month has one immutable ledger event key. Accrual is an authorized HTTP operation; a background scheduler is not yet implemented.

Unused open schedules can be cancelled with a reason and replaced with new occurrences. Old occurrences remain available by ID with cancellation history. Cancellation is blocked by raw/calculated attendance, finalized periods and pending/approved leave or corrections. Recorded attendance cannot be reassociated to a different shift in this increment.

Future leave approved before an exit can still be cancelled using its recorded organization/policy and shared workflow. Dated exit and assignment conflicts are checked during attendance processing. Unused shifts after exit become NOT_SCHEDULED; work/leave conflicts block finalization. Web punches require active employee eligibility and a matching dated assignment.

### Local deployment and browser acceptance

The corrected backend/frontend images were built and deployed successfully to the existing loopback Compose environment. Backend health is UP and local Flyway versions V1–V18 are successful. Deployment log: `.local/phase3-browser-fixes-deploy.log`.

The user explicitly approved the bounded `infrastructure/dev/seed-phase2-phase3-permissions.sql` for the named localhost identities. It was applied successfully (82 role-permission rows in the two existing fixture HR roles), without creating accounts/memberships or changing their scopes. The previous broad refresh rejection was respected until this specific approval arrived. Disposable integration fixtures remain independent of those demo accounts.

Browser QA subsequently caught an enrollment date serialization defect. Explicitly projected JDBC map responses now normalize SQL dates/timestamps into the same ISO date/time contract as typed DTOs; a regression assertion checks enrollment dates. The interface also permits authorized historical backfill for inactive records, while blocking new schedules today/future for those records, preserving the distinction between record status and dated employment. **88 tests pass** after these fixes; log: `.local/phase3-historical-tests.log`. Frontend builds pass.

Observed browser journeys against the corrected build used only synthetic Academy fixtures:

- Registered ACTIVE `QA Phase3 Demo` (`EMP00002`), joined 1 November 2026, and linked the existing `dev.admin` Academy membership. The employee portal showed its own employment and separate ESS controls.
- Published four independent-approver routes (leave, cancellation, regularization and overtime), a Monday–Friday work calendar, 09:00–18:00 shift with a 60-minute break, attendance policy and leave policy. Assigned 25 November–1 December: five working dates and two weekly offs.
- On 26 November, entered four retained manual events (09:00 IN, 13:00 OUT, 14:00 IN, 19:00 OUT). Calculation showed two intervals, nine net hours and OVERTIME_CANDIDATE; the off-clock hour was not deducted twice.
- Verified the dated leave enrollment renders ISO dates after the fix. Added a two-day synthetic opening balance. A 28–30 November request preview charged one day and excluded both weekly offs. Submission showed available 1 / reserved 1 / used 0.
- Signed out of both the BFF and Keycloak, then signed in as the distinct `academy.admin` approver. Reviewed frozen context and approved the leave; the requester view showed available 1 / reserved 0 / net used 1. The requester submitted full cancellation, and the independent approver approved it. The application is CANCELLED; its ledger retains reservation, approved usage and exactly one +1 cancellation reversal.
- On 25 November, one manual IN produced INCOMPLETE revision 1 with MISSING_OUT. The linked employee requested an 18:00 OUT, and the independent approver approved it. HR then observed PRESENT revision 2, eight net hours, no exceptions, the original manual IN plus APPROVED_CORRECTION OUT, and the retained incomplete revision.

`QA Phase3 Demo` remains ACTIVE for follow-up demo testing. The earlier `QA Verification` record remains INACTIVE. No historical events or business records were deleted. Browser acceptance still needs period finalization/reopen, overtime/comp-off, the remaining Phase 2 direct-edit/onboarding journeys and the full responsive/role matrix. Those paths have automated coverage where described above, but are not claimed as browser-verified.

### Remaining requirements before full Phase 3 acceptance

- Calendars/scheduling: optional-holiday choice and limits; calendar duplication to another year; split shifts; automatic rotation across different shift definitions; richer bulk recurrence; changes/reassociation after punches; full combined employee calendar with leave and attendance overlays.
- Attendance: file parsers and import jobs/device adapters; additional correction types (void/replace, status review), private attachments; repeated-lateness rules and additional configurable break models; full synchronous/background processing-run tracking and intermediate review states; broader bulk operations and live provisional dashboard views.
- Leave: annual allocation/proration variants, probation/notice-period eligibility, supporting-document rules, carry-forward/expiry/encashment, fiscal leave years, sandwich rules, partial cancellation and configurable cancellation deadlines; automatic accrual jobs and recovery/reconciliation tooling.
- Approvals: dynamic reporting-manager/group resolution, delegation, escalation and reminders; policy administration/activation/history UX completeness; integration of the shared engine into the still-pending Phase 2 profile-change/request center flows. The implemented routes use explicitly configured active tenant approvers, independent decisions and organization scopes.
- Overtime/comp-off: prior-work authorization, requested time-window detail, expiry lots and consumption allocation, overtime cancellation/reversal and reconciliation after reopening previously compensated attendance. No salary calculation or disbursement is implemented.
- Reporting/release: full dashboards and specialized analytics, Excel export, complete list/history pagination and volume testing, module/subscription entitlements, role/scope administration, full browser role journeys after demo-grant approval, production storage/identity/TLS, backup/restore and dedicated/customer deployment acceptance. Earlier Phase 0–2 gaps remain separate work.

Unsupported configuration properties are rejected rather than treated as implemented. No production attendance, leave or employee records are seeded by these migrations.

# Remaining development and acceptance work

Current implementation order and acceptance status, 6 December 2026: see [Master audit and backlog](MASTER_DEVELOPMENT_AUDIT.md) and [Stage evidence](MASTER_DEVELOPMENT_PROGRESS.md). The historical inventory below predates interviews, assessments, selection and verified interview correspondence; do not treat its older missing-feature statements as current source status. The master requirement brief is preserved in `MASTER_DEVELOPMENT_REQUIREMENTS.md`.

Updated 28 November 2026 through the Phase 5 recruitment core deployment. This is the repository backlog, not a claim that the original phase briefs have been fully implemented.

## Completed during the current review

- Integrated core calendars, versioned shifts/attendance policies, resolved schedules, immutable punches, multi-interval calculations, missing-punch approvals, period snapshots and reopen controls.
- Added shared sequential workflows, scoped approval context/history and real recipient-owned in-app notifications.
- Integrated dated leave policies/enrollments, decimal ledger balances, reservation/usage/withdrawal/full cancellation, monthly accrual, overtime approvals and compensatory credits.
- Fixed prospective enrollment ending, policy-boundary checks, accrual through exit, independent approval rollback, future-leave cancellation after exit, half-day attendance windows, unused schedule replacement and false absence after exit.
- Added HR/ESS screens, bounded CSV exports and 88 passing tests; TypeScript/Vite builds pass. Exact evidence and limitations are in `PHASE_3_DEVELOPMENT.md`.
- Fixed browser-discovered SQL date serialization and added explicit historical scheduling for inactive records, with today/future scheduling still blocked.

## Local browser acceptance

The user explicitly approved `infrastructure/dev/seed-phase2-phase3-permissions.sql` for `dev.admin` in Northstar/Academy and `academy.admin` in Academy. The bounded script was applied successfully, inserting 82 role-permission rows across the two existing fixture HR roles. Accounts, membership scopes and employee lifecycle were not changed by the script. This followed explicit approval after the earlier broad refresh had been rejected; no rejection was bypassed.

Observed browser passes now include active employee registration and existing-account linking, own-only ESS presentation, route/calendar/shift/policy publication, seven resolved schedule dates, multiple punch intervals, leave enrollment and opening adjustment, weekly-off-aware leave preview/reservation, independent leave approval/full cancellation, and missing-punch submission/independent approval/recalculation. Synthetic `QA Phase3 Demo` remains ACTIVE in Academy for follow-up testing; its leave request is CANCELLED and its attendance correction is APPROVED. Original punches, calculation revisions and ledger history remain intact. Finalization/reopen, overtime/comp-off, direct contact edits, complete onboarding journeys and the full role/responsive matrix still need browser acceptance; their current API coverage does not substitute for those checks.

## Phase 0 foundation

Platform tenant provisioning/retries, subscription/module entitlements, full tenant configuration and role/scope administration, invitations/account lifecycle administration, private document/storage/scan services, email/outbox/reminders, production identity/TLS/proxy configuration, backup/restore/migration recovery and full dedicated/customer deployment acceptance remain incomplete. Shared sequential approval and in-app notification foundations now exist, but dynamic/delegated/escalated workflows and the rest of the original shared-services brief are not complete.

## Phase 1 employee management

Private documents/photos, configurable custom fields and mandatory-field rules, invitations, CSV/Excel import and import recovery, TEAM/DIRECT_REPORTS scopes, complete reports/history/master pagination, advanced employment correction scenarios and production acceptance remain pending. Existing-membership account linking and OWN self-service access are implemented. See the original Phase 1 report for the detailed acceptance gaps.

## Phase 2 ESS and HR operations

Private employee documents/verification, versioned generated letters/PDF issuance, profile-change approval adapters, full HR request center, policies/announcements/acknowledgements, email/reminders and full HR operations dashboards remain pending. Published onboarding checklists, account linking, own-profile contact editing and in-app notifications are implemented. Shared workflow code introduced in Phase 3 still needs integration into Phase 2 request types.

## Phase 3 time and leave

- Calendar/schedule breadth: optional-holiday selection, year duplication, split shifts, automatic rotation across different shifts, richer recurrence, post-punch shift reassociation and a unified leave/attendance calendar.
- Attendance breadth: CSV/Excel/device ingestion adapters and jobs, additional correction types/attachments, repeated-lateness and advanced break rules, processing-run recovery, full review states, bulk tools and live provisional dashboards.
- Leave breadth: annual/fiscal entitlement variants, probation/notice eligibility, supporting documents, carry-forward, expiry/credit-lot consumption, encashment, sandwich rules, partial cancellation and richer cancellation eligibility.
- Workflow/notification breadth: dynamic manager/group routes, delegation, escalation, scheduled reminders and email delivery; full configuration/history administration and complete pagination.
- Overtime/comp-off breadth: prior-work authorization, requested time-window review, expiry, cancellation/reversal, and reconciliation when previously compensated attendance is reopened. Salary processing remains outside scope.
- Release checks: authorized local browser journeys, all 36 original critical scenarios at production-like volume, background tenant-context/retry tests once jobs exist, Excel/specialized analytics, module entitlements and production/dedicated deployment acceptance.

The next work should implement these as working vertical workflows with explicit unsupported-feature rejection, scope/tenant tests and actual UI/API integration. Do not mark a phase complete by checking only its core subset or by presenting placeholder data.

## Phase 4 payroll — reviewed 28 November 2026

Core monthly payroll configuration, versioned components/structures, safe decimal formulas, independently approved dated salary assignments, attendance/leave-based calculations, immutable run snapshots and approval/finalization controls are implemented. Manual-input and My Salary screens/APIs exist. Private PDF payslip generation/release/download APIs have been added; their HR/ESS screens are still missing. Payment tables alone do not constitute a payment workflow.

Pending: complete payslip screens/templates/fonts; payment services, bank adapters and partial/failed reconciliation; salary revisions/arrears; loans/advances/repayments; controlled full/final settlement; verified statutory adapters and registrations; monetary overtime pricing; reports/dashboard; drafts/pagination/search and payroll-group scopes; the complete 42-scenario acceptance matrix, browser verification and production deployment. See `PHASE_4_DEVELOPMENT.md` for exact file/API coverage, test evidence and supported-policy limits. Earlier Phase 0–3 gaps remain separate work.

## Phase 5 recruitment and employee lifecycle — 28 November 2026

Follow-up development is tracked in `PHASE_5_COMPLETION_PROGRESS.md`, with the full 24-feature baseline in `PHASE_5_COMPLETION_GAPS.md` and final unchecked acceptance in `PHASE_5_ACCEPTANCE.md`. Stage 2 now adds tested administration/withdrawal/capacity controls, private PDF resume versions and reviewed merges, notes, application withdrawal, shared email templates/outbox/SMTP attempt tracking and paginated activity. Deployment/browser acceptance is tracked separately; whole feature acceptance remains incomplete.

The deployed recruitment core includes versioned sources/reasons/pipelines, scoped manpower drafts and independent approval, private budgets, approved-capacity job openings, separate candidate identities/private compensation, multiple applications, frozen pipeline versions, controlled manual stage changes, immutable events and a live dashboard. V22–V23 are applied locally. The final core regression suite passes 135 tests; frontend build passes. The explicitly approved 13 Academy demo permissions were applied without account, employee-link or membership-scope changes.

Browser checks passed for configuration publication, candidate registration/profile, preserved draft selections, submission by dev.admin, independent approval by academy.admin, approved job creation/opening, application creation, Received-to-Screening transition/history, board placement and dashboard totals. These are synthetic local fixtures. See `PHASE_5_DEVELOPMENT.md` for exact evidence and remaining browser coverage.

Pending: interview scheduling/conflicts, immutable scorecards and assessments; selection/offer approvals and private letters; controlled employee conversion/onboarding; probation reviews; dated promotion/transfer and canonical salary-revision integration; assets; ESS resignation/notice changes; exit tasks/clearances; canonical payroll final settlement and exit letters; full reports and all 41 original critical scenarios. Core breadth also remains for configurable codes, cancellation/closure administration, complete pagination/filtering, duplicate merging, private resumes/scanning and communications. Missing payroll settlement, salary-revision and general document services remain real dependencies. Phase 5 is not complete.

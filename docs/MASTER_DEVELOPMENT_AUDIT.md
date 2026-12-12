# Master implementation audit and ordered backlog

Inspected 6 December 2026 against [the master brief](MASTER_DEVELOPMENT_REQUIREMENTS.md). This supersedes older status summaries, not their requirements or historical test evidence. Work continues in the existing application. Status is acceptance against the whole feature, not the presence of a table, permission, API or screen.

Allowed statuses: NOT_STARTED, IN_PROGRESS, IMPLEMENTED_NOT_VERIFIED, BLOCKED, COMPLETED_AND_TESTED. The brief's Complete/Partial/Missing/Blocked gap labels are recorded separately. A dependency on future work is not an external blocker: such work stays NOT_STARTED until begun. R0 is now COMPLETED_AND_TESTED for the agreed controlled local release gate; all later workstream statuses remain as audited below. This is not production acceptance or full original Phase 5 acceptance.

## Inspected baseline and reuse rules

Backend paths below are relative to `backend/src/main/java/com/company/hrerp`; frontend paths to `frontend/src`. Persistence is principally JDBC with Flyway and PostgreSQL RLS, despite JPA dependencies. Current source contains V1–V30. The local database was initially read at V26 on 6 December; after passing regression, controlled deployment validated the chain and applied V27–V30. **V1–V30 are now applied and immutable.** Use V31+ for later schema changes.

- Platform: `platform/tenant`, `identity`, `infrastructure/security`, `infrastructure/tenancy`, organization masters and V1–V10 provide Keycloak sessions/JWTs, memberships, permissions, tenant switching, organizational scope and database isolation. `TenantTransactions` uses REQUIRES_NEW; cross-domain atomic operations need explicit helpers inside one transaction, not nested public wrappers. Automated tests use signed JWTs and actual PostgreSQL, not an H2 substitute. Provisioning, subscription entitlements, invitations and production operations remain separate baseline gaps; see `PENDING_WORK.md`.
- Employee: `employee/EmployeeService`, `EmployeeRepository`, `people/EmployeeWizard.tsx`, `EmployeeProfile.tsx`, V3–V6 provide registration, code generation, duplicate checks, current/past employment assignments, manager validation and history. Future assignment changes are rejected. Probation/confirmation fields are not review workflows. User linking does not create identity accounts.
- ESS/onboarding: `onboarding/OnboardingService`, `operations/Onboarding.tsx`, `SelfService.tsx`, V6–V9 provide own profile/contact policies, notifications and versioned task instances with acknowledgements/history. `SelfServicePolicies.tsx` configures editable profile fields; it is not company policy publication.
- Time/leave: `time`, `leave`, corresponding frontend modules and V11–V18 provide dated calendars/policies, punches/corrections, periods, approved leave ledger, overtime and compensatory credits. Reuse finalized sources; approved overtime is not yet a verified monetary pricing adapter.
- Payroll: `payroll/PayrollConfigurationService`, `PayrollRunService`, `PayrollInputService`, `PayslipService`, `PayrollSelfService`, `SalaryCalculator`, frontend payroll pages, V19–V21 provide initial approved salary assignments and monthly calculations/review/finalization with immutable sources. Do not build a second financial engine. `PHASE_4_DEVELOPMENT.md` retains additional core UX/reporting/statutory gaps.
- Recruitment: `recruitment/RecruitmentService`, `CandidateService`, `InterviewService`, `AssessmentService`, `SelectionService`, matching DTOs/controllers, frontend recruitment pages, V22–V30 provide administration, private resumes, merge, notes, scheduling, private evaluations, assessments and independently approved selection/reservation. Later offers/conversion remain absent. Old application pipeline versions must stay frozen.
- Workflow: `shared/workflow/WorkflowService`, domain handlers and `time/Approvals.tsx` supply versioned independent decisions, inbox, context and history. Extend domain handlers; never substitute another approval engine. Financial and private evaluation context requires separate rights on every decision.
- Documents: `shared/document/GeneratedDocumentStore`, `FinancialPdf`, `PdfUploadValidation` and V21/V25 provide immutable private payslip/candidate PDFs, structural PDF checks and purpose-specific authorization. No general HR letter template or issued-letter module. Structural parsing is not a certified malware scanner.
- Email: `shared/notification/EmailService`, `EmailTransport`, V26/V30 and `CandidateCommunications.tsx` provide template versions, immutable recipient/content snapshots, dispatch events and verified interview invitations. SMTP acceptance is distinct from delivery. Ambiguous sends are UNCERTAIN and cannot be blindly retried. Production transport remains disabled. Current source's interrupted test must be rerun, not counted as passed.
- Deployment: `compose.yml`, existing Dockerfiles/nginx, `.env.example`, PostgreSQL bootstrap and Keycloak realm fixtures. Secrets in `.env` are not copied into audit output. No automatic demo permission expansion. Main runtime grants and disposable test fixture roles are different.

## Stage 0 — release and integration stabilization

### R0.1 — COMPLETED_AND_TESTED; gap: Complete for the local release gate
- Existing code: all modules and migrations above; nine `*Test.java` suites including `TenantIsolationTest`, frontend TypeScript/Vite build. No frontend test script currently exists.
- Closed gap: final full regression passed 171 tests, no failures/errors/skips, including expired interview-send lease recovery; frontend production builds passed; fresh V1–V30 and controlled V26→V30 upgrade succeeded; runtime health/session and browser checks passed. Evidence: `MASTER_DEVELOPMENT_PROGRESS.md`. Earlier 150/170-test runs remain historical evidence.
- Dependencies: Docker Desktop and disposable PostgreSQL; existing local database/identity volumes.
- Changes: run actual tests/builds, fix demonstrated defects, preserve V1–V26 checksums, deploy only verified pending migrations, retain logs and record exact counts.
- Risks: tenant context leakage with four pooled test connections; nested transactions; existing data loss; stale frontend/backend combinations.
- Tests: full Maven verify; TypeScript/Vite production build; fresh Flyway migrations under non-superuser runtime/migration roles; existing core API/security regressions; local health/session checks.
- Acceptance: zero unexplained failures/skips, validated upgrade and local runtime, results and any limits explicitly recorded in `MASTER_DEVELOPMENT_PROGRESS.md`.

### R0.2 — COMPLETED_AND_TESTED; gap: Complete for all required R0 browser scenarios
- Existing: `Manpower.tsx`, `Candidates.tsx`, `CandidateSupport.tsx`, `Interviews.tsx`, `Assessments.tsx`, `Selections.tsx`, configuration pages, services and V22–V29. Earlier browser evidence covers core requisition/job/candidate transitions and administration safeguards only.
- Closed gap: all 16 R0 browser actions passed on synthetic Academy data, including private resume upload/attachment/download, 2/2 panel completion, practical result, independent selection approval and reserved=1/unreserved=0. Reproduced and fixed duplicate-key forms, reservation display and recruitment approval cache invalidation; final deployed reruns passed. Evidence in progress report. Original Phase 5 multi-round/offer acceptance is separately pending.
- Dependencies: deployed V27–V30; explicitly authorized fixture rights; a newly published selectable pipeline (old synthetic P5_GENERAL cannot select); independent approver; synthetic candidates only.
- Changes: prepare bounded optional demo permission script separately; create date-aware synthetic fixtures through actual UI; retain old graphs, employee links and application history.
- Risks: unauthorized grants; accidental employment decisions; stale UI caches; private salary/feedback leakage; over-reserved positions.
- Tests: real browser actions plus actual HTTP/PG privacy, panel-completion and selection-capacity race tests. Record failed actions as failures, never as acceptance.
- Acceptance: every R0 browser scenario in the brief passes, correct vacancy reservation and preserved history visible; required negative security cases pass.

### R0.3 — COMPLETED_AND_TESTED; gap: Complete for local verified invitation acceptance
- Existing: V26/V30, EmailService verified-domain queue/claim/recovery, InterviewService invitation API, interview invitation UI and capture-only loopback SMTP integration fixture.
- Closed gap: interrupted invitation test passed in the current full regression (final 171 tests); actual UI preview matched recipient and revised zoned schedule/location; stale dispatch rejected; explicit cancellation/history verified. Real loopback SMTP tests cover acceptance, failure, concurrency and no blind uncertain retries. Additional expired-lease recovery test verifies the ten-minute guard, tenant isolation, UNCERTAIN outcome, lock release and no resend. External mailbox delivery remains unconfigured and uncertified; production SMTP remains off.
- Dependencies: R0.1/R0.2, communication permissions and a published INTERVIEW template.
- Changes: finish verification of actual recipient/rendered schedule/version, prevent stale invite dispatch and reschedule/send races, preserve uncertain-send reconciliation; keep production SMTP off.
- Risks: sending obsolete times, duplicate mail after provider ambiguity, leaked salary/template variables, stuck send lease.
- Tests: immutable snapshot and recipient, stale source 409, blocked concurrent reschedule during SMTP DATA, successful lease release, local SMTP failure and no blind retry of accepted/uncertain mail.
- Acceptance: tests and preview/history evidence pass; no network delivery outside the test sink; documented distinction between queued, accepted, uncertain and delivered.

### R0.4 — COMPLETED_AND_TESTED; gap: Complete for the current local release checks
- Existing: `AccessService`, membership directory, scoped transactions, forced RLS, purpose-filtered documents, explicit authorization in security-definer directory/availability functions, separate evaluation and compensation policies.
- Closed gap: current full real PostgreSQL/HTTP security regression and approved role-gated synthetic browser journey passed. Private document download matched original bytes; separate requester/approver sessions used. No new accounts or membership scopes, SMTP enablement, offer/payroll/lifecycle grants or production security certification.
- Dependencies: R0.1–R0.3 and controlled QA roles.
- Changes: verify wrong tenant/branch/entity, wrong document purpose, evaluator-only visibility and compensation restrictions; retain explicit identity/scope guards in security-definer code.
- Risks: security-definer functions seeing memberships beyond the caller, recursive interview/panel policies, overbroad financial context and document access.
- Tests: real PostgreSQL/HTTP suite, pure evaluator fixtures, private record SQL denial, independent approver and stale/concurrent capacity cases.
- Acceptance: no private feedback/compensation/document or cross-scope leak; deployment roles remain explicit and bounded.

## Stage 1 — offers and shared letter foundation

### R1.1 Offer management — NOT_STARTED; gap: Missing
- Existing: SelectionService approved selections, reserved positions and `offer_started` guard; shared RECRUITMENT_OFFER domain/catalog placeholders; no offer service/controller, persistence or UI.
- Missing: draft/version/submit/approve/preview/issue/release/accept/decline/expire/withdraw/revise and immutable candidate response history.
- Dependencies: accepted R0, R1.2, shared workflow/email/document services and compensation authorization.
- Changes: add tenant-aware offer/version/response/history migration; domain handler and APIs; connected offer UI; approved selection and capacity binding; version-specific authorized response receipts.
- Risks: releasing unapproved compensation, replacing issued PDFs, stale acceptance, double capacity consumption or release, unauthorized candidate identity inferred from email.
- Tests: full lifecycle, stale revisions, idempotency/concurrency, expiry/withdrawal obligations, private salary/PDF, tenant/scope and browser independent approval/release.
- Acceptance: only approved immutable offer versions can be released and accepted; responses/history are authenticated, auditable and exactly once; later conversion can prove eligibility.

### R1.2 HR letter/template foundation — NOT_STARTED; gap: Partial (private PDF infrastructure only)
- Existing: GeneratedDocumentStore, FinancialPdf, PDFBox and private purposes, payslip downloads and candidate attachments. Email templates are plain text mail, not HR letter templates.
- Missing: draft/published tenant templates, safe approved variables, entity branding/signatory, preview, immutable issued copies and employee/candidate visibility for all nine requested letter kinds.
- Dependencies: canonical private store and domain-specific permissions/eligibility; R1.1 first consumer, R3/R5 later consumers.
- Changes: extend canonical purpose policies/store; bounded non-executable template parser/renderer shared with existing PDF infrastructure; version and issued-document records; configuration/preview/download screens and APIs.
- Risks: arbitrary template execution, unauthorized variables, cross-entity branding, overwriting released copies and salary exposure.
- Tests: unknown/malformed variables, escaping and limits, valid PDF/content/layout render inspection, immutable version/hash, wrong owner/purpose/tenant rejection, authorized preview/issue/reissue.
- Acceptance: offer issuance uses this foundation; other letter kinds share it and are issued only by their approved domain flows. A configured future letter kind is not a completed lifecycle workflow.

## Stages 2–3 — conversion and onboarding

### R1.3 Candidate conversion — NOT_STARTED; gap: Missing
- Existing: EmployeeService registration/duplicate/code/history logic; CandidateService canonical merged identities; nullable application employee FK; payroll initial assignment workflow. No conversion endpoint or receipt.
- Missing: joining confirmation, reviewed prefill, accepted-offer guard, exactly-once canonical employee creation/link, approved salary integration and optional authorized account invitation.
- Dependencies: R1.1, employee/organization/payroll domains; account provisioning capability if optional invitation is enabled.
- Changes: extract reusable in-transaction employee creation helper, conversion receipt/links/history and APIs/UI. Reuse canonical salary submission/approval; do not translate offer amount into invented salary components or bypass approval.
- Risks: nested REQUIRES_NEW partial commits, duplicate employee on retry, merged identity collisions, cross-entity links and unapproved salary/account rights.
- Tests: concurrent/repeated conversion, invalid offer/org/master, duplicate employee, complete rollback, code generation/history and salary authorization; browser conversion to linked profile.
- Acceptance: joining confirmation creates exactly one employee/assignment with preserved recruitment references; salary follows the payroll domain and account access follows authorized identity policy.

### R1.4 Recruitment onboarding — NOT_STARTED; gap: Partial (standalone onboarding works)
- Existing: OnboardingService templates, frozen task instances, owner assignment, acknowledgements/verification/history; `operations/Onboarding.tsx`.
- Missing: reviewed conversion-to-onboarding selection/owner, source links, no-duplicate orchestration and navigation from candidate to employee to onboarding.
- Dependencies: R1.3, existing onboarding rights/templates and real owner memberships.
- Changes: reuse start validation through an in-transaction helper; add bounded conversion/source link and idempotent start command; review and navigation UI.
- Risks: duplicate tasks, silently adopting newest template version, unauthorized owner, employee committed without intended onboarding state.
- Tests: repeated/concurrent start, wrong tenant/owner/template, frozen version/history, rollback and browser task completion.
- Acceptance: converted employee enters the existing reviewed onboarding workflow exactly once with preserved source and template references.

## Stage 4 — payslips and salary revisions

### R2.1 Payslip frontend — NOT_STARTED; gap: Partial (working backend)
- Existing: PayslipService/Controller, V21 private PDFs and generation/release/own-download routes; MySalary only. No HR/ESS payslip pages.
- Missing: HR period/group/entity/employee filters, status, preview/download, authorized release/bulk partial errors/audit; ESS month/year/released history/net salary/download.
- Dependencies: finalized payroll, current permissions and canonical document APIs.
- Changes: connected React pages/routes/types; reuse generation/download and release endpoints. Add only required scoped filtering/history/bulk API support if current contracts lack it; do not regenerate PDFs in the UI.
- Risks: unreleased or another employee's PDF, exposing private financial list data, bulk partial success hidden as total success.
- Tests: existing PDF/security integration tests plus real HR generation/release and own-only ESS download/browser filters/error handling.
- Acceptance: authorized HR releases actual finalized payslips; correct employee can download only their released copies, with real status/history.

### R2.2 Salary revision — NOT_STARTED; gap: Partial (initial assignments only)
- Existing: PayrollConfigurationService approved date-bounded assignments, overlap/finalized-period checks and SalaryCalculator proration.
- Missing: revision request/comparison/approval, controlled splitting/end dates, mid-period and future activation, links/history; cannot overwrite existing assignment values.
- Dependencies: payroll assignment/workflow model, effective-date executor shared with R3.6, later R2.3.
- Changes: canonical payroll revision aggregate/handler/end-and-replace operation, due application, APIs and comparison/history screens; promote consumers later use the same API.
- Risks: overlapping salary periods, retrospective changes to finalized runs, partial approval/apply, incorrect proration.
- Tests: temporal boundary/overlap/concurrency, mid-month calculation, rejected and future approval, finalized snapshot preservation and privacy/browser.
- Acceptance: approved revisions apply once on valid dates with old salary and finalized payroll intact; backdated effects reference arrears instead of rewriting payments.

## Stage 5 — arrears, advances and payments

### R2.3 Arrears — NOT_STARTED; gap: Missing
- Existing: immutable finalized payroll sources/results, canonical component calculator and manual inputs. No revision-linked arrear service.
- Missing: affected-period detection, original/revised breakdown, approval and exactly-once supplementary input/payment binding.
- Dependencies: R2.2, original finalized payroll, canonical input/run workflow.
- Changes: revision/period/result-linked arrear calculation and receipt records, snapshots, review/approval APIs/UI and controlled payroll input adapter.
- Risks: duplicate payment, wrong historical rules/proration, changing original final payroll and sensitive salary leakage.
- Tests: backdated multi-period/mid-period cases, immutable source comparison, repeated/concurrent posting, rejection and private access.
- Acceptance: independently approved differences reconcile to original finalized payroll and post exactly once without modifying it.

### R2.4 Loans and advances — NOT_STARTED; gap: Missing
- Existing: payroll deduction components/manual inputs; schema/reference preparation is not a lending service.
- Missing: request/approval/disbursement, schedule, deduction receipts, outstanding ledger, early settlement and history.
- Dependencies: canonical payroll inputs/results, explicit applicable deduction policy and R2.5 payment evidence where used.
- Changes: restricted loan/advance workflow, immutable financial events and payroll posting links; request/review/disburse/reconcile/history screens/APIs.
- Risks: treating approval as disbursement, duplicate deductions, inconsistent balances and invented legal deduction limits.
- Tests: approval/disbursement separation, partial/early repayment, failed payroll/retries/reconciliation, scope/privacy and financial decimal boundaries.
- Acceptance: actual confirmed disbursement and repayments produce an auditable balance; each payroll deduction posts once within verified applicable rules.

### R2.5 Payment batches — NOT_STARTED; gap: Partial (evidence schema only)
- Existing: finalized payroll and V21 payment-evidence foundations; no functional batch/export/reconciliation module.
- Missing: batch selection, provider-format export, actual payment references/status/failure/partial reconciliation and authorized history.
- Dependencies: finalized runs; verified bank specification for a bank adapter. No speculative bank format.
- Changes: canonical batches/items and settlement references, export receipts independent of paid status, reconciliation commands and restricted screens.
- Risks: exported equals paid, duplicate batch/item, bank-detail leak, partial payment falsely settled.
- Tests: duplicate selection, concurrent/repeated reconciliation, failed/partial payments, amount totals, authorized exports and fixture spec validation.
- Acceptance: export never marks paid; confirmed evidence reconciles exact payable amounts with preserved audit and explicit outstanding balances.

## Stage 6 — settlement foundation

### R2.6 Full and final settlement — NOT_STARTED; gap: Missing
- Existing: payroll calculator, source snapshots, approved attendance/leave/overtime metadata and private financial workflows; no settlement service.
- Missing: canonical draft/input-resolution/calculate/review/approve/finalize/payment flow for final salary, adjustments, arrears, encashment, incentives, advances and authorized recoveries/deductions.
- Dependencies: R2.2–R2.5, verified applicable financial policies; R4/R5 later provide real recovery/exit references.
- Changes: payroll-owned settlement aggregate, input links/receipts and immutable calculation snapshots; independent approval, payment integration and restricted UI/APIs.
- Risks: duplicate salary/recovery/payment, fabricated asset/notice inputs, changing finalized payroll, unverified statutory rules and premature exit completion.
- Tests: real-source reconciliation, duplicate employee settlement, overlapping payroll/recovery guards, stale inputs, decimals, independent approval and privacy.
- Acceptance: auditable final financial result references authoritative sources and payment tracking, preserves finalized payroll and does not itself complete an exit.

## Stages 7–8 — career lifecycle

### R3.1 Probation reviews — NOT_STARTED; gap: Partial (employee fields only)
- Existing: employee probation dates and manager assignments; no review service/page.
- Missing: due review list/reminders, manager assessment, HR review, recommendation, extension and immutable history.
- Dependencies: employee hierarchy, dated policy, shared workflow/notifications and R3.6 execution.
- Changes: versioned policy/review/event records, scoped manager/HR commands and review/due dashboard.
- Risks: review by wrong manager/tenant, missing extension history, duplicate reminders or future state applied early.
- Tests: due boundaries, manager authorization, repeated extension/review, policy snapshots and browser review.
- Acceptance: authorized dated assessments/extensions preserve history and notify once without an unapproved confirmation.

### R3.2 Confirmation — NOT_STARTED; gap: Partial (basic confirmation fields)
- Existing: employee fields/status history and shared workflow; no confirmation request/decision/letter.
- Missing: manager recommendation, approval, due application, letter and notification.
- Dependencies: R3.1/R3.6 and R1.2.
- Changes: confirmation handler/request linked to review; canonical dated employee update and issued letter, connected review/detail UI.
- Risks: status before approval/date, duplicate application, inaccurate historical employment and unauthorized letters.
- Tests: reject/approve/future/retry, immutable history and authorized letter generation/download/browser.
- Acceptance: approved confirmation applies once on the effective date and releases the proper immutable letter under authorization.

### R3.3 Promotions — NOT_STARTED; gap: Partial (dated assignment foundation)
- Existing: employee designation/grade assignments and history; no promotion approval service/UI.
- Missing: comparison/proposal/reason/approval, effective application, canonical salary revision reference and letter.
- Dependencies: R3.6, R2.2 and R1.2.
- Changes: promotion request/handler and due executor adapter; reuse assignment and revision services; comparison/history UI.
- Risks: overwriting current designation, salary bypass, inconsistent effective dates and stale employee changes.
- Tests: independent approvals, future/repeated application, conflicting assignment/revision, privacy and actual browser history.
- Acceptance: approved promotion creates correct dated assignment/history and linked approved salary/letter without rewriting earlier records.

### R3.4 Transfers — NOT_STARTED; gap: Partial (organization assignments only)
- Existing: organization masters, employee dated assignments, time/leave/payroll scoped policies; no transfer workflow.
- Missing: approved branch/department/location/legal-entity request, impact review and deliberate policy/group/hierarchy transitions.
- Dependencies: R3.6, time/leave/payroll validation and letter foundation.
- Changes: transfer impact snapshot, domain handler, atomic due assignment and policy reconciliation; current/proposed review UI and history.
- Risks: wrong entity access, stale schedules/holiday/leave/payroll mappings and modifications to finalized periods.
- Tests: cross-tenant rejection, source/target authorization, incompatible mappings, future conflict, finalized period preservation and browser views.
- Acceptance: approved transfer applies correct dated organization and policy mappings with historical/finalized records intact.

### R3.5 Manager changes — NOT_STARTED; gap: Partial (manager validation exists)
- Existing: EmployeeService manager/cycle checks and assignment history; no approved change workflow.
- Missing: proposed manager/effective date/reason/approval, due application and notification.
- Dependencies: R3.6 and actual active manager assignments.
- Changes: manager-change handler and canonical assignment adapter, request/review/history UI.
- Risks: cross-tenant/circular hierarchy, simultaneous reciprocal changes, stale manager scope and duplicate history.
- Tests: indirect cycles, concurrent changes, future dates, wrong tenant/manager and browser hierarchy/history.
- Acceptance: valid independent approval changes reporting once on its effective date and preserves the former hierarchy.

### R3.6 Effective-dated execution — NOT_STARTED; gap: Partial (past/current dated writes)
- Existing: EmployeeService refuses future assignment changes; dated employment/history schema and tenant transaction infrastructure.
- Missing: persisted approved due commands, authorized per-tenant worker, claiming/retry/idempotency, conflict/correction/reconciliation UI.
- Dependencies: shared identity/tenant job authorization, canonical employee and payroll helpers.
- Changes: durable execution receipts and status/history; explicit tenant-context worker and domain adapters; scoped monitoring/correction screens.
- Risks: applying before date, partial multi-domain updates, lost/duplicate jobs, stale assignments and worker context bleeding between tenants.
- Tests: controlled clock, restart/retry/concurrency, date-range constraints, tenant isolation, stale source conflicts and atomic rollback.
- Acceptance: future approved changes execute once at the correct date, preserve valid ranges/history and surface failures for authorized reconciliation.

## Stage 9 — assets

### R4.1 Categories — NOT_STARTED; gap: Missing
- Existing: organization/scoped master conventions only; no asset category implementation.
- Missing: tenant-configurable category CRUD/status/history.
- Dependencies: shared scope/audit; R4.2 consumer.
- Changes: dedicated bounded category persistence/APIs/UI, reference-safe deactivation.
- Risks: cross-tenant references or deleting categories used by assets.
- Tests: duplicate code, tenant isolation, deactivation/references and browser configuration.
- Acceptance: actual authorized categories can be maintained and selected without altering historical asset classifications.

### R4.2 Register — NOT_STARTED; gap: Missing
- Existing: no asset service/controller/schema/page.
- Missing: code/name/category/serial/manufacturer/model/entity/branch/condition/status and restricted purchase details.
- Dependencies: R4.1, organization masters and dedicated financial asset visibility.
- Changes: tenant-aware register/event schema, state rules, search/detail/history screens and APIs.
- Risks: duplicate identity, private purchase cost, impossible status transitions and cross-scope exposure.
- Tests: identity constraints, financial field redaction, scope/RLS, valid transitions and browser record maintenance.
- Acceptance: real assets and preserved status/purchase history are maintained within correct organization and financial rights.

### R4.3 Allocation — NOT_STARTED; gap: Missing
- Existing: employee directory and shared notification infrastructure only.
- Missing: employee/asset/issuer/issue/expected-return/condition, acknowledgement and allocation history.
- Dependencies: R4.2 and current authorized employees.
- Changes: allocation records with DB uniqueness for active asset allocation, transactional issue/acknowledge endpoints and HR/ESS UI.
- Risks: double allocation, inactive/wrong-scope employee, mutable issue condition.
- Tests: concurrent allocation, repeated receipt, wrong employee acknowledgement, tenant/scope and browser.
- Acceptance: an asset has at most one active allocation; issuer and employee acknowledgement are authenticated and immutable.

### R4.4 Returns — NOT_STARTED; gap: Missing
- Existing: no return implementation.
- Missing: return date/receiver/condition/damage/loss decision and acknowledgement.
- Dependencies: R4.3, dedicated authorized recovery workflow if a financial claim is made.
- Changes: atomic close-allocation/return receipt/state transitions and restricted history UI/APIs.
- Risks: duplicate return, backdated impossible history, silently charging employee or making damaged asset available.
- Tests: concurrent/repeated returns, valid dates/status, condition transitions, authorization and browser.
- Acceptance: actual return closes the proper allocation once, preserves condition/receiver evidence and separates recovery approval.

### R4.5 Integrations — NOT_STARTED; gap: Missing
- Existing: onboarding tasks, employee/ESS shells and future settlement/exit interfaces.
- Missing: allocation-backed onboarding, profile/My Assets, actual exit obligations and approved recovery links.
- Dependencies: R4.2–R4.4, R2.6 and R5.
- Changes: projections/navigation and domain-backed task/clearance adapters using real allocations.
- Risks: checkbox-only fake asset clearance, duplicate recovery and asset cost leakage in ESS.
- Tests: assigned-only ESS visibility, outstanding allocation blocks exit when configured, return resolves obligation and recovery posts once.
- Acceptance: onboarding/profile/ESS/exit all refer to the same asset records and approved financial obligations.

## Stages 10–11 — resignation and exit

### R5.1 Resignation — NOT_STARTED; gap: Missing
- Existing: own employee resolution, shared approval engine and document infrastructure; no resignation domain.
- Missing: ESS dates/reason/comments/attachment, manager→HR→optional final approval, rejection, withdrawal and amendments.
- Dependencies: employee hierarchy, R1.2 private attachments/letters and R5.2; asset/settlement interfaces before full exit work.
- Changes: resignation aggregate/frozen route and amendments/history, ESS/HR review forms and notifications.
- Risks: unauthorized self/manager identity, overlapping resignations, unapproved termination and changing last-working date after financial binding.
- Tests: independent decisions, wrong employee/tenant, amendments/withdrawal/concurrency and browser submission/review.
- Acceptance: approved, versioned resignation establishes an authorized last-working date without prematurely ending employment/access.

### R5.2 Notice and waiver — NOT_STARTED; gap: Missing
- Existing: employment dates/classification only; no notice policy calculator/workflow.
- Missing: effective-dated notice policy, required/served/shortfall calculation, approved waiver/buyout and last-working-date history.
- Dependencies: R5.1, explicit tenant policy; authorized financial recovery via R2.6.
- Changes: versioned policy/calculation snapshot and independent waiver/amendment handler, comparison/review UI.
- Risks: invented legal policy, off-by-one dates, unauthorized recovery and duplicate settlement charges.
- Tests: date boundaries and configured counting rules, policy changes, approval/rejection, linked recovery idempotency and browser.
- Acceptance: approved notice result and waivers are reproducible and any recovery is explicitly authorized once.

### R5.3 Exit checklist — NOT_STARTED; gap: Missing
- Existing: onboarding offers reusable versioned-task design, but is not an exit service.
- Missing: tenant exit templates/versions, frozen required tasks, owners/due dates, applicability and history.
- Dependencies: R5.1/R5.2, real asset/settlement interfaces.
- Changes: exit-specific aggregate reusing shared conventions, publish/start/detail/task APIs and connected configuration/operation UI.
- Risks: newest template retroactively changing exits, missing required owners, duplicate exit instances and fake completion.
- Tests: frozen publication, repeated start, required-task guards, scoped ownership/history and browser.
- Acceptance: approved resignation creates one reviewed frozen exit checklist with actual accountable owners.

### R5.4 Handover — NOT_STARTED; gap: Missing
- Existing: employee hierarchy and private document service only.
- Missing: knowledge transfer/work/property handover evidence, recipient acceptance, follow-up and audit.
- Dependencies: R5.3 and authorized recipient membership.
- Changes: handover records and immutable independent acceptance/actions, upload/evidence references and task UI.
- Risks: self-acceptance, wrong recipient, unauthorized attachments and overwritten evidence.
- Tests: recipient authorization, repeat/stale actions, required evidence and browser acceptance/history.
- Acceptance: required handovers have explicit independent acceptance and preserved evidence before exit completion.

### R5.5 Independent clearances — NOT_STARTED; gap: Missing
- Existing: no exit IT/HR/asset/finance service; notification/workflow primitives only.
- Missing: real department owners, IT revocation checklist, HR documents/interview, asset return/recovery and finance obligation decisions.
- Dependencies: R5.3/R5.4, R4, R2.4–R2.6 and account-access policy/specification.
- Changes: separate permissioned clearance records/decisions, live obligation checks, scoped review UI and immutable audit.
- Risks: one user auto-clearing departments, stale outstanding allocation/balance, broad financial/disciplinary visibility and speculative identity revocation.
- Tests: independent owners, unresolved/live obligation changes invalidate readiness, unauthorized decisions, tenant/privacy and browser.
- Acceptance: each required department records its own authorized decision backed by current source evidence; no automatic collective approval.

### R5.6 Settlement integration — NOT_STARTED; gap: Missing
- Existing: no exit integration; R2.6 must be the financial owner.
- Missing: verified last-working-date/input linkage, settlement readiness/status and payment conditions.
- Dependencies: R2.6, R5.1–R5.5 and approved recovery sources.
- Changes: unique exit↔settlement binding and authorized input adapter/status projection; finance UI navigation.
- Risks: duplicate salary/recovery, inconsistent dates, fabricated paid state and financial exposure in ordinary exit context.
- Tests: duplicate linkage, stale date/clearance inputs, rejected settlement, partial payment and privacy/browser.
- Acceptance: finance uses one canonical auditable settlement linked to the exit and records actual payment state without duplicate deductions.

### R5.7 Exit completion — NOT_STARTED; gap: Missing
- Existing: employee status/history foundation; no guarded exit completion or relieving-letter service.
- Missing: due-date and all configured approval/handover/clearance/settlement checks, effective EXITED status, authorized access policy and letters.
- Dependencies: R5.1–R5.6, R3.6, R1.2 and specified identity access integration.
- Changes: atomic idempotent completion command/receipt, dated employee status adapter, explicit account policy command and issued relieving/experience documents; final review screen.
- Risks: terminating early, bypassing clearance, repeated status/documents, deleting history or revoking unrelated tenant memberships.
- Tests: every missing prerequisite blocks, concurrent completion, future date, wrong scope, history retention, access-policy boundaries and complete browser journey.
- Acceptance: only authorized ready exits complete once at the proper date; actual final status, immutable letters/history and permitted access changes reconcile.

## Stage 12 — remaining shared HR operations

### S2.1 General HR letters — NOT_STARTED; gap: Partial
- Existing: private document primitives; R1.2 is the canonical foundation.
- Missing: authorized general letter requests/previews/issued versions and employee letter history beyond domain issuance.
- Dependencies: R1.2 and request/workflow rights.
- Changes: extend the shared foundation's request/history views, never a second renderer/store.
- Risks: employee salary/signatory disclosure and bypassing lifecycle issuance criteria.
- Tests: template version/owner/purpose authorization, preview/issue/download and browser.
- Acceptance: employee can access only explicitly released authorized immutable HR letters; lifecycle letters require their domain eligibility.

### S2.2 Employee document verification and expiry — NOT_STARTED; gap: Partial
- Existing: employee profile/document metadata conventions and private candidate/PAYSLIP store; no complete verified employee upload/expiry workflow.
- Missing: employee-purpose private upload/version, verifier decision/reason, expiry policy, reminders and restricted administration.
- Dependencies: canonical storage/validation, authorized verifier and tenant-context scheduler.
- Changes: purpose-specific metadata/policies and version/verification/reminder receipts; HR/ESS review/history screens.
- Risks: exposing identity documents, replacing verified content, duplicate reminders and mistaking structural PDF validation for malware certification.
- Tests: frozen verified version, wrong verifier/owner, expiry boundaries, idempotent reminders and browser private downloads.
- Acceptance: verification refers to the exact authorized private version; expiry reminders are dated and deduplicated without disclosure.

### S2.3 Profile change approvals — NOT_STARTED; gap: Partial
- Existing: direct permitted contact edits and ESS field policies, EmployeeService validation/history.
- Missing: requests for approval-required fields, before/after comparison, stale-source check and approved canonical apply.
- Dependencies: field-policy configuration, WorkflowService and employee write helpers.
- Changes: staged change aggregate/domain handler and review UI while retaining existing permitted direct edits.
- Risks: arbitrary field updates/privilege changes, lost concurrent changes and private field exposure.
- Tests: allowed-field whitelist, stale base version, independent approvals, scope/history and browser.
- Acceptance: approval-required edits affect the employee only after authorized approval and preserve old/new history.

### S2.4 HR request center — NOT_STARTED; gap: Missing
- Existing: approval inbox/notifications and employee identity only; no general case management.
- Missing: tenant request categories, submission, assignment/status, authorized comments/evidence, resolution/history and ESS tracking.
- Dependencies: shared workflows/documents and explicit category-specific access.
- Changes: scoped request aggregate/APIs and HR/ESS queues/detail UI.
- Risks: confidential cases exposed by generic HR rights, unauthorized assignment and unverifiable resolution.
- Tests: ownership/assignment/category privacy, state transitions, idempotency/history and browser.
- Acceptance: employee tracks real requests through accountable restricted HR decisions with preserved evidence and audit.

### S2.5 Policies and acknowledgement — NOT_STARTED; gap: Missing
- Existing: ESS field-edit policies are unrelated; private docs/notifications can be reused.
- Missing: company policy drafts/published versions, audience/effective dates, required acknowledgements and immutable receipts.
- Dependencies: document/letter publication primitives, real employee audience and scheduler where needed.
- Changes: one canonical publication/acknowledgement module reused later by P7.4; HR publication and ESS reading/history UI.
- Risks: retroactive replacement, unauthorized audience, acknowledging unseen version and duplicate receipts.
- Tests: published version/audience boundaries, immutable acknowledgements, scope and browser.
- Acceptance: targeted employees acknowledge the exact policy version and HR can audit real outstanding acknowledgements.

### S2.6 Announcements — NOT_STARTED; gap: Missing
- Existing: recipient-owned in-app notifications; no company announcement publication module.
- Missing: scoped audience, scheduling/expiry, safe content, publication history and employee feed.
- Dependencies: memberships/employee audience, canonical notification service.
- Changes: tenant publication records and approved audience resolution, publisher/feed screens.
- Risks: cross-branch disclosure, unsafe content, duplicate fanout and showing expired/future messages.
- Tests: audience/clock/HTML safety, retries/history and browser.
- Acceptance: authorized audiences see actual active announcements with controlled publication and preserved history.

### S2.7 HR dashboard — NOT_STARTED; gap: Partial
- Existing: module dashboards, onboarding lists, own profile and shared approval inbox; no complete cross-module HR action summary.
- Missing: scoped pending approvals/actions, overdue onboarding/documents/probation and source navigation/count reconciliation.
- Dependencies: actual module projections; expose only implemented sources.
- Changes: permission-aware summary API and connected dashboard cards/links; no placeholder totals.
- Risks: leaking financial/private case counts or mismatched list totals from broader scope.
- Tests: counts reconcile to scoped lists, denied sources omitted, empty/loading/error states and browser navigation.
- Acceptance: displayed totals and pending actions match real authorized records and lead to usable work queues.

## Stages 13–16 — integration and subsequent phases

### I13 Whole-system acceptance — NOT_STARTED; gap: Missing
- Existing: actual PostgreSQL/HTTP regression and partial module browser evidence.
- Missing: the 48 master end-to-end scenarios across hiring/career/payroll/assets/exit and dedicated-mode acceptance.
- Dependencies: Stages 0–12 accepted with real domain integrations.
- Changes: extend meaningful integration/security tests and reproducible synthetic browser runbook; verify upgrades and shared/dedicated configurations.
- Risks: individually passing modules failing atomic cross-domain flows, stale jobs and exaggerated completion claims.
- Tests: all brief scenarios, full regression, browser journeys, migration upgrade and deployment health.
- Acceptance: traceable evidence for each scenario and feature; no unresolved critical lifecycle/security/financial defect.

### P6.1–P6.10 Performance — NOT_STARTED individually; gap: Missing
- Features: KPI master; goals/targets; rating schemes; performance cycles; self-appraisal; manager evaluation; final appraisal; PIP; promotion recommendations; reports.
- Existing: employee hierarchy/organization, versioned definitions, approvals/documents and reporting primitives only. No performance domain/schema/routes/screens/tests.
- Missing: each of the ten feature groups in the master brief. Assessment recruitment scores are not employee appraisals.
- Dependencies: accepted critical R1–R5 and I13; P6.9 must call R3.3 promotion rather than create another promotion system.
- Changes: implement ten scoped feature increments with immutable cycle/rating snapshots, evidence, independent review/moderation and actual employee reports.
- Risks: manager visibility beyond assignment, retrospective rating changes, unauthorized PIP/HR moderation and double promotion.
- Tests: each feature's role/tenant/privacy/workflow/history/weighted-score invariants and complete appraisal→acknowledgement→promotion browser journey.
- Acceptance: each feature separately satisfies section 18 of the brief; Phase 6 is not started merely because goals or interview scorecards exist elsewhere.

### P7.1 Training — NOT_STARTED; gap: Missing
- Existing: employee/organization and document primitives only; no training module.
- Missing: catalog/calendar/nominations/attendance/completion/assessments/certificates/skills/reports.
- Dependencies: stabilized lifecycle, shared letters/documents and employee scopes.
- Changes: actual training sessions/enrollments/results/skill evidence, restricted APIs and HR/ESS screens.
- Risks: fabricated completion/certificates and unrelated employee results exposed.
- Tests: capacity/enrollment/concurrency, actual attendance/result/certificate eligibility, scoped reports and full browser journey.
- Acceptance: training participation and verified outcomes update a traceable skill matrix with authorized evidence/certificates.

### P7.2 Discipline — NOT_STARTED; gap: Missing
- Existing: no incident/discipline service; letters/workflows are future reuse points.
- Missing: incidents/categories/warnings/show-cause/explanations/reviews/decisions/follow-up and restricted history.
- Dependencies: R1.2, case-specific authorization and established lifecycle.
- Changes: restricted case records and independent decisions/evidence/issued letters; specific HR/employee response UI.
- Risks: exposing sensitive records in ordinary profiles/reports or denying employee response history.
- Tests: case-level privacy, independent decisions, immutable letters/response timeline and browser.
- Acceptance: authorized participants complete auditable cases without disclosure to ordinary manager/HR roles.

### P7.3 Grievances — NOT_STARTED; gap: Missing
- Existing: no confidential grievance module; generic future HR requests do not establish this capability.
- Missing: confidential submission/categories/assignment/investigation/review/resolution/appeal/escalation/closure.
- Dependencies: explicit case-level privacy, authorized investigators, documents and workflow.
- Changes: separate protected case access/evidence/audit, configured escalation and restricted queues/UI.
- Risks: complainant/investigation disclosure through reports, notifications or inherited manager access.
- Tests: unauthorized manager/HR/admin application access denied unless specifically authorized, participant boundaries, appeal/history and browser.
- Acceptance: complete real case workflow with protected evidence/access/audit and configured independent review.

### P7.4 Policy and compliance — NOT_STARTED; gap: Missing
- Existing: S2.5 will own policy publications; legal entities and time/payroll source snapshots are reusable, not statutory certification.
- Missing: handbook integration, compliance calendar/alerts/document tracking, verified jurisdiction configuration/registers/returns/reports.
- Dependencies: S2.2/S2.5, verified authoritative law/applicability/jurisdiction/effective dates before production rules or exports.
- Changes: extend canonical policy module, add compliance obligations/evidence/adapters only from verified specifications.
- Risks: duplicate policy systems, stale law/rates, wrong applicability and unauthorized regulatory data.
- Tests: version/applicability boundaries, source reconciliation, due alert idempotency, approved fixture specifications and scoped UI/reports.
- Acceptance: applicable configured obligations and authorized outputs reconcile to verified dated requirements and real evidence.

### P8.1 Engagement — NOT_STARTED; gap: Missing
- Existing: employee identity/notifications only; no engagement module.
- Missing: recognition/appreciation/employee of month/feedback/surveys/suggestions/welfare/calendar.
- Dependencies: accepted earlier phases, explicit audience and feedback confidentiality rules.
- Changes: incremental real records and workflows, scoped publication and employee participation screens.
- Risks: identifying confidential survey respondents, duplicate voting/awards and wrong audience.
- Tests: eligibility/privacy/duplicate participation, publication/date boundaries and browser.
- Acceptance: actual configured engagement activities collect and expose only authorized outcomes with history.

### P8.2 Analytics — NOT_STARTED; gap: Partial (module reports only)
- Existing: scoped time CSV reports, payroll/recruitment module summaries; no complete cross-module analytics.
- Missing: turnover/attrition/funnel/attendance/leave/payroll/lifecycle/performance/training analyses with defined measures.
- Dependencies: accepted canonical domain histories, P6/P7 for their measures, P8.3 access-aware reporting.
- Changes: documented date/denominator definitions and scoped real-source projections; connected reports with reconciled drill-down.
- Risks: misleading denominators, salary/case leakage, double counts across employee transfers/merged candidates.
- Tests: reconciled fixture measures, temporal boundaries, privacy/filter scope and browser drill-down/export.
- Acceptance: every metric is defined, reproducible and reconciles to authorized source records; unavailable domains are not mocked.

### P8.3 Reporting engine — NOT_STARTED; gap: Partial (individual exports)
- Existing: actual time CSV endpoints and permission conventions; no generalized report-definition/scheduling engine.
- Missing: allowed definitions/columns/filters, CSV/Excel, schedules and per-report scopes.
- Dependencies: verified domain projections and authorized tenant-context jobs/delivery.
- Changes: whitelisted query definitions and fields, bounded execution/export, saved schedules and scoped UI.
- Risks: arbitrary query execution, spreadsheet formula injection, schedule owner losing rights, bulk sensitive export.
- Tests: column/filter whitelist, export safety/limits, current authorization at execution, tenant job isolation and browser.
- Acceptance: authorized users run/schedule real reports within current permissions and receive reconciled safe exports.

### P8.4 Expansion — NOT_STARTED; gap: Missing specifications
- Existing: SHARED/DEDICATED deployment mode and local Docker conventions only.
- Missing: additional country, device/recruitment/accounting/reporting integrations and dedicated deployment requirements.
- Dependencies: actual client/provider specifications and authoritative localization requirements.
- Changes: audit each supplied specification and implement only authorized defined adapters; no speculative integration code.
- Risks: invented API/bank/statutory formats, cross-client credentials and incompatible dedicated deployments.
- Tests: provider contract/sandbox fixtures and deployment/localization isolation once specifications exist.
- Acceptance: each explicitly requested integration passes its verified contract and operational acceptance; unspecified integrations stay NOT_STARTED.

## Backlog priority and execution gates

1. R0.1/R0.3 regressions and controlled upgrade completed. Main V1–V30 are immutable; preserve the recorded test/health/mail evidence for later regression.
2. R0.2/R0.4 local browser/security gate completed. User explicitly approved `infrastructure/dev/seed-master-r0-permissions.sql`; applied its exact 15 rights to the two existing Academy HR fixture recipients after bounded validations, verified count 15. This supersedes the unanswered six-right Stage 2 QA proposal. SMTP stays off; future permissions require their own explicit authorization.
3. **Next: Stage 1**, implement R1.1 and only necessary R1.2 foundation together, with complete offer approval/document/response tests and browser acceptance.
4. Stages 2–3: canonical conversion, then onboarding linkage. Identity invitations require actual account-provisioning integration and authorization; never infer identity from candidate email.
5. Stages 4–6: payslip UI/revisions → arrears/advances/payments → canonical settlement. Verify bank/legal specifications before those particular adapters; continue unrelated work if specifications are absent.
6. Stages 7–8: probation/confirmation then promotion/transfers/manager changes and reliable due execution, reusing salary revisions.
7. Stage 9: assets and real allocation/return obligations.
8. Stages 10–11: resignation/notice then checklist/handover/independent clearances/settlement integration/guarded completion.
9. Stage 12: finish shared Phase 2 gaps; pull only needed canonical foundations earlier.
10. Stage 13: all 48 end-to-end acceptance scenarios and deployment validation. Only then proceed to Stages 14–16 in order; maintain individual P6.1–P6.10 statuses.

Per-stage evidence belongs in `MASTER_DEVELOPMENT_PROGRESS.md`. Existing Phase 4/5 requirement documents and older logs remain historical evidence, never substitutes for current acceptance.

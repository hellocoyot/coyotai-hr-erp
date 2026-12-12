# Phase 5 completion gap analysis

Historical baseline below, retained for traceability. For current source status and execution order as of 6 December 2026 use [Master audit](MASTER_DEVELOPMENT_AUDIT.md). Documents/email, interview scheduling/evaluation, assessments and selection now have implementations and integration tests; whole-workflow acceptance remains separately tracked.

Inspection date: 28 November 2026. Scope: `PHASE_5_COMPLETION_REQUIREMENTS.md`, all 24 feature groups. This is the implementation baseline, not acceptance. No feature is COMPLETED_AND_TESTED against the complete new brief at baseline. Existing services use JDBC repositories, strict DTOs and Flyway, not separate JPA entities for each domain.

## Evidence and shared dependencies

Inspected recruitment controllers/services/DTOs, V22–V23 policies and grants, recruitment React forms/API calls, `TenantIsolationTest` recruitment cases, `PipelineRulesTest`, shared workflow/notification/document services, employee assignment services, onboarding creation and payroll development evidence. V1–V23 are already applied locally and must not be rewritten. Preserve original requirements and existing tests. A fresh run of the 135-test baseline is recorded separately in the execution report.

Existing references below are relative to `backend/src/main/java/com/company/hrerp/` and `frontend/src/`. API prefixes are `/api/v1/tenant/{tenantId}`. Every new feature must enforce API permissions, RLS, branch/entity scope, input validation, concurrency and immutable audit; a table or screen alone never establishes completion.

- Workflow: `shared/workflow/WorkflowService`, `workflow_routes`, immutable route versions, instances/actions; `/workflows/*`; `time/Approvals.tsx`. Reuse independent decisions and cancellation helper. Add domain handlers and domain-specific permissions as needed.
- Identity: `AccessService`, `MembershipDirectory`, `TenantTransactions`; never grant demo permissions automatically or infer identity from candidate email. Helpers called inside tenant transactions must not start nested REQUIRES_NEW transactions.
- Employee: `employee/EmployeeService`, `EmployeeRepository`; `employees`, `employee_employments`, `employee_assignments`, `employee_history`; `/employees/*`; `people/`. Basic current/dated changes exist; future changes are rejected. Reuse validation and history, refactoring transaction helpers where needed.
- Onboarding: `onboarding/OnboardingService`; versioned templates/tasks/instances/history; `/onboarding/*`; `operations/Onboarding.tsx`. Working independently; no recruitment linkage. Owners must already have appropriate membership rights.
- Documents: `shared/document/GeneratedDocumentStore` and `FinancialPdf`; `private_generated_documents` currently requires employee, PAYSLIP and PDF. No resume uploads, general HR letter templates, malware scan workflow or issued HR letters. Extend the canonical private store with purpose-specific access rather than duplicating it. Add actual file validation and safe downloads.
- Notifications: `shared/notification/NotificationService`; recipient-owned in-app notifications only. Email templates, delivery outbox, retries/failure evidence and a verified transport are missing. Never report queued email as delivered.
- Payroll: `payroll/PayrollConfigurationService`, `PayrollRunService`, `PayrollInputService`, `PayslipService`; monthly salary/run/input/payslip schemas and UIs. Salary revision/arrears, loans, payment reconciliation and full/final settlement are absent. Implement these in payroll before lifecycle consumers; no second engine or fabricated clearance state.
- Tests: 135 previously passing, including 94 real PostgreSQL/HTTP tests, seven pipeline rules, calculator/PDF regressions. Selected local recruitment browser journeys are documented in `PHASE_5_DEVELOPMENT.md`; the full new 55-scenario list remains open.

## Workstream A

### A1 — PARTIALLY_IMPLEMENTED
- Backend: `recruitment/RecruitmentService`, `RecruitmentDtos`, `RecruitmentController`; shared workflow domain RECRUITMENT_REQUISITION.
- Frontend: `recruitment/Manpower.tsx` request list/draft/detail/history, `time/Approvals.tsx` review.
- Database: `manpower_requisitions`, `requisition_budgets`, private budget events, public recruitment events and shared workflows (V22).
- APIs: GET/POST `/recruitment/manpower-requests`, PATCH `/{id}`, POST `/{id}/submit`, GET `/{id}/history`.
- Tests/working: draft/idempotency, independent approval, financial visibility, tenant/branch isolation; browser creation/edit/submission/approval. Capacity allocation to jobs is atomic.
- Missing/changes: cancel draft, requester withdrawal, authorized approved cancellation, close, filled/remaining summary, capacity administration, obligation guards and affected-user notifications.
- Dependencies: workflow withdrawal, job/application lifecycle; accepted offers and conversion later supply binding obligations and filled positions.
- Complete when: draft → approval → jobs → hires → capacity adjustment → authorized closure, rejected/stale/concurrent/unauthorized paths and browser acceptance pass.

### A2 — PARTIALLY_IMPLEMENTED
- Backend: RecruitmentService/DTOs/controller, `PipelineRules`.
- Frontend: `RecruitmentConfiguration.tsx`, job forms in `Manpower.tsx`, board in `Candidates.tsx`.
- Database: recruitment definitions/immutable versions, job openings, recruitment events (V22).
- APIs: definitions GET/POST, POST `/{id}/versions`; jobs GET/POST, POST `/{id}/status`, GET history.
- Tests/working: graph validation, protected stage rejection, frozen versions, job allocation/cancellation, dates/scope; browser published pipeline and opened vacancy.
- Missing/changes: version activation, cloning, richer job detail/edit, explicit reopening, guarded closure, capacity adjustment and full configuration acceptance.
- Dependencies: A1 capacity and A3 live applications; later offers/hires must guard closing/reallocation.
- Complete when: configure/clone/version/deactivate → publish/pause/reopen → hire within capacity → close, retaining old application graphs under concurrency.

### A3 — PARTIALLY_IMPLEMENTED
- Backend: `CandidateService`, `CandidateDtos`, `CandidateController`.
- Frontend: `Candidates.tsx`, recruitment dashboard.
- Database: candidates, separate compensation/events, applications and immutable candidate events (V23).
- APIs: candidates GET/POST/PATCH/detail/history; applications GET/POST/detail/stage-transition; dashboard GET.
- Tests/working: normalized email/phone duplicates, multiple applications, compensation privacy, frozen pipeline, tenant/branch/origin editing; browser registration/profile/application/stage event/board.
- Missing/changes: secure resume versions/application attachment, non-destructive reviewed merge, notes, explicit withdrawal, ownership/filter breadth, communication templates/outbox/status/failure evidence and complete timeline.
- Dependencies: shared private storage and notifications/email transport; future interviews/results/offers must retain original identity and history across merges.
- Complete when: multi-job candidate with versioned resume, safe merge, authorized communication and complete history passes UI/API/security and delivery tests.

### A4 — NOT_IMPLEMENTED
- Backend/frontend/APIs: none; reserved ROUND/SCORECARD definition kinds and interview permission catalog are not functional modules.
- Database: no interview, panel, schedule/evaluation/event entities.
- Tests/working: no scheduling/evaluation tests; pipeline evaluation gates currently reject advancement.
- Missing/changes: round/scorecard configuration, time-zone-safe schedules, interviewer/candidate conflict checks, reschedule/cancel/no-show/completion, assigned interviewer scorecards, restricted feedback, immutable scores and history; schedule/detail/evaluation screens.
- Dependencies: A3 application identity, shared definitions/member discovery/notifications; evaluator access must not expose unrelated candidate or HR feedback.
- Complete when: multiple rounds, conflict/race/time-zone validation, independent scorecards and authorized review pass browser/integration tests.

### A5 — NOT_IMPLEMENTED
- Backend/frontend/APIs: no assessments or selection handlers/screens; selection permission/domain declarations only.
- Database: no assessment definitions/assignments/results or selection requests.
- Tests/working: only protected SELECTED manual-transition rejection exists.
- Missing/changes: configurable type/template/criteria/max/pass marks, scheduled evaluator assignment and immutable results, interview/assessment summary, proposed designation/date/private salary and shared selection approval.
- Dependencies: A4 evaluations, A1/A2 capacity, financial access, workflow domain handler.
- Complete when: scored assessments and interviews → capacity-checked approved selection → offer eligibility; duplicates/races/private-score access tested.

### A6 — NOT_IMPLEMENTED
- Backend/frontend/APIs: no offer service, handler, PDF issuance or screen; catalog/domain placeholders only.
- Database: no candidate offer/version/response/issued-letter entities.
- Tests/working: generic offer-stage transitions blocked; payslip PDF test is not an offer test.
- Missing/changes: draft/submit/approve/reject/generate/release/accept/decline/expire/withdraw, immutable revisions, signatory/terms/validity, private compensation and restricted preserved PDFs.
- Dependencies: A5 approved selection, canonical HR template/document extension, payroll salary structure and notifications.
- Complete when: approved version released and accepted → joining eligibility, preserving issued content and invalidating stale revisions; security/UI tests pass.

### A7 — NOT_IMPLEMENTED
- Backend/frontend/APIs: EmployeeService registration exists separately; no conversion command/form integration.
- Database: `candidate_applications.employee_id` nullable FK only; no conversion receipt/idempotency entity.
- Tests/working: candidate creation tests confirm no employee is created; no conversion tests.
- Missing/changes: joining confirmation, employee-form prefill/verification, duplicate validation, canonical employee creation helper, exactly-once candidate link and approved salary integration.
- Dependencies: A6 accepted valid offer, Phase 1 registration/code generation and canonical payroll approved assignment.
- Complete when: concurrent/repeated conversion creates one employee with initial history and preserved application/offer, without automatic account rights.

### A8 — NOT_IMPLEMENTED
- Backend/frontend/APIs: OnboardingService and onboarding pages work independently; no recruitment adapter or conversion UI selector.
- Database: existing onboarding versions/instances/tasks/history; no recruitment source link/unique conversion relationship.
- Tests/working: earlier onboarding tests exist, no accepted-offer-to-onboarding test.
- Missing/changes: template applicability selection, HR owner/task assignment, conversion transaction helper/link, duplicate guard and actual recipient notifications.
- Dependencies: A7, existing onboarding and valid already-authorized task owners; no automatic membership creation.
- Complete when: accepted offer → joined employee → frozen assigned onboarding once, with rollback/retry/UI evidence.

## Workstream B

### B1 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: employee probation status/end-date fields and ordinary employment editing in Phase 1; no policy/review/extension entities, endpoints or screens.
- Tests/working: basic date validation only, no review workflow.
- Missing/changes: versioned applicable probation policy, scheduled reviews/reminders, manager recommendation, HR review, reasoned/limited extension approval and preserved old dates.
- Dependencies: employee history, workflow, reliable tenant-bound scheduled processing and notifications.
- Complete when: due review → recommendation → independently approved dated extension, boundaries/retries/history tested through UI.

### B2 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: confirmation fields and basic employment edit only; no confirmation request/approval/letter module.
- Tests/working: confirmation date validation, not an approved confirmation journey.
- Missing/changes: manager recommendation, configurable route, approved effective confirmation, employee update/history, issued letter and notice.
- Dependencies: B1 review, employee transaction helper, HR letters and scheduler for future dates.
- Complete when: status stays unchanged before approval/effective date, then applies once and releases authorized letter; regression/UI tests pass.

### B3 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: designation/grade assignment edits/history in employee service/pages; no promotion request/approval entity/API/UI.
- Tests/working: ordinary assignment behavior, not promotion/payroll integration.
- Missing/changes: captured current/proposed assignment, effective date/reason/docs, independent approvals, future processing, preserved assignment, salary link and letter.
- Dependencies: B8 processing/history, B6 canonical revision, private documents.
- Complete when: future approved promotion applies only when due, old snapshots remain intact and linked salary/letter states are verified.

### B4 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: organization master selectors and employee dated edits exist; no approved transfer requests, policy-impact review or future processing.
- Tests/working: prior organization/assignment constraints, not complete transfer acceptance.
- Missing/changes: branch/department/location/entity requests, captured baseline, independent route, effective-date conflicts, shift/calendar/leave/payroll applicability review and history.
- Dependencies: employee history, time/leave/payroll canonical services and B8 scheduler; finalized sources must remain immutable.
- Complete when: all four transfer forms apply at correct dates with tested source/policy impacts and scoped UI.

### B5 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: employee reporting-manager selector/assignment field; no manager-change request workflow.
- Tests/working: self/circular/cross-tenant validation in EmployeeService; no future approved-change journey.
- Missing/changes: request/captured baseline/effective date, independent approval, due-time hierarchy revalidation, history and notifications.
- Dependencies: shared workflow, employee validation/helper and B8 reliable application.
- Complete when: approved relationship applies once at due date, including concurrent hierarchy-cycle rejection and authorized history.

### B6 — BLOCKED (missing canonical payroll dependency)
- Backend/frontend/API/database foundation: payroll salary assignment approval and structures exist; no revision/arrears engine or linked lifecycle screen.
- Tests/working: initial salary assignment/run tests; no lifecycle revision tests.
- Missing/changes: finish canonical payroll revision approval/activation, old assignment closure, linked lifecycle reference and backdated arrears exactly once.
- Dependencies: complete missing Phase 4 revision service in payroll first, then B3/B4 integration; never rewrite finalized payroll.
- Complete when: approved lifecycle revision changes dated salary and generates reconciled adjustment where applicable, with no duplicate payment and private UI.

### B7 — NOT_IMPLEMENTED
- Backend/frontend/APIs/database: no asset register/category/allocation/return entities or screens.
- Tests/working: none.
- Missing/changes: configurable categories, codes/serial/condition/org, unique active allocation, issuance/employee acknowledgement, return/damage/loss/receipt/history, restricted purchase data and onboarding/exit links.
- Dependencies: employee scope/ESS, onboarding tasks, exit clearances and authorized payroll recovery references.
- Complete when: create → allocate once → acknowledge → return/exception → clearance under races, tenant isolation and browser verification.

### B8 — PARTIALLY_IMPLEMENTED (earlier-phase foundation only)
- Backend/frontend/API/database: EmployeeService/Repository and employee history/profile, dated employment/assignments; history endpoints exist independently.
- Tests/working: preserved historical assignments/basic edits. Future dates deliberately rejected; no lifecycle request/approval linkage.
- Missing/changes: common request/event provenance, old/new values/effective date/approver/application metadata, conflict prevention, tenant-bound due jobs with retry/idempotency, authorized correction, historical resolution integration.
- Dependencies: shared workflow and canonical employee/time/payroll sources; B1–B6 supply event types.
- Complete when: all lifecycle actions resolve correct historical assignments, future changes stay pending until due, duplicate jobs are harmless and finalized time/payroll hashes stay unchanged.

## Workstream C

### C1 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: own-employee ESS and workflow exist; no resignation records/screens/routes.
- Tests/working: ESS identity isolation, not resignations.
- Missing/changes: own dated resignation/reason/docs, one active resignation, manager/HR/final approval, withdrawal, immutable history/notifications; no automatic account disablement.
- Dependencies: ESS, shared workflow, private attachments and C2 policy snapshot.
- Complete when: employee submit → independent decisions → approved notice/exit or permitted withdrawal; duplicate/scope/UI tests pass.

### C2 — NOT_IMPLEMENTED
- Backend/frontend/APIs/database: no notice policy/versions, resolved calculation or waiver/extension requests.
- Tests/working: none.
- Missing/changes: effective employment/category/probation applicability, calendar/working-day calculation, holiday/weekly-off rules, frozen dates/shortfall/waiver, independent amendments and payroll-authorized recovery reference.
- Dependencies: C1, Phase 3 calendars and canonical settlement for monetary recovery; no separate financial calculation.
- Complete when: policy snapshot reproducibly calculates approved last day/shortfall, amendments preserve history and downstream settlement consumes approved adjustments once.

### C3 — NOT_IMPLEMENTED
- Backend/frontend/API/database foundation: onboarding templates provide a reusable design, not exit clearance tables.
- Tests/working: no exit template tests.
- Missing/changes: versioned exit templates/conditional tasks, owner role, mandatory/evidence/approval flags, due dates and frozen exit instance tasks with source links.
- Dependencies: C1/C2, role assignment discovery and notification services.
- Complete when: template revision does not change active exits and every frozen task preserves ownership/conditions/evidence with scoped UI.

### C4 — NOT_IMPLEMENTED
- Backend/frontend/APIs/database: no handover records, evidence, receiver acceptance or screens.
- Tests/working: none.
- Missing/changes: assigned handover/responsible receiver/dates/docs, submission distinct from acceptance, immutable history and mandatory gate.
- Dependencies: C3 frozen tasks, scoped employee/member directory, private attachments and notifications.
- Complete when: employee submits → assigned receiver independently accepts/rejects with evidence; incomplete required work blocks completion.

### C5 — NOT_IMPLEMENTED
- Backend/frontend/APIs/database: no clearance module; onboarding task completion is not clearance.
- Tests/working: none.
- Missing/changes: separately authorized IT/HR/asset decisions, evidence/history, task gates, outstanding allocation check and authorized damage/loss exceptions. No unverified external account revocation.
- Dependencies: C3, B7 asset records, private evidence and configured account-deactivation policy.
- Complete when: each role can clear only its responsibility, asset obligations block exit, and all mandatory gates are tested through UI.

### C6 — BLOCKED (missing canonical financial dependencies)
- Backend/frontend/APIs/database: monthly payroll sources exist; no finance clearance, loans/advance service or settlement readiness API/UI.
- Tests/working: no finance clearance tests.
- Missing/changes: canonical finance obligations query, restricted finance review/evidence/approval, verified loan/recovery/payroll/settlement readiness; never default absent data to cleared.
- Dependencies: missing Phase 4 loan/advance/recovery/payment/settlement services and C3 clearance roles.
- Complete when: real financial obligations resolve through payroll, authorized finance approval is preserved and outstanding/unknown obligations block exit.

### C7 — BLOCKED (missing canonical settlement service)
- Backend/frontend/APIs/database: PAYROLL_SETTLEMENT route/catalog reserves a domain only; no settlement calculations/handler/screens.
- Tests/working: no full/final settlement tests.
- Missing/changes: build canonical payroll settlement for verified last day/finalized time/leave/pending inputs/authorized adjustments, independent finance approval/finalization/payment tracking; link one exit and expose verified state.
- Dependencies: finish Phase 4 settlement and payment/obligation support first; C1/C2/C5/C6 verified sources.
- Complete when: exit supplies verified inputs → payroll calculates/approves/finalizes/pays exactly once → exit sees verified state, preserving old payroll under race/retry tests.

### C8 — BLOCKED (exit and letter/settlement dependencies)
- Backend/frontend/API/database foundation: employee EXITED status/basic lifecycle validation and payslip PDF storage; no exit completion command or released HR exit letters.
- Tests/working: earlier employee status tests are not exit acceptance.
- Missing/changes: resignation acceptance/relieving/experience/no-dues templates and issued versions; independently authorized completion validating last day, mandatory handover/clearances/assets/settlement, idempotent employee status/history and configured access action.
- Dependencies: C1–C7, canonical employee mutation, HR letters/private storage and explicit account policy; no employee/history deletion or external revocation without integration.
- Complete when: incomplete gates reject; fully cleared exit completes once, preserves all records and releases authorized frozen documents with tested ESS access.

## Execution order and acceptance gates

Follow the requested Stage 1–12 order. Documented dependency adjustment: extend the canonical document service during Stage 2 for resumes and Stage 4 for HR letters; implement the missing canonical payroll revision/settlement dependencies before their Stage 7/11 integrations. Do not proceed beyond Stage 2 until critical recruitment core tests pass. Later Stage 2 obligations (accepted offers/hires) must be re-tested after Stage 4/5 adds those states. Keep all 24 final checklist items unchecked until their whole UI/API/security/business acceptance criteria pass, including applicable critical scenarios from the new brief.

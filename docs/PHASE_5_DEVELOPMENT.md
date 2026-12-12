# Phase 5 recruitment and employee lifecycle

## Inspection and reuse

The supplied brief is preserved in `PHASE_5_REQUIREMENTS.md`. Earlier phases have working core modules, not full completion of every prior requirement. Phase 5 must not fabricate missing dependencies.

The subsequent all-pending completion brief is preserved in `PHASE_5_COMPLETION_REQUIREMENTS.md`. See `PHASE_5_COMPLETION_GAPS.md` for the 24-feature baseline and `PHASE_5_COMPLETION_PROGRESS.md` for current implementation/test/deployment increments. Its Stage 1–12 numbering differs from this original brief's stage numbering. The final acceptance checklist remains 0/24 until whole business workflows pass.

- Tenant identity/transactions: `TenantTransactions`, `AccessService`, PostgreSQL RLS and tenant-aware foreign keys.
- Employee identity/history: `EmployeeService`, `EmployeeRepository`, `employees`, dated `employee_employments`/`employee_assignments` and `employee_history`. Candidate identity must remain separate until controlled conversion.
- Organization references: existing legal entities, branches, departments, designations, grades, work locations and employment classifications.
- Shared approvals: `WorkflowService`/`WorkflowDomain`, versioned routes, independent approvers, immutable actions and in-app notifications. Extend subject support for recruitment rather than creating parallel approval tables.
- Onboarding: existing immutable templates, frozen tasks, assignees and task histories. Do not treat onboarding completion as exit clearance.
- Attendance/leave/payroll: existing dated sources and finalized snapshots. Salary revisions, arrears, loans and final settlement are incomplete; integrations must remain blocked until the canonical payroll module implements them.
- Documents: `FinancialPdf` and `GeneratedDocumentStore` currently support fixed-template payslips. General HR letter templates, resumes/private upload scanning and offer/exit issuance conditions are not implemented.
- Frontend: existing shell, route permissions, API/CSRF helpers, forms, tables, loading/error states and ESS navigation.

## Ordered checklist

- [x] Stage 1: inspect the actual implementation and preserve requirements.
- [x] Stage 2 core: source/reason/pipeline versions, manpower drafts/approval, job capacity and dashboard foundation.
- [x] Stage 3 core: candidate identity, exact duplicate detection, applications, paginated directory and controlled stage history; list/board UI.
- [ ] Stage 2–3 breadth: configurable automatic codes, complete cancellation/closure/draft and source activation UX, richer history pagination, recruiter filters, authorized duplicate merging, resumes/upload scanning and communications.
- [ ] Stage 4: interview rounds/scheduling/conflicts, immutable evaluations and assessment results.
- [ ] Stage 5: selection/offer approvals, versioned private letters, accepted-offer conversion and onboarding integration.
- [ ] Stage 6: probation policy/review, dated extension/confirmation and letters.
- [ ] Stage 7: approved promotions/transfers, employee-history integration, finalized-source guards and canonical salary revisions.
- [ ] Stage 8: configurable asset register, allocations, acknowledgements, returns and histories.
- [ ] Stage 9: ESS resignation, notice policy versions, approval, withdrawal, waiver/extension.
- [ ] Stage 10: frozen exit tasks, independent clearances, asset/finance gates and controlled completion.
- [ ] Stage 11: canonical payroll settlement linkage, authorized exit documents and final employment/account policy.
- [ ] Stage 12: reports, permissions/scopes, all 41 critical scenarios, Phase 0–4 regressions, builds and browser acceptance.

## Verification

Baseline: 120 passing tests through Phase 4. Applied migrations V1–V21 remain unchanged; new changes start at V22. New permissions must not be automatically granted to existing demo accounts.

The final core suite passed **135 tests, 0 failures/errors/skips**, including the full Phase 0–4 regressions, 94 PostgreSQL/HTTP integration cases and seven pipeline rule tests. Evidence: `.local/phase5-core-final-tests.log`. PostgreSQL 17, actual HTTP/JWT requests, runtime RLS and disposable tenants are used. Frontend TypeScript/Vite build passes (`.local/phase5-core-frontend-final.log`); recruitment is loaded as a separate route chunk. The existing main-bundle size warning remains.

On 28 November 2026 the local Docker backend/frontend deployment succeeded (`.local/phase5-core-deploy.log`). Flyway V22 and V23 are applied successfully and must remain immutable. Backend health returned UP and frontend returned HTTP 200.

V22 adds immutable recruitment definition versions, manpower drafts/budgets/private budget history, approved job capacity, public recruitment events and shared recruitment approval subjects. V23 adds candidate identity, separately protected expected compensation/history, multiple applications, frozen pipeline references and immutable candidate/stage events. No employees or accounts are created during candidate registration or application.

Source files: `recruitment/RecruitmentService`, `RecruitmentDtos`, `PipelineRules`, `CandidateService`, `CandidateDtos` and controllers; frontend `recruitment/` screens and authorized shell/routes. Existing shared workflow and member discovery are extended, preserving tenant/organization and independent-decision checks. Generic moves cannot enter or retract protected selection/offer/joining stages; incomplete evaluation/assessment gates fail closed.

The current implementation supports tenant, assigned-branch and legal-entity scopes provided by the platform. Dedicated department, TEAM and direct-report scopes remain prior-phase gaps. Configuration publication requires tenant scope. Candidate origin is immutable; cross-branch visibility follows a visible application, without authorizing edits to another origin branch's candidate identity.

The user explicitly approved `infrastructure/dev/seed-phase5-recruitment-permissions.sql` with “Approve Academy recruitment demo grants”. It was applied after deployment on 28 November 2026: BEGIN, validation DO, INSERT 0 13, COMMIT. It grants only the listed 13 recruitment permissions to the existing Academy fixture HR role used by `dev.admin` and `academy.admin`, validates recipients/scopes, and does not grant future interview/offer/exit rights. Accounts, employee links and membership scopes were not changed.

## Observed local browser acceptance

Using the deployed frontend at `http://localhost:5273`, `dev.admin` in Academy published source `P5_WALKIN`, hiring reason `P5_NEW` and pipeline `P5_GENERAL` version 1. The pipeline has RECEIVED → SCREENING → REJECTED. The synthetic candidate `P5_CAND_001` (Demo Recruit, `phase5.candidate@example.test`) was registered with B.Com, 12 months total/6 months relevant experience, availability 15 December 2026 and a separately authorized expectation of INR 55,000. Profile/history showed the saved values and registration event.

`dev.admin` published the `P5_MANPOWER` independent approval route and created `P5_REQ_001` for two positions with a private INR 45,000–60,000 budget. Reopening the draft preserved organization, classification, reason, route, dates and budget selections. Submission showed PENDING_APPROVAL. After signing out of both application and identity provider, `academy.admin` saw the assigned request, authorized budget and requirements, approved it, and saw the immutable approval action and APPROVED status.

`academy.admin` created `P5_JOB_001` for one approved position, selected the frozen pipeline and Development administrator recruiter, and opened it for 28 November–31 December 2026. An application for the synthetic candidate was created at RECEIVED, moved to SCREENING with a reason, and displayed the saved stage event and pipeline version. Board view placed the application in the Screening column. Dashboard showed one open position, zero pending manpower approvals, one candidate and one application at SCREENING. These synthetic records remain available locally; no conversion or employee/account creation was performed by these recruitment workflows.

Browser acceptance still pending: multiple applications for one candidate, duplicate-rejection UX, the full role/scope/responsive matrix, job capacity/cancellation edge cases and later lifecycle workflows. API tests cover core duplicate, multi-application, frozen-version, scope and capacity behavior; this does not substitute for those remaining browser checks.

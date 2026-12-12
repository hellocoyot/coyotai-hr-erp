# Phase 5 complete-workstream acceptance

Completion brief: `PHASE_5_COMPLETION_REQUIREMENTS.md`. Historical evidence: `PHASE_5_COMPLETION_PROGRESS.md`. Current stabilization evidence and ordered continuation: `MASTER_DEVELOPMENT_PROGRESS.md` and `MASTER_DEVELOPMENT_AUDIT.md`. Updated 6 December 2026.

**0/24 fully accepted.** Checkboxes represent complete business workflow acceptance, not scaffolding or isolated passing tests. A1–A3 have working tested core/incremental functionality; B8 has earlier employee-history foundations. Later hiring/offer and exit dependencies must pass before the corresponding whole features are checked.

## A — recruitment and hiring
- [ ] A1 Manpower requisitions and approvals — PARTIALLY_IMPLEMENTED.
- [ ] A2 Job openings and recruitment pipeline — PARTIALLY_IMPLEMENTED.
- [ ] A3 Candidate management and ATS — PARTIALLY_IMPLEMENTED.
- [ ] A4 Interview scheduling and evaluation — IMPLEMENTED_NOT_VERIFIED against the full original checklist. Current R0 scheduling/rescheduling/2-member evaluation/history browser gate passed; the original multiple-round completion scenario remains separately open.
- [ ] A5 Candidate assessments and selection — IMPLEMENTED_NOT_VERIFIED against the full original checklist. Current R0 assessment/result/independent selection/reservation browser gate passed; progression into an actual offer awaits Stage 1.
- [ ] A6 Offer management and letters — NOT_IMPLEMENTED.
- [ ] A7 Candidate-to-employee conversion — NOT_IMPLEMENTED.
- [ ] A8 Phase 2 onboarding integration — NOT_IMPLEMENTED.

## B — career and assets
- [ ] B1 Probation reviews and extensions — NOT_IMPLEMENTED.
- [ ] B2 Employee confirmation — NOT_IMPLEMENTED.
- [ ] B3 Promotions — NOT_IMPLEMENTED.
- [ ] B4 Branch/department/location/legal-entity transfers — NOT_IMPLEMENTED.
- [ ] B5 Reporting-manager change workflow — NOT_IMPLEMENTED.
- [ ] B6 Canonical payroll salary revisions — BLOCKED by missing Phase 4 revision/arrears service.
- [ ] B7 Assets, allocations and returns — NOT_IMPLEMENTED.
- [ ] B8 Effective-dated lifecycle history — PARTIALLY_IMPLEMENTED, earlier employee foundations only.

## C — resignation and exit
- [ ] C1 Resignation and approvals — NOT_IMPLEMENTED.
- [ ] C2 Notice calculation and amendments — NOT_IMPLEMENTED.
- [ ] C3 Frozen exit checklists — NOT_IMPLEMENTED.
- [ ] C4 Handover and independent acceptance — NOT_IMPLEMENTED.
- [ ] C5 IT/HR/asset clearances — NOT_IMPLEMENTED.
- [ ] C6 Finance clearance — BLOCKED by missing canonical financial obligations/settlement services.
- [ ] C7 Canonical full/final settlement — BLOCKED by missing Phase 4 settlement/payment services.
- [ ] C8 Exit documents and completion — BLOCKED by preceding exit, letters and settlement dependencies.

## Historical critical scenario evidence, Stage 2

The following evidence is retained from the earlier stage. Its references to unimplemented interviews/assessments/selection are superseded by the current master audit. On 6 December the full current backend regression passed **170 tests, zero failures/errors/skips**, including all 30 migrations on fresh PostgreSQL and verified interview email concurrency. This does not replace pending deployed browser acceptance or later offer/conversion/exit acceptance.

Final Stage 0 update: **171 tests passed**, zero failures/errors/skips, including an additional abandoned interview-send lease recovery test. All 16 required R0 browser scenarios passed on the controlled V30 deployment; private resume download matched the uploaded bytes, panel completion required 2/2 scorecards, and approved selection reserved one vacancy. The remaining original Phase 5 acceptance gaps above are unchanged. See `MASTER_DEVELOPMENT_PROGRESS.md` for final evidence and limits.

- Scenario 1: draft cancellation, requester withdrawal and approved cancellation pass actual HTTP/PG tests. Unfilled closure rejects. Successful filled closure awaits real conversion.
- Scenario 2: concurrent vacancy capacity update test admits one optimistic version and rejects the other; over-allocation rejects.
- Scenario 3: immutable pipeline versions and availability toggles tested; existing applications keep frozen rules. Clone uses the existing new-definition publication path.
- Scenario 4: PDF parser/header/size/active-content validation, immutable resume versions, private no-store download, application link, wrong permission and tenant rejection tested. Full browser/role/scan acceptance remains.
- Scenario 5: reviewed merge preserves originals, distinct application IDs, notes and history; repeated/stale merge rejects. Interview/assessment preservation must be verified after those modules exist.
- Scenario 6: actual loopback SMTP acceptance with immutable recipient/template snapshot; duplicate accepted-message dispatch rejects. Uncertain failure recorded and not retried. External mailbox delivery is not certified; SMTP is disabled in the local demo by default.
- Scenarios 7–45: later interview, hiring, lifecycle, asset and exit business flows remain open as described in the brief and gap report.
- Scenarios 46–48: existing tenant/branch/private-compensation regressions and new administration/document/mail isolation tests pass; extend for every future module.
- Scenario 49: restricted evaluations pending their implementation.
- Scenario 50: resume/document rights tested; offers and employee/exit document access still pending.
- Scenario 51: existing independent workflow/concurrent-action regressions plus new capacity-race test pass; extend for selection/offers/lifecycle/exit.
- Scenario 52: candidate create/application/note/upload/mail idempotency and no duplicate accepted dispatch tested; conversion and due-job retry tests remain.
- Scenario 53: reliable lifecycle background processing and tenant-context tests pending.
- Scenarios 54–55: fresh baseline 135 passed; Stage 2 regression 150 passed. Final additive history/draft test passed separately. Final phase-wide regression remains required after all stages.

## Browser gate

Earlier core recruitment browser evidence is in `PHASE_5_DEVELOPMENT.md`. New Stage 2 administration, documents, merge and communication screens require browser acceptance after deployment. Six new Academy demo rights require explicit approval; the prepared bounded script has not yet been applied. No checkbox may be checked using automated results alone where browser business flow acceptance is still outstanding.

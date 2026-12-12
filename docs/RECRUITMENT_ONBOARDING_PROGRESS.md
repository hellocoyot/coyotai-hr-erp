# Recruitment-to-onboarding milestone

Requirements: `RECRUITMENT_ONBOARDING_REQUIREMENTS.md` (user brief preserved verbatim). Started 6 December 2026. This milestone excludes career, assets, exit, advanced payroll and performance.

## Integration analysis

- SelectionService already approves independently and reserves one vacancy. Offers must bind that same selection/reservation; creating/revising/releasing/accepting must not reserve again. Terminal decline/expiry/withdrawal resolves the existing reservation once; conversion atomically moves reserved to filled.
- CandidateService retains separate identities, merged aliases, applications and private documents. Offer documents must use GeneratedDocumentStore with a new purpose and separate financial authorization; candidate-resume or payslip permissions must not read them.
- WorkflowService already declares RECRUITMENT_OFFER and supports domain handlers/inbox/history. Reuse it with independent financial authorization on every step. No second approval engine.
- FinancialPdf/PDFBox already render private payroll documents, but the font/header/footer are payroll-specific. Extract shared safe text wrapping; add a bounded letter layout with embedded licensed Unicode font, sanitized PNG branding and literal approved variables. Do not evaluate HTML/scripts/SQL. Unsupported glyph/shaping must fail explicitly rather than corrupt issued documents.
- EmployeeService.create currently wraps its canonical registration/code/duplicate/assignment/history logic in REQUIRES_NEW. Extract an in-transaction helper for conversion; retain the public API and all existing validation. Conversion must persist a unique application/employee receipt in the same tenant transaction.
- PayrollConfigurationService.assign submits independently approved, immutable salary assignments. Reuse an in-transaction submission helper; conversion may initiate a pending assignment but cannot approve it or invent component values from a headline amount.
- OnboardingService.start already validates applicability and freezes template/tasks/owners. Reuse an in-transaction helper with idempotent recruitment reference and real progress projection; do not add another onboarding engine. Existing employee tasks may require an actual membership link; surface missing access rather than fabricate it.
- Existing identity supports linking existing users, not a complete new-account invitation/provisioning service. Offer/conversion must support no-login employees and authorized existing-user linking. New identity invitations require a real configured provider/policy; never pretend a queued notification created an account.
- V1–V30 are already applied locally and immutable. New migrations start at V31: letter template/version/history foundation, then offer/private-document/workflow/capacity integration, then joining/conversion links and canonical orchestration. Forced RLS, tenant composite FKs and narrow permissions apply to each.
- Main risks: private compensation in template preview/history; edited released letters; duplicate reservation/employee/task creation; nested transaction partial commits; stale response after revision; tenant/branch mismatch; future joining incorrectly treated as actual joining; SMTP disabled mistaken for delivery.

## Current execution status

- Source audit: COMPLETED_AND_TESTED. Existing 171 tests passed again with no failures/errors/skips; `.local/hiring-milestone-baseline.log`, 6 December, 5m02s.
- Letter foundation: IMPLEMENTED_NOT_VERIFIED against final browser/offer-issued-document acceptance. Backend template persistence/rules/PDF and connected editor are implemented; focused tests and frontend build pass as recorded below.
- Offers/approval/release/response/revisions/expiry: IMPLEMENTED_NOT_VERIFIED against final browser/deployment acceptance. Canonical backend and connected offer screens are implemented; focused API/security checks passed across the runs below. Final whole-milestone regression/browser work remains.
- Joining/conversion/canonical salary integration: NOT_STARTED.
- Recruitment-to-onboarding/manual-auto policy/navigation: NOT_STARTED.
- Full milestone acceptance/security/browser/deployment: NOT_STARTED.

No future letter business workflows or account-provisioning success is implied by generic templates. SMTP remains disabled. New demo grants will be prepared as concrete reviewable scripts only after their code is tested; prior R0 grants do not authorize future rights.

## Letter foundation implementation checkpoint

- Backend: `shared/document/LetterDtos`, `LetterTemplateRules`, `LetterTemplateService`, `LetterTemplateController`, `LetterPdf` and shared `PdfText`; existing FinancialPdf now reuses code-point-safe wrapping. Embedded DejaVuSans and upstream redistribution license under `resources/fonts`.
- Database: new V31 template roots, editable drafts, immutable published versions, archive state, history, scoped forced RLS, tenant FKs, one-draft constraint and publication trigger. V31 is not yet deployed to the main database; V1–V30 remain unchanged.
- Frontend: `operations/LetterTemplates.tsx`, shell route/menu, shared PDF request helper. Real list/filter, draft edit/duplicate/revision, literal body editor with headings/paragraph/page breaks and variable insertion, PNG logo, branding/signatory, preview, publication/archive and history.
- APIs: `/hr-letter-templates` list/create, `/variables`, `/{id}/versions` list/create, `/{id}/history`, `/versions/{id}` patch, and POST publish/archive/private preview. Actual selection preview enforces selection/candidate/compensation/scope permissions. Sample-only preview redacts salary for nonfinancial viewers. Template authoring also needs existing organization visibility.
- Tests: `.local/hiring-letter-integration-tests.log` passed 10 tests (2 real PostgreSQL/HTTP template cases, 5 letter-rule/PDF tests and 3 existing payroll PDF regressions). `.local/hiring-letter-unit-tests.log` separately passed the 8 overlapping PDF cases; do not add overlapping counts. TypeScript/Vite build passed `.local/hiring-letter-frontend.log`.
- PDF inspection: rendered A4 preview `backend/target/hiring-letter-preview.png` inspected; accented Latin, Greek and Cyrillic, signature/footer and preview marking were legible. Unsupported glyphs fail explicitly. Complex-script shaping/RTL requires an appropriate rendering extension; do not silently issue corrupted text or claim all world languages are supported.
- Browser/issued storage: final browser acceptance remains; final issued PDFs will extend the canonical store through approved offer issuance, not an unrestricted template-generation endpoint.

## Offer capacity contract

- Approved selection owns exactly one reservation. Offer draft, submission, approval, PDF preparation, release, acceptance and active-offer revision keep that same reservation: reserved=1, filled=0.
- Approval rejection retains the selection reservation so a controlled offer revision is possible; explicit offer withdrawal resolves it if hiring stops.
- Candidate decline, expiry or withdrawal releases the reservation once and terminates the bound selection/application. Old issued PDFs, response evidence and approval histories remain immutable. Restarting a terminated candidacy requires an explicit reviewed recruitment flow, not a silent reservation revival.
- An accepted offer is not joining. Authorized actual joining confirmation is separate. Successful conversion transfers one reserved position to one filled position atomically with the unique employee/application receipt. Repeated conversion returns the existing receipt.
- Revisions never overwrite issued terms. Replacing an issued/accepted version requires authorized action, reason and reapproval; its prior response/letter remains historical and cannot accept the new version by replay.
- All capacity-changing operations use existing tenant locks, current source validation and conditional database updates. Finalized employee/payroll records are never rewritten by offer operations.

## Offer implementation checkpoint

- Backend: `recruitment/OfferDtos`, `OfferService`, `OfferController`; RECRUITMENT_OFFER handler in the existing workflow engine; safe preview/final issuance through canonical document infrastructure. Injected Clock provides reproducible local-validity boundary tests, default system UTC clock with the frozen payroll group's time zone.
- V32 (not yet deployed to main): offer roots/versions, private salary snapshots and private change events, immutable public history, releases/responses, generic issued HR-letter references and purpose-specific private-store policies. Scope extension permits authorized branch hiring to read applicable entity-level payroll definitions; it does not authorize employee salary records. Published/issued offer contents and document bindings have database trigger protection, including allowed status transitions.
- API group `/job-offers`: filtered/paged directory; options; create/edit/revise; draft salary/PDF validation; preview; submit; generate-letter; release; response; withdraw/expire; version/history/private-evidence and authorized version document download. Existing shared workflow endpoints handle decisions. Offer list includes separate actual approval status.
- Frontend: Offers directory/filter state in URL, five-step position/terms/private-compensation/template/review wizard using real masters/selection/payroll definitions, current and historical detail, private preview/download, shared approval context/history, release and response evidence, terminal resolution and revision actions. SMTP release is deliberately unavailable until a configured verified channel exists; PDF pickup remains DELIVERY_PENDING and evidenced manual delivery is separately recorded.
- Tests: initial `.local/hiring-offer-integration-tests.log` passed 3 PostgreSQL/HTTP cases (publication regression plus approved-offer/private PDF/retry/acceptance and decline/exactly-once reservation release). Expanded `.local/hiring-offer-completion-tests.log` passed 15/16 including revision preservation, local expiry boundaries and concurrency, but exposed a restrictive payroll-definition scope conflict for a legitimate branch author. Corrected the V32 restriction without editing V19; `.local/hiring-offer-branch-tests.log` reran that branch case and the core offer case successfully (2 passed). These runs overlap; the final aggregate count will come from full regression only.
- Frontend production build passed `.local/hiring-offer-frontend-final.log`; later evidence views are subject to final rebuild/browser check. A clock configuration bean naming collision and SQL CASE-guard syntax were caught and corrected before any main deployment.
- No new runtime permissions, accounts or SMTP settings have been applied in the main environment. Browser verification will use a separately reviewed exact local-demo permission proposal after code and tests are ready.
- Next implementation: joining confirmation and exactly-once candidate conversion by extracting canonical employee/payroll/account-link helpers, then canonical onboarding orchestration. Never copy those services' SQL into recruitment.

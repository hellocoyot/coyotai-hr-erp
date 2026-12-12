# Master development execution evidence

Date: 6 December 2026 (Asia/Calcutta). Scope: Stage 0 / R0 audit and stabilization. Requirements: `MASTER_DEVELOPMENT_REQUIREMENTS.md`. Current feature gaps/dependencies/risks/acceptance and ordered backlog: `MASTER_DEVELOPMENT_AUDIT.md`.

## Status at the completed Stage 0 checkpoint

- R0.1: COMPLETED_AND_TESTED for the controlled local test release. Current regression, builds, fresh migration chain, V26→V30 upgrade and final health probes passed.
- R0.2: COMPLETED_AND_TESTED for all 16 required R0 browser scenarios, using synthetic Academy data and separate requester/approver sessions. Later offer/conversion/lifecycle acceptance remains separate.
- R0.3: COMPLETED_AND_TESTED for the verified invitation integration and agreed local acceptance: real loopback SMTP integration/concurrency/failure tests plus actual UI recipient/rendered-time preview, stale dispatch rejection and cancellation history. Production SMTP stays disabled; external inbox delivery is not certified.
- R0.4: COMPLETED_AND_TESTED for current automated tenant/branch/private-document/feedback/compensation/concurrency checks and deployed role-gated browser workflows. This is not a production security certification.
- R1–R5, shared HR gaps, I13, Phase 6–8: per-feature statuses in the master audit. No offers, conversion, salary revision, asset, exit, performance or other future module is marked completed.

## Backend, APIs and database

Reused existing RecruitmentService/CandidateService and the current InterviewService/AssessmentService/SelectionService plus DTOs/controllers. Interview endpoints include schedule, detail, reschedule, actions, evaluations, history and verified `/{id}/invitation`. Assessment endpoints retain immutable results/retests. Selection endpoints use the shared independent workflow and atomic vacancy reservation; compensation and private scoring remain separate from public history.

Verified V27 interview/panel/private-scorecards, V28 assessment/results, V29 selection/compensation/reservation and V30 verified interview correspondence. No already-applied migration was edited. Main database was observed at V26 before deployment and V30 afterward. Startup validated the existing migration chain and applied V27–V30 successfully. Fresh disposable PostgreSQL also applied all 30 migrations during current regression.

Expanded the existing real HTTP/PG requisition cancellation regression to assert requested=1 but approved/remaining/unallocated=0 for a draft and approved/remaining=0 after cancellation. This guards the previously corrected capacity display, rather than testing only source shape.

## Frontend defects reproduced and corrected

- `recruitment/Manpower.tsx` and RecruitmentService's earlier history/cache and requested/approved-capacity corrections were verified on the deployed UI: a newly created draft showed zero approved capacity; after cancellation and immediate reopening, the CANCELLED and CREATED history entries both appeared without reloading.
- Candidate registration still claimed resumes, merges and communication tracking were under development despite implemented profile controls. `Candidates.tsx` now points users to the saved candidate profile for those actions.
- Interview detail visibly duplicated invitation forms after refresh/reschedule. InterviewInvitation, InterviewActions and EvaluationForm used identical sibling React keys. Added distinct component prefixes so version changes remount the intended form without duplicate-key reconciliation. The same duplicate-key pattern was found and corrected between AssessmentActions and AssessmentResultForm. Final deployed browser reruns passed as recorded below.
- Vacancy detail incorrectly calculated remaining positions without subtracting approved selection reservations. `Manpower.tsx` now shows positions/filled/reserved and calculates unreserved capacity correctly. Job and selection lists refresh on re-entry; shared recruitment approval decisions invalidate affected tenant recruitment caches. The final deployed UI showed 1 position, 0 filled, 1 reserved, 0 unreserved, matching actual PostgreSQL.

## Executed tests

- Initial full backend: `mvn -B -ntp -o '-Dmaven.repo.local=D:/Project/HrManagementErp/.local/m2' -f backend/pom.xml verify` — **170 passed, 0 failures, 0 errors, 0 skipped**, 6 December. Log: `.local/master-r0-backend-verify.log`. Nine suites: TenantIsolation 112, SalaryCalculator 17, AttendanceCalculator 14, PipelineRules 7, EvaluationRules 6, AssessmentRules 5, PdfUploadValidation 4, FinancialPdf 3, EmailTransport 2. Completed in 4m26s.
- That full run includes `verifiedInterviewInvitationRejectsStaleSourceAndHoldsScheduleDuringSmtpDispatch`, immutable template/recipient snapshots, SMTP accepted/uncertain handling, tenant/branch isolation, evaluator-only private feedback, assessment results, selection compensation and reservation races. It replaces the interrupted run; the old interrupted log is not a pass.
- After adding capacity assertions: focused real PostgreSQL/HTTP `manpowerDraftCancellationAndPendingWithdrawalPreserveApprovalHistory` — **1 passed**, 0 failures/errors/skips. Log `.local/master-r0-capacity-regression.log`. This overlaps both full runs; do not add overlapping counts.
- **Final full backend, including both added capacity assertions and a new recovery scenario: 171 passed, 0 failures, 0 errors, 0 skipped**, finished 6 December 11:37 Asia/Calcutta, 4m23s. Same verify command; log `.local/master-r0-final-backend-verify.log`, machine-readable totals `.local/master-r0-final-test-summary.json`. TenantIsolation now has 113 real PostgreSQL/HTTP cases, the other eight suites retain their counts above. New `expiredInterviewSendLeaseRecoversAsUncertainWithoutDuplicateMail` passed: test-only simulated committed crash claim, early recovery rejected, active interview change blocked, aged lease recoverable only in its own tenant, outcome UNCERTAIN, interview flag released, duplicate recovery/resend rejected, subsequent new schedule allowed and zero SMTP copies sent. No production schema or backend service change was needed for that test.
- Frontend initial production build: `npm run build` — TypeScript and Vite passed, `.local/master-r0-frontend-build.log`. After interview key/candidate-text changes another build passed, `.local/master-r0-frontend-final.log`. Final assessment-key change is verified by the following Docker frontend build and browser evidence when complete.
- Frontend has no separate test runner/script. Do not report frontend unit tests as executed. Vite emits an existing >500 kB chunk advisory; it is not a build failure.
- Final source, including both component-key fixes, reservation display, cache invalidation and corrected registration wording, passed the Docker frontend production build (`tsc -b && vite build`), `.local/master-r0-reservation-frontend-build.log`; deployed that exact resulting image. No new backend production code changed after the full backend verification.
- Docker standard build of both images passed: `.local/master-r0-compose-build.log`. Dockerfiles' packaging skips tests; acceptance relies on the explicit full host regression above, not on container compilation.

## Controlled deployment and authorization

Docker Desktop was stopped at the start; started the existing installation and existing PostgreSQL/Keycloak services. Preserved their volumes. Before upgrade, saved a private local backup `.local/hrerp-before-master-r0.dump`; this file contains database data and must not be committed/shared. Restored-backup recovery is not certified by merely creating this backup.

Built existing backend/frontend Dockerfiles and ran `docker compose up -d --no-build backend frontend`. Main Flyway reached V30; backend `/actuator/health` reported UP; frontend returned HTTP 200 and proxied BFF session correctly reported unauthenticated before browser sign-in. Real Keycloak login then worked. Local endpoints: frontend `http://localhost:5273`, backend `http://localhost:8280`, identity `http://localhost:8180`.

`MAIL_ENABLED` explicitly inspected as **false** after deployment. No SMTP credentials, external candidate email, new accounts or membership-scope changes were introduced.

User explicitly approved `infrastructure/dev/seed-master-r0-permissions.sql` during this stage. Applied exact reviewed script: BEGIN, validated fixture tenant/role/two recipients/issuer/subjects/TENANT scopes, INSERT 0 15, COMMIT; verified all 15 rights present in the existing Academy HR role. It adds candidate merge/documents, template/communications, interview scheduling/evaluation/review, assessment manage/evaluate/view and selection view/manage/approve to `dev.admin` and `academy.admin` in Academy only. It supersedes the unanswered six-right Stage 2 proposal, without granting future offer/payroll/lifecycle rights. This is a local demo access change, not a production role design.

## Browser acceptance evidence

Real UI, real BFF/Keycloak and upgraded database; synthetic local records only. Browser is kept hidden during QA. No hidden HTTP/browser-state bypass is used to manufacture acceptance.

1. `dev.admin` signed in; Academy workspace, live application UP and authorized navigation visible.
2. Existing cancelled `P5_REQ_CANCEL_001` showed requested=1, approved=0, remaining=0 with original history retained.
3. Created `R0_REQ_CANCEL_20261206` / R0 Synthetic History Refresh, saw draft approved=0, cancelled with reason, immediately reopened details without reload: both CREATED and CANCELLED visible, approved/remaining=0.
4. Cloned the original general pipeline into new `R0_HIRING_20261206` / R0 Synthetic Hiring Pipeline v1 effective 6 December. RECEIVED→SCREENING→SELECTED/REJECTED; SELECTED requires completed evaluation and assessment. Original application graph remains unchanged.
5. Published scorecard `R0_SCORE_20261206` (SKILLS criterion, 0–5, required comments, weighted, PROCEED/HOLD/REJECT), required round `R0_ROUND_20261206` referencing that exact scorecard, and practical assessment `R0_ASSESS_20261206` (100 total, 60 pass, required evidence).
6. `dev.admin` created/submitted `R0_REQ_20261206` / R0 Synthetic Hiring Acceptance, one position, 45,000–60,000 INR synthetic budget, joining 31 December. Signed out of BFF and Keycloak; `academy.admin` independently approved with reason.
7. `academy.admin` created/opened `R0_JOB_20261206` / R0 Synthetic Associate Vacancy from that approved request, one position, new frozen pipeline, 6–31 December application window, existing Academy main branch/office/Operations/Associate/Permanent masters.
8. Registered `R0_CAND_20261206` / Synthetic R0 Candidate, `r0.candidate.20261206@example.test`, 50,000 INR synthetic expectation. Candidate ID `5ffa9abd-79df-4ef7-b074-e583a35a9600`. No employee/account created.
9. Generated and visually inspected a clearly labelled synthetic one-page PDF; uploaded private RESUME v1 through the actual file chooser and UI. Visible save confirmation and later application document list showed `r0-synthetic-resume.pdf` v1. Document ID `6d59f5d7-630f-4ff6-bb35-21556c36bb6e`; purpose-specific private download link displayed.
10. Created application to the new vacancy with existing Walk-in source, attached the actual resume version and moved RECEIVED→SCREENING with reason. Frozen pipeline name/version and retained application history visible.
11. Scheduled `R0 Synthetic Panel Interview`, both Academy and Development administrators on the panel, coordinator Academy, Asia/Kolkata 6 December 08:00–08:30; rescheduled to 08:30–09:00. Visible revised times and SCHEDULED/RESCHEDULED history matched. All are synthetic past-time attendance test records, not real interviews.
12. Reproduced duplicate invitation forms, corrected sibling keys, rebuilt/deployed and reloaded. Repeated Refresh interview details twice: exactly **one** invitation heading/form remained. Assessment action/result forms also behaved correctly after the analogous fix.
13. Published INTERVIEW template `R0_INVITE_20261206`, prepared invitation from the rescheduled source. Actual queued snapshot showed recipient `r0.candidate.20261206@example.test`, candidate code/name, correct vacancy, 08:30–09:00 +05:30 [Asia/Kolkata] and synthetic room. Preparation did not send email.
14. Marked the elapsed synthetic interview HELD. Attempted COMPLETED before feedback: rejected with “Completion requires all assigned interviewers' immutable scorecards.” Academy member submitted rating 4/5 with required evidence/recommendation/comments; refreshed detail remained HELD at **1/2**. Later Development member independently submitted 5/5; status became COMPLETED at **2/2**, with both immutable scorecards and complete schedule/action history visible.
15. Assigned mandatory `R0_ASSESS_20261206` to the same application, Academy evaluator, Asia/Kolkata 09:00–10:00. Submitted 80/100 with evidence/comments. Detail showed derived PASSED against frozen 60-point threshold, COMPLETED, preserved ASSIGNED/EVALUATED history and no editable result form.
16. Published independent RECRUITMENT_SELECTION route `R0_SELECTION_20261206` with Academy approver. `dev.admin` reviewed both scores and passing assessment, created/submitted a 50,000 INR/month synthetic recommendation for 31 December. `academy.admin` reviewed and independently approved. Final list and detail both showed APPROVED with RECOMMENDED/SUBMITTED/APPROVED history and original evidence. No offer, employee, payroll assignment or account was created.
17. Candidate communication history displayed the queued immutable invitation and content. Attempted dispatch after the interview had completed: rejected as stale without sending. Explicitly cancelled the unsent invitation; history retained QUEUED and CANCELLED with reason. SMTP remained off throughout.
18. Database reconciliation returned `R0_JOB_20261206 | positions 1 | filled 0 | reserved 1 | unreserved 0 | selection APPROVED | application SELECTED`. After the reservation display fix, actual vacancy table/detail matched these values. Recruitment application showed protected Selected stage on the frozen R0 pipeline; old P5 application remained Screening on its original graph.
19. Actual private PDF download initially stalled/reset the browser automation session; that attempt was not counted as a pass. Reconnected the same tab and used its supported link download API successfully. Downloaded `C:\Users\jamsh\Downloads\r0-synthetic-resume.pdf`; source and download SHA-256 both `D74CF5FC645472D2FA9C065B9D0835D34A48544D9E96877D573A7F219F1C5096`. Resume upload, attachment and byte-identical private download are verified.

## R0 browser scenario mapping

- Create/approve requisition: steps 6 and independent sessions.
- Create job/configure pipeline: steps 4–7.
- Register candidate/attach resume/create application/move pipeline: steps 8–10 and 19.
- Schedule/reschedule interview/submit scorecard/complete panel: steps 11–14.
- Assign assessment/record result: step 15.
- Submit/approve selection/validate reservation: steps 16 and 18.
- Additional invitation acceptance: steps 13 and 17; actual send/failure/uncertainty/concurrency are covered by loopback integration tests, not external mail.

## Final deployment verification

All four compose services running; PostgreSQL healthy. Final non-browser runtime probes recorded in `.local/master-r0-runtime-probes.json`: backend UP, frontend HTTP 200, unauthenticated BFF request correctly unauthenticated. Startup explicitly logged validation of 30 migrations, prior schema 26 and successful application of four migrations to V30. `MAIL_ENABLED=false` was checked again after all fixes. V1–V30 are now applied locally and immutable; the next schema change must use V31 or later.

## Known issues and exact continuation

Stage 0's agreed local release gate is **accepted** with the evidence above. Known limits: external mail/inbox acceptance is not configured; no frontend unit test runner exists; Vite's bundle-size advisory remains; application stage history currently displays candidate-domain events while selection approval is retained in the separate selection/shared-workflow history; a combined cross-domain timeline is a later improvement. Original Phase 5 A4's multiple-round browser scenario and A5's progression into an offer are beyond this R0 single-round panel/selection release gate, so the older full-workstream checklist is not marked complete from it. Later financial/statutory/bank integrations require verified specifications. No production-readiness claim is made.

The exact next stage is **Stage 1: offer management with the canonical HR letter/template foundation**. Begin by extending the existing private GeneratedDocumentStore/PDF infrastructure with safe published tenant/entity templates and immutable issued offer versions; add an offer aggregate/handler through WorkflowService, selection/reservation binding, approval/release/authorized responses and history; connect the React configuration/offer screens; use a new V31+ migration without changing V1–V30. Finish real PostgreSQL/security/idempotency tests and browser offer acceptance before moving to canonical conversion, then onboarding. Do not begin Phase 6–8 early or mark all 24 Phase 5 workstreams accepted from recruitment stabilization alone.

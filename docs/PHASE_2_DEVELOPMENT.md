# Phase 2 — ESS and HR Operations work log

## Stage 1: Inspection and implementation checklist

The brief assumes completed prior phases. The checkout instead has a verified employee core, tenant/branch/entity access, organization masters, audit writes, OIDC, React Query/shared forms, five migrations and 37 integration tests. Employee-user linking, own-record authorization, shared workflow/document/custom-field services and notifications are missing. No existing document, approval or notification engine will be represented as complete or duplicated.

- [x] Inspect the actual backend, frontend, migrations, permissions and existing work logs.
- [x] Extend identity with tenant-safe employee-membership links and explicit own-record access.
- [x] Stage 2 core: employee dashboard and My Profile using the existing employee tables/repository/private-data service.
- [x] Stage 2 core: tenant-configurable direct-edit/read-only contact policies, enforced in backend.
- [x] Establish canonical in-app notifications for actual events; do not simulate email delivery.
- [x] Stage 3: immutable published checklist versions, applicability, owner resolution, onboarding assignments and frozen tasks.
- [x] Stage 3: authorized task transitions, acknowledgement/verification, history and mandatory-task completion checks.
- [x] Connect HR onboarding/templates and employee onboarding screens to real APIs.
- [x] Run all 37 regressions plus ESS/own-record/onboarding/notification tests and builds.
- [ ] Stage 4–5: shared private document storage/verification and versioned letter/PDF infrastructure.
- [ ] Stage 6–7: shared workflow foundation, profile approval requests and HR request center.
- [ ] Stage 8–9: policies/announcements, notification email/reminders and full scoped HR dashboards.
- [ ] Stage 10: complete all remaining integration, security and deployment acceptance checks.

Security decisions: ESS must not receive broad employee-directory or HR permissions; own identity comes only from a verified membership-to-employee link. No caller-selected employee ID is accepted by `/me` profile endpoints. Starting/completing onboarding must not change employee lifecycle or enable login access. Published template revisions must never mutate existing task instances. Unsupported document-dependent tasks must not be silently accepted as satisfied.

## Stage reports and verification

### Implemented increment — 27 November 2026

The core of Stages 2–3 is implemented. Phase 2 and the earlier full acceptance checklists remain incomplete. The employee dashboard contains real own-record identity, onboarding counts and unread notifications; it does not display fabricated leave, attendance, payroll or pending-request figures. Profile rendering and contact persistence reuse the existing employee module. The employee portal has separate navigation and permission guards; HR-only employment controls are absent from the own-profile editor.

Authorized HR can link/revoke existing tenant memberships through the employee profile Account access tab. This neither creates invitations nor grants roles. Tenant contact policies default to read only, allow explicit direct edits and fail closed for approval-required fields. Own identity, field selection and optimistic versions are validated in the backend.

HR onboarding supports scoped filtered lists, versioned templates, organization applicability, frozen task snapshots, explicit assignees, due dates, start request keys, acknowledgement, independent verification, rejection, optional skipping, mandatory completion gates, cancellation with a reason, template deactivation and history. The employee portal exposes only the linked employee's onboarding. An assigned-task inbox supports authorized HR/manager/specific-user owners. Notifications are real recipient-owned in-app events with mark-read; email and reminders are not represented as delivered.

Migrations V6–V10 add ESS/notifications, restricted membership directory reads, immutable onboarding, assignee permission validation and the role boundary correction for directory RLS. V1–V5 remain unchanged. All ten migrations applied to both disposable test databases and the existing local database. Runtime and migration roles remain separate; new permissions are declared without automatic user grants.

Backend files: `employee/EmployeeAccountService`, `EmployeeAccountController`, `EmployeeSelfService`, `EmployeeSelfServiceController`, `EmployeeDashboardController`; `identity/user/MembershipDirectory` and controller; `onboarding/OnboardingDtos`, service and controller; `shared/notification/NotificationService` and controller. Existing repository/access/personal-data code is extended instead of introducing another employee store. Frontend files: `operations/` API types, self-service/profile/notifications, account linking, field policies and onboarding/template/task forms; shared `people/EmployeePresentation`; extended App routes/navigation and existing contact forms. No new runtime dependency was required. See `SELF_SERVICE_ONBOARDING_ARCHITECTURE.md` for API and security details.

### Observed verification

- Final Maven `verify`: **49 tests, 0 failures, 0 errors, 0 skipped** using real disposable PostgreSQL, restricted runtime RLS and signed JWT HTTP requests. This includes all 37 previous regressions and 12 ESS/onboarding cases. Final log: `.local/phase2-final-tests.log`.
- New cases cover own-only profile/private rows, no HR directory permission, tenant/branch boundaries, readonly/direct/approval-blocked fields, stale versions and unknown fields; account-link uniqueness/revocation; restricted member discovery; immutable template snapshots; acknowledgement, mandatory gating and recipient notifications; owner-only actions, cross-employee denial, self-verification denial, scoped independent verification, optional finalization, start retries, template deactivation, cancellation, unsupported document categories/configuration and foreign applicability.
- TypeScript/Vite production build passed. Docker backend/frontend images rebuilt and restarted; local PostgreSQL and Keycloak remain running. Backend health is UP. Flyway history reports V1–V10 successful.
- Browser: development sign-in and tenant workspace loaded; Self-service settings displayed all five fields with read-only defaults and the explicit approval-service limitation. Checked the settings screen at a 390 × 844 viewport and reset the override. No business data or policy changes were made during these browser checks.
- At this stage, full local browser journeys for linking, profile edits, template publication and onboarding completion remained **pending**. Automatic approval review rejected rerunning the broad fixture role seed because it adds module permissions to named demo accounts. The rejection was not bypassed; automated tests used independently provisioned disposable fixtures. The subsequent explicitly approved, bounded grant and browser results are recorded below.

### Remaining stages and limitations

Subsequent Phase 3 work introduces the shared sequential workflow foundation and integrates it with attendance corrections, leave/cancellation and overtime. Phase 2 profile-change approvals, HR request adapters, documents and letters are still pending; configuring APPROVAL_REQUIRED does not create a functioning profile-change workflow yet. See `PHASE_3_DEVELOPMENT.md` and `PENDING_WORK.md` for the current combined status.

The user later approved `seed-phase2-phase3-permissions.sql` for the named local demo identities, and it was applied successfully. Browser QA then registered a synthetic employee, linked its existing Academy membership, and verified the own-record dashboard and separate ESS navigation. Independent leave/cancellation and attendance approvals were also observed. Direct contact-edit and full onboarding browser journeys remain pending; the earlier grant restriction is no longer their blocker.

Stages 4–9 remain pending: private documents with scan/storage/download authorization and verification; letter templates/rendered PDFs/issuance; Phase 2 integration with the shared workflow/approvals; profile change requests and request center; policies, announcements, acknowledgement distribution; email/outbox/reminders/escalations; full scoped HR operations dashboards. Document tasks and unsupported document configuration fail explicitly. APPROVAL_REQUIRED profile fields remain locked until their workflow adapter is implemented.

Release work also includes module/subscription entitlements, role/scope administration, full history pagination, large-volume query optimization, independent simultaneous-browser role checks, production storage/identity/TLS setup, deployment and restore validation, and completion of the earlier Phase 0/1 acceptance gaps. Onboarding lists are paginated but use bounded per-instance lookups; template/task/history lists have caps. Reporting-manager name display falls back to “Assigned by HR” under own-record RLS. This increment is not production acceptance for the full brief.

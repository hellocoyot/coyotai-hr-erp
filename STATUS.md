# Project Status

> **Claude: read this first in every session, and update it before the session ends.**
> Full plan: `PLAN.md` · Rules: `CLAUDE.md`

**Last updated:** 19 Dec 2026

## Right now

| | |
|---|---|
| **Current phase** | **Phase 1: Core HR + Self-Service** started 2026-12-18 |
| **Next step** | Step 1.8 is done. Step 1.9 is done. Step 1.10 is done. Step 1.11 (Reports, part 1): spec written, 6 questions waiting for the owner (docs/specs/1.11-reports-part-1.md) |
| **Blocked by** | Nothing |

## Phases

| Phase | Name | Status | Started | Finished |
|---|---|---|---|---|
| — | Planning | ✅ Done | 2026-12-16 | 2026-12-16 |
| 0 | Foundation | ✅ Done | 2026-12-16 | 2026-12-18 |
| 1 | Core HR + Self-Service | 🔄 In progress | 2026-12-18 | |
| 2 | Attendance + Leave → pilot go-live | ⏳ Not started | | |
| 3 | Payroll engine + India rule pack | ⏳ Not started | | |
| 4 | SaaS business layer | ⏳ Not started | | |
| 5 | Employee lifecycle | ⏳ Not started | | |
| 6 | People and compliance | ⏳ Not started | | |
| 7 | Reports, analytics, Android app | ⏳ Not started | | |

Key: ⏳ Not started · 🔄 In progress · ✅ Done · ⛔ Blocked

## Current phase: Phase 1 — Core HR + Self-Service

| Step | What | Status | Notes |
|---|---|---|---|
| 1.1 | Employee personal details | ✅ Owner agreed it is done (2026-12-19) | Employee record with automatic number, personal details, photo, several bank accounts, ID numbers (PAN, Aadhaar, UAN, passport), custom fields, optional sign-in invitation, employee limit enforced. 161 backend tests (21 new), 26 frontend tests (9 new), all 10 browser tests (1 new) pass. Spec: docs/specs/1.1-employee-personal-details.md. Not yet in 1.1: manager's team view and branch/department-limited roles (they need the job details of step 1.2) |
| 1.2 | Employment details | ✅ Owner agreed it is done (2026-12-19) | Job tab with effective-dated job details (designation, department, branch, legal company from the branch, manager, type, status, category, grade, probation + confirmation date, contract end, notice period), agreed annual pay (encrypted, masked, access logged), Employees list with department/branch/status columns and filters, My team for managers, and roles limited to a branch, legal company or department now enforced for employees. 183 backend tests (22 new), 40 frontend tests (14 new), the employee browser test (extended) passes at phone width. Spec: docs/specs/1.2-employment-details.md (all 12 answers = the suggestions) |
| 1.3 | Employee records and history | ✅ Owner agreed it is done (2026-12-19), including Claude's technical choices as written in the spec | History tab (timeline from job and pay records, filters All / Promotions / Transfers / Salary revisions, optional reason on job and pay changes, pay amounts only for those allowed) and Records tab (disciplinary and performance entries: locked details, withdrawn never deleted, Company admin and HR manager only). 195 backend tests (12 new), 46 frontend tests (6 new); the employee browser test (extended with History and Records) passes at phone width. Spec: docs/specs/1.3-employee-history.md (all 10 answers = the suggestions) |
| 1.5 | Bulk import and export of employees | ✅ Owner agreed it is done (2026-12-19) | **Import employees** from Excel (template, row-by-row check, all or nothing, whole-file employee limit, same rules as the Add employee form and the Job tab) and **Export** the Employees list to Excel (same columns plus employee number, list filters, limited to the person's reach, logged). No ID numbers, bank accounts or pay in either. 206 backend tests (11 new), 49 frontend tests (3 new); 9 of 10 browser tests pass at phone width (the approvals one needs a sample request in the local database, as before). Spec: docs/specs/1.5-employee-import-export.md (all answers = the suggestions; question 8, the sample employee list, still open) |
| 1.6 | Employee documents | ✅ Owner agreed it is done (2026-12-19) | A **Documents** tab on each employee (grouped by kind, with a "Missing documents" line), **Setup → Document types** (14 starting kinds; own expiry, confidential and compulsory-for-employment-type settings), checking (verify or reject with a reason; HR uploads are verified at once), replacing a file keeps the older one for HR, withdrawing instead of deleting, **daily expiry reminders** (30 days, 7 days, on the day) in-app and by email, a **Pending documents** report (missing and waiting), and every download is logged. Files are stored privately, PDF/PNG/JPEG/WebP up to 10 MB. 226 backend tests (20 new), 56 frontend tests (7 new); 9 of 10 browser tests pass at phone width (approvals needs a sample request, as before). Spec: docs/specs/1.6-employee-documents.md |
| 1.7 | Letter engine | ✅ Owner agreed it is done (2026-12-19) | Five letters (Appointment, Employment agreement, Experience certificate, NOC, Appreciation) from wording the company edits (**Setup → Letter templates**, fields like the employee name filled in, preview, every save a kept version), **Setup → Letter signing** (signer name, title, signature and stamp pictures per legal company), a **Letters tab** on each employee (make one letter, preview, optional email with the PDF), **People → Letters** (all letters, Excel export, make the same letter for up to 200 people). Each letter has a number such as APT/2026/0001, a PDF, and is kept as a verified document. Starting wording is marked SAMPLE until the owner sends real formats. 244 backend tests (18 new), 66 frontend tests (10 new); the employee browser test (now covering letters) passes at phone width. Spec: docs/specs/1.7-letter-engine.md |
| 1.8 | Employee self-service, part 1 | ✅ Done (owner agreed 2026-12-19) | **Me** menu group for every employee: **My profile** (own details, job, pay, ID numbers, bank accounts; photo changed directly; **Ask HR to change my details** for 9 fields, approved by the HR manager through the approval engine), **My documents** (see own, upload, take back while waiting; HR's accept or reject is told to the person), **My letters**, **Policies** (new **Setup → Policies** library for everyone / a legal company / branch / department, older files kept), **Announcements** (empty until 1.9), **My requests**, and a summary card on Home. 257 backend tests (13 new), 84 frontend tests (18 new); policies browser test passes at phone width. Spec: docs/specs/1.8-employee-self-service.md (all 10 answers = the suggestions; differences at its end) |
| 1.9 | Announcements | ✅ Done (owner agreed 2026-12-19) | **Setup → Announcements** (HR): post an announcement (title, plain-text message, who it is for: everyone / a legal company / a branch / a department, optional end date, optional one file, optional "also email" tick), change it, switch it off, and see **who has read it** (a count plus a read / not-read name list). **Me → Announcements**: the live ones meant for me, newest first, unread marked **New**; opening one marks it read; the Home card shows the unread count. Everyone it is meant for gets an in-app message when it is posted. New permission `announcements.manage` (HR manager, Company admin). 261 backend tests (4 new), 92 frontend tests (8 new); announcements browser test passes. Spec: docs/specs/1.9-announcements.md (all 7 answers = the suggestions; differences at its end) |
| 1.10 | HR dashboard, part 1 | ✅ Done (owner agreed 2026-12-19) | **HR dashboard** page (People menu, and a link on Home) for anyone with `employee.view`, showing live numbers for only the people their role reaches: total and active employees, new joinings (30 days), on probation, upcoming birthdays (day and month only) and work anniversaries (30 days), contract renewals (60 days), under notice period, requests waiting for the viewer, documents waiting for HR (only for people who may see documents), and strength by department and by branch (plain bars). Filter by legal company and branch; "Show all" opens full name lists. No new tables or permissions. 267 backend tests (6 new: known-answer numbers with every edge day, filters, branch-limited role, other company, leap-day dates), 100 frontend tests (8 new); dashboard browser test passes. Spec: docs/specs/1.10-hr-dashboard.md (all 12 answers = the suggestions; differences at its end) |

## Phase 0 — Foundation (finished)

| Step | What | Status | Notes |
|---|---|---|---|
| 0.1 | Project setup: git, backend + frontend skeletons, Docker, first tests | ✅ | Skeleton runs; 5 backend + 2 frontend tests pass |
| 0.2 | Login and account security | ✅ | Two-step login moved to later (see decisions) |
| 0.3 | Multi-tenancy and data isolation | ✅ | Forced row security + Hibernate filter; 9 isolation tests |
| 0.4 | Organization structure | ✅ | Logo upload waits for file storage (0.8) |
| 0.5 | Roles and permissions | ✅ | Ready-made and own roles, People and Roles screens; 10 access tests |
| 0.6 | Platform admin console v1 | ✅ | Companies (create, edit, suspend, reactivate, close), plans and module switches, platform users (admin / support), employee limit (stored), usage, support log. "View as" built, then switched off 2026-12-18. Spec: docs/specs/0.6-platform-console.md |
| 0.7 | Company setup | ✅ | Profile, settings (date/time/language/week start/employee numbers), get-started checklist. Logo waits for file storage (0.8). Spec: docs/specs/0.7-company-setup.md |
| 0.8 | Shared engines v1 | ✅ | All seven built: audit log, file storage + company logo, notifications, scheduled jobs, approval workflow, Excel import/export, report framework. Owner reviewed and agreed it is done (2026-12-18). Spec: docs/specs/0.8-shared-engines.md |
| 0.9 | App shell | ✅ | Moved before 0.6. Side menu, sign-in pages, company switcher, bell, approvals inbox (Inbox / My requests / Decided) and every screen redesigned for phone width. Installable app (PWA) added 2026-12-18. Owner agreed it is done (2026-12-18); not tried on a real phone yet (needs an https address, see 2.10) |
| 0.10 | Review with you; new estimate | ✅ | Walk-through on the Mac done; sign-out changed to a profile menu. Owner will revisit the overall design later. New estimate in PLAN.md §11 |

## Waiting on you

| # | What | Needed by | Status |
|---|---|---|---|
| 1 | Product name | Step 0.1 | ✅ Jolimate |
| 2 | Your company's web domain | Step 0.1 | ✅ coyot.ai |
| 3 | Sample employee list (Excel) with real names and numbers changed | Phase 1 | ⏳ |
| 9 | Answers to the 11 questions in the 1.1 spec | Step 1.1 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 10 | Try step 1.1 with sample data and say if it is done | Step 1.1 | ✅ Done 2026-12-19 |
| 11 | Answers to the 12 questions in the 1.2 spec | Step 1.2 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 12 | Try step 1.2 with sample data and say if it is done | Step 1.2 | ✅ Done 2026-12-19 |
| 13 | Answers to the 10 questions in the 1.3 spec | Step 1.3 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 14 | Try step 1.3 with sample data and say if it is done | Step 1.3 | ✅ Done 2026-12-19 |
| 15 | Answers to the 8 questions in the 1.5 spec | Step 1.5 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec). Question 8 (your sample employee list) is still open |
| 16 | Try step 1.5 with sample data and say if it is done | Step 1.5 | ✅ Done 2026-12-19 |
| 17 | Answers to the 13 questions in the 1.6 spec | Step 1.6 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 18 | Try step 1.6 with made-up files and say if it is done | Step 1.6 | ✅ Done 2026-12-19 |
| 19 | Answers to the 14 questions in the 1.7 spec | Step 1.7 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 20 | Try step 1.7 with made-up people and say if it is done | Step 1.7 | ✅ Done 2026-12-19 |
| 21 | Answers to the 10 questions in the 1.8 spec | Step 1.8 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 22 | Try step 1.8 as the sample employee and say if it is done | Step 1.8 | ✅ Owner agreed it is done 2026-12-19 |
| 23 | Answers to the 7 questions in the 1.9 spec | Step 1.9 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 24 | Try step 1.9 (Setup → Announcements as HR, Me → Announcements as the sample employee) and say if it is done | Step 1.9 | ✅ Owner agreed it is done 2026-12-19 |
| 25 | Answers to the 12 questions in the 1.10 spec | Step 1.10 | ✅ Answered 2026-12-19 ("go with your suggestions"; recorded in the spec) |
| 26 | Try the HR dashboard (People → HR dashboard, as admin or HR) and say if step 1.10 is done | Step 1.10 | ✅ Owner agreed it is done 2026-12-19 |
| 27 | Answers to the 6 questions in the 1.11 spec | Step 1.11 | ⏳ |
| 4 | Current letter formats (Word/PDF) | Phase 1 | ⏳ |
| 5 | 1–2 pilot client companies | Phase 2 | ⏳ |
| 6 | Pilot clients' leave policies and attendance rules | Phase 2 | ⏳ |
| 7 | Biometric machine brands/models | Phase 2 | ⏳ |
| 8 | Hosting provider and region | Step 2.10 | ⏳ |

Later decisions (payroll details, pricing, second payroll country): PLAN.md §9.

## Decisions log
Newest at the bottom. Never delete a row — when something changes, add a new row that replaces it.

| Date | Decision | Reason |
|---|---|---|
| 2026-12-16 | Sell as SaaS to outside client companies, with a platform admin console | Owner's choice |
| 2026-12-16 | Stack: React + TypeScript, Java 21 + Spring Boot, PostgreSQL | Owner's choice |
| 2026-12-16 | One modular Spring Boot app (modular monolith), not microservices | Payroll needs data from many modules; far simpler to run for a two-person team |
| 2026-12-16 | Shared database: `tenant_id` on every tenant table + PostgreSQL row-level security | Standard SaaS approach; two locks against data leaks |
| 2026-12-16 | Hierarchy: client company → legal entity → branch → department | Needed for clients with companies in several countries |
| 2026-12-16 | Phones: installable mobile web app (PWA) first; Android app in Phase 7 | Owner's choice; fastest |
| 2026-12-16 | First release: Core HR + self-service + attendance + leave; payroll next | Owner's choice |
| 2026-12-16 | Login: email + password; two-step login for admins | Owner's choice; 2FA added on Claude's recommendation |
| 2026-12-16 | Many countries: country-neutral design; payroll by country rule packs, India first | Owner's choice; requirements doc is India-based |
| 2026-12-16 | Hosting chosen before the pilot go-live | Owner's choice |
| 2026-12-16 | Team: owner + Claude only | Owner's choice |
| 2026-12-16 | Project docs: PLAN.md (plan), STATUS.md (progress), CLAUDE.md (rules for Claude) | Owner's request |
| 2026-12-16 | Working product name: PeopleDesk; to be changed later. Another HR product (iBOS) already uses it, so pick a final name before any client sees it | Owner's choice |
| 2026-12-16 | Base package `ai.coyot.hr`; product name kept out of package names and shown from configuration | Renaming the product stays easy |
| 2026-12-16 | Product name: **Jolimate** (replaces PeopleDesk). Trademark and web address not yet checked | Owner's choice |
| 2026-12-16 | Spring Boot pinned to 4.1.3 (4.2.0 is brand new); TypeScript 5.9 (the API type generator does not support 7 yet) | Claude's technical choice |
| 2026-12-16 | Local file storage is SeaweedFS, not MinIO; database on port 5433 | MinIO is AGPL; port 5432 is taken on this Mac |
| 2026-12-16 | Added when first needed: Spring Session (0.2), TanStack Table / forms / shadcn (first screens that use them), PWA (0.9), Playwright (0.2) | Keep the skeleton small |
| 2026-12-16 | Licences checked: MPL-2.0 build tool (lightningcss) and GPL-with-classpath-exception Java APIs are acceptable | Neither requires publishing our code |
| 2026-12-16 | Password at least 8 characters, common ones refused; 5 wrong tries lock for 15 minutes; signed out after 2 days of inactivity | Owner's choice |
| 2026-12-16 | Two-step login is built later; must exist before any real client data goes in (replaces "two-step login for admins" in 0.2) | Owner's choice |
| 2026-12-16 | Argon2id password hashes (Bouncy Castle); common-password list from SecLists (MIT); React Hook Form + Zod added; Playwright uses the installed Chrome; shadcn/ui deferred to 0.9 | Claude's technical choice |
| 2026-12-16 | `tenants` and `memberships` also let a person read their own rows (read only), so the company switcher works | Claude's technical choice |
| 2026-12-16 | Temporary `company_admin` flag on memberships until roles (0.5) | Claude's technical choice |
| 2026-12-16 | One department list per client company; weekly offs by week of month with half days; India registration numbers optional; ready-made employment types and categories; 100 m attendance radius | Owner's choice |
| 2026-12-16 | Countries, registration number types and starting lists are database data; small setup lists are paged at 200 | Claude's technical choice |
| 2026-12-16 | Local git commits allowed after tests pass; no push | Owner's OK |
| 2026-12-16 | Roles: ready-made Company admin, HR manager, HR executive, Payroll admin, Finance (Manager and Employee automatic); companies can make their own; several roles per person; only a company admin manages roles; a company always keeps one admin. Salaries only for company admin, payroll admin, finance and the person (applied when payroll is built) | Owner's choice |
| 2026-12-16 | A role limited to branches, legal companies or departments gives no company-wide actions; the limit is stored now and applied to people records from Phase 1 | Owner asked for common practice |
| 2026-12-16 | Inviting and removing people built in 0.5 (part of 0.7). Removing takes away roles; inviting again brings the person back as a plain employee | Claude's choice |
| 2026-12-16 | Permissions of ready-made roles live in code; roles replace the temporary `company_admin` flag | Claude's technical choice |
| 2026-12-16 | Do the production-quality design (0.9) before 0.6, so later screens copy it: teal, text logo, dark mode later | Owner's choice, on Claude's suggestions |
| 2026-12-16 | Browser tests keep using `admin@example.test` and its test password; no second test account | Owner's choice |
| 2026-12-17 | 0.7 (owner said "do it correctly", so Claude chose; all changeable): four date formats, 12/24-hour, English only for now, week starts Monday/Sunday/Saturday, employee number = prefix + 3 to 8 digits with one counter per company, checklist of 5 steps shown to company admins, logo waits for file storage (0.8) | Claude's choice, owner to review |
| 2026-12-17 | 0.6: one plan to start ("Pilot (all modules)"), more later; employee limit blocks adding more with a clear message (stored now, enforced once employees exist in Phase 1) | Owner's choice |
| 2026-12-17 | 0.6: Suspended = nobody can sign in, data kept, can be reactivated; Closed = final, data kept until a deletion request (Phase 4) | Owner's choice |
| 2026-12-17 | 0.6: "View as" is read-only, needs a written reason (10+ characters), lasts 1 hour (extend to 4 hours at most), is recorded, the company can see it, and a banner shows while inside | Owner's choice |
| 2026-12-17 | 0.6 (revised the same day): platform users screen added at the owner's request, with two roles: Platform admin (everything) and Support (look at companies, usage and log, and use "view as"; cannot change anything). Nobody can change or remove their own access, so a platform admin always remains | Owner's choice (Support role as suggested) |
| 2026-12-17 | 0.6: earlier answer was no support staff for now; announcements and editing countries/currencies left out for now; Platform is a separate menu section visible only to the platform admin | Owner's choice |
| 2026-12-17 | 0.6: new company needs name, plan, employee limit and first admin's name and email; country and currency are set by the company later | Owner's choice |
| 2026-12-17 | 0.6: platform actions are kept in a platform-only `platform_events` table until the audit log (0.8) takes over; a `platform` database setting lets the platform read across companies | Claude's technical choice |
| 2026-12-18 | Build only what the requirements file and PLAN.md list. Anything extra is asked first and built only after a yes. Extras already in 0.8 (stand-ins, escalation, saved report views, editable notification wording, notification choices, CSV, general request type) are kept but not extended | Owner's choice |
| 2026-12-17 | 0.8 (owner delegated; all changeable): audit entries kept until a deletion request; approval reminder after 2 days and escalation to Company admins after 4 days; logo PNG/JPEG/WebP up to 2 MB, no SVG; files up to 10 MB, type checked by content; steps with no findable approver go to Company admins; no self-approval; sent-back requests restart from step 1; stand-in dates in UTC | Claude's choice, owner to review |
| 2026-12-17 | 0.8: Excel import takes .xlsx only, up to 5 MB and 5,000 rows, formulas are rejected, names that already exist are skipped, and the whole file is applied or nothing; exports and reports cap at 50,000 rows and protect against spreadsheet formula tricks | Claude's choice, owner to review |
| 2026-12-17 | 0.8: virus scanning of uploads, PDF export, scheduled report emails and dashboard widgets are deferred (Phase 1 and Phase 7) | Claude's choice, owner to review |
| 2026-12-18 | "View as" is switched off: no button, the server refuses it, old sessions do nothing. Code and table kept; the `VIEW_AS_ENABLED` setting (default false) is the only way to turn it back on. Replaces the 2026-12-17 "view as" rows. If it returns: company admin approves each visit, private values hidden, visit shown in the company's own log. Help clients by screen share or by inviting a support person as a normal user | Owner's choice: company data is confidential |
| 2026-12-18 | Claude commits locally on its own whenever something important is done and tests pass (finished step, bug fix, decision change, STATUS/PLAN update). Pushing still needs the owner's ask. Replaces "only with the owner's OK" in the 2026-12-16 git row | Owner's choice |
| 2026-12-19 | Commit messages no longer carry a "Co-Authored-By: Claude" line. The line was removed from all 47 existing commits and `main` was force-pushed to GitHub. A separate `master` branch (other history) is left untouched | Owner's choice |
| 2026-12-16 | shadcn/ui added (with radix-ui, cn, lucide-react, sonner, tw-animate-css; MIT, Apache-2.0 or ISC) | Planned kit; licences checked |
| 2026-12-18 | Platform actions stay in their own `platform_events` record, separate from each company's audit log (replaces "until the audit log (0.8) takes over" in the 2026-12-17 row) | Owner's choice: only the platform can see it, and some platform actions (plans, platform users) belong to no company |
| 2026-12-19 | 1.1 owner answers: all 11 suggestions accepted; ID types PAN, Aadhaar, UAN and passport with a light shape check (no override); several bank accounts per person with one salary account; sign-in invitation by tick box; duplicate work email blocked, duplicate ID number only warns | Owner: "do it correctly, based on your suggestions" |
| 2026-12-19 | Sensitive values (ID numbers, bank account numbers) are locked with AES-256-GCM before they reach the database. The key is the `APP_DATA_KEY` setting (32 random bytes, base64): no default outside the `local` profile, so the app refuses to start without it. **It must be set, and backed up, wherever the app is hosted (2.10); losing it makes the stored numbers unreadable.** A separate keyed fingerprint lets the app find the same number on two people without opening anyone's | Claude's technical choice (CLAUDE.md: sensitive fields encrypted at rest) |
| 2026-12-19 | HR roles can add or replace an ID number or bank account but see only the last four characters; Payroll admin, Finance and Company admin see all. Every time someone other than the person themself reads the full numbers, an "ACCESS" entry (no numbers) goes to the audit log. The person sees all of their own | Claude's choice from the owner's rule 7 |
| 2026-12-19 | New permissions `employee.view`, `.create`, `.edit`, `.view_sensitive` and `customfields.manage` (Company admin only, by default). They count only from company-wide roles until step 1.2 gives each person a branch and department to limit by | Claude's choice, to stay safe |
| 2026-12-19 | Employee numbers use the company format (prefix, digits, one counter per company), are handed out in their own transaction, never reused, and can have gaps when a save fails. ID-number types are database data per country (`identifier_types`), so another country is added without code | Claude's technical choice |
| 2026-12-19 | Bank accounts and ID numbers are switched off or replaced, never deleted (CLAUDE.md). Custom field kinds cannot change once created, so typed values always fit | Claude's choice |
| 2026-12-19 | Browser tests and the second copy of the app: `vite.config.ts` reads `API_TARGET` and `playwright.config.ts` reads `E2E_URL`, so a second backend can be tried on another port without stopping the usual one | Claude's technical choice |
| 2026-12-19 | The old "People" screen is renamed **Users and access** and moved, with Roles and the Audit log, into the Setup menu group; the People group now holds only Employees. It manages sign-in accounts and roles, and still has Invite for people who are not employees. Later (step 1.8) roles and "remove access" also move onto the employee profile | Owner agreed to Claude's suggestion: staff are invited by the tick box on the add-employee form, so a second staff-looking list was confusing |
| 2026-12-19 | ID numbers and bank accounts are entered on the employee's profile, not on the Add employee form (the 1.1 spec had listed them as a form section). Owner is fine with this; can be added to the form later if HR finds the extra step annoying | Owner's choice |
| 2026-12-18 | Installable app (PWA) is hand-written (manifest, icons, a small service worker), no extra library. The service worker keeps only the app's own files and never anything from `/api`, so company data is never stored on the phone. Works offline only as an empty app shell. No "Install" button of our own: the browser's own Add to Home Screen is used | Claude's technical choice; privacy first |
| 2026-12-19 | Step 1.4 (directory and organization chart) dropped: the Employees list already searches and filters, and neither part is in the requirements. Step 1.5 is next. Can be raised again later | Owner's choice, after Claude's review of what is already built |
| 2026-12-19 | Step 1.5: the import needs the date of birth, gender, phone, date of joining, job title, department, branch and employment type, because the Add employee form and the Job tab require them (so every imported person gets a first job); probation is given in months; a company with a required custom field cannot import until the field is optional; a role limited to a branch cannot import. The export is a report named Employees (also on the Reports screen). No new table | Spec answers were the suggestions; the rest are Claude's choices from what the existing rules force (spec, "Corrections found while building") |
| 2026-12-19 | Step 1.6: reminders go to the company-wide Company admin, HR manager and HR executive (HR executive not for confidential kinds); custom roles are not included and branch limits are not applied to the reminder list; the employee gets one in-app note at 30 days (never for confidential kinds); a renewed expiry date restarts the reminders; viewing the file list is not logged, every download is; the pending list is a report named Pending documents; a type's compulsory list uses a small link table handled with plain SQL (keeps audit entries simple); notification types gained an "email by default" setting (expiry reminders are in-app plus email) | Spec answers were the suggestions; the rest are Claude's technical choices |
| 2026-12-19 | Step 1.7: letters use a new `letters` module; signing details have their own table and Setup screen; letter permissions are company-wide; bulk letters are made on People → Letters in one request (max 200) with a result per person; email attaches the PDF with fixed English wording; PDFs use built-in fonts only, so other scripts are refused; letters are numbered kind/year/counter and never reused; sample wording is created per company on first use; PDF library OpenHTMLtoPDF (LGPL) on PDFBox (Apache-2.0) | Spec answers were the suggestions; the rest are Claude's technical choices (spec, last section) |
| 2026-12-19 | Step 1.8: every signed-in person with an employee record may use the Me pages on their own record only (no new employee permissions; only `policies.manage`); changeable fields fixed in code (phone, personal email, both addresses, emergency contact, marital status, blood group); profile changes go through the approval engine (HR manager by default), one open at a time; own photo without approval; own uploads wait for HR and can be taken back while waiting; policies sit in the employee module; ID-kind names readable by any company member | Spec answers were the suggestions; the rest are Claude's technical choices (spec, last section) |
| 2026-12-19 | Step 1.9: announcements are plain text with at most one file (PDF or image, 10 MB, added when posting); only HR manager and Company admin post (`announcements.manage`); reading needs no permission; read tracking is a count plus a name list for HR, no reminders; in-app message to everyone it is meant for, email only if HR ticks "also email" (a second message type); no pinning; platform-wide announcements stay postponed; they live in the employee module next to policies; "who it is meant for" counts only people with a sign-in account and a job that is not Exited | Spec answers were the suggestions; the rest are Claude's technical choices (spec, last section) |

## Development machine (checked 2026-12-16)

| Tool | Version |
|---|---|
| macOS | 15.7.3, Apple Silicon (arm64) |
| Java | OpenJDK 21.0.13 (Homebrew) |
| Maven | 3.10.3 |
| Node.js / npm | 26.12.0 / 11.20.0 |
| Docker | 29.10.1 (running) |
| PostgreSQL client | 18.6 |
| Git | 2.39.5 |

Git repository: local only, created in step 0.1.

Run commands: see `CLAUDE.md` → Commands or `README.md`.

## Known issues
- Step 1.10: the dashboard uses today's date in UTC (branch time zones come with attendance, Phase 2) and is not available to a manager who only reaches their own team (that is the manager dashboard, 7.3).
- Step 1.9: a posted announcement's file cannot be replaced or removed afterwards, and the read list counts only people who have a sign-in account (an extra to ask the owner about if wanted). Three sample announcements are in the local Sample Clinic data.
- Step 1.8: the Me → My profile page logs a harmless "403" in the browser console (it asks for the company's legal companies to pick ID kinds and falls back to India). Employees do not see the company's custom fields. A Setup screen for which details employees may change is not built (extra; ask the owner).
- The full browser suite, run in one go, fails the staff test at "Letter signing → Save" because the setup test leaves a second legal company behind until e2e:clean; run `npm run e2e:clean` first (the staff test passes alone). The approvals browser test still needs a sample request.
- Sample data: sample employee Demo Employee (TST-00029) can sign in, with sample policies, documents and two letters.
- Step 1.1 has no manager "my team" view and cannot limit HR to one branch or department yet; both need the reporting line and branch/department of step 1.2. Until then employee permissions work company-wide only.
- A signed-in employee can read their own record through the API (`/api/v1/employees/me`), but there is no screen for it yet (self-service, step 1.8).
- Two screens in 1.1 are simpler than the spec: the employee profile is one page of sections, not tabs (tabs arrive when 1.2 adds the Job tab); ID numbers offered are those of the countries of the company's legal companies (India if there is none).
- The app on port 8080 may still be an older build (before step 1.3); restart it to see the new screens (`cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local`). The first start applies the new database migration.
- `EmployeesApiTest` has its own app context on purpose: the `csrf()` test helper leaves a test-only token store in a shared context and then LoginApiTest's "no token is refused" check fails. Do not remove the `test.own-context` property.
- Uploaded files are not virus-scanned yet (Phase 1).
- Registration numbers are not format-checked. Weekly off changes keep no history (needed before attendance, phase 2).
- Two-step login not built yet (required before real client data).
- No limit per internet address on sign-in attempts; add at hosting (2.10). Anyone who knows an email can also lock that account for 15 minutes.
- Suspending a single user has no screen yet (dropped from 0.6 with platform users); it must also end that user's sessions.
- The employee limit is stored but cannot be enforced until employees exist (Phase 1). Announcements and editing countries/currencies are not built. Platform admins and support should use two-step login (see above) before real client data.
- Removing a person has no "are you sure?" step (they can be invited again).
- The editor's Java helper can leave broken build files; if backend tests fail to start, run `./mvnw clean test`.
| 2026-12-19 | Step 1.2: joining date lives on the employee; legal company comes from the branch (not chosen); the job in force is the row with the latest start date up to today (UTC date for now, branch time zone in Phase 2); a change with an existing start date corrects that row, other rows are never edited; pay amount is stored encrypted (so not `numeric`); `employee.view`, `employee.edit` and `employee.view_sensitive` can now be limited to a branch, legal company or department, `employee.create` stays company-wide; managers see direct reports only (name, photo, title, work email, phone) | Spec answers were the suggestions; these are the technical choices behind them (spec, last section) |
| 2026-12-19 | Step 1.3: the timeline is worked out from the job and pay rows each time (never stored twice); a promotion = job title or grade changed, a transfer = branch, department or legal company changed; "Employee record created" always closes the list; disciplinary and performance entries are not in the timeline; both kinds have their details locked in the database; new permissions `employee.history_view` (Company admin, HR manager, HR executive, Payroll admin, Finance) and `employee.records_manage` (Company admin, HR manager); employees do not see their own performance entries; rating words Outstanding, Exceeds, Meets, Needs improvement | Spec answers were the suggestions; the rest are Claude's technical choices (spec, last section) |

## Session log

| Date | What happened |
|---|---|
| 2026-12-16 | Read the requirements (20 modules). Agreed the key decisions. Wrote PLAN.md, STATUS.md and CLAUDE.md. Next: product name + domain, then step 0.1. |
| 2026-12-16 | Name discussion. Chose working name PeopleDesk, domain coyot.ai, package `ai.coyot.hr`. Next: step 0.1 on the owner's "go". |
| 2026-12-16 | Name changed to Jolimate. Built step 0.1: backend, frontend, Docker services, tests, README, first commit. |
| 2026-12-16 | Built step 0.2: invitations, sign-in, lock, password reset, 2-day sessions, sign-in history. 15 backend, 4 frontend and 1 browser test pass. |
| 2026-12-16 | Built step 0.3: companies, memberships, switcher, row-level security. 24 backend, 5 frontend and 1 browser test pass. |
| 2026-12-16 | Built step 0.4: legal companies, branches, departments and lists, with company setup screens. 33 backend, 7 frontend and 2 browser tests pass. |
| 2026-12-16 | Built step 0.5: roles, permissions, People and Roles screens. 47 backend, 7 frontend and 3 browser tests pass. |
| 2026-12-16 | New app layout, sign-in pages and People screen. 47 backend (unchanged), 7 frontend and 3 browser tests pass. Waiting for the owner to approve the look. |
| 2026-12-17 | Services were stopped after the Mac restarted; restarted them. People list fixed for tablet widths (layout follows its own width). Roles and all setup screens redesigned with a side panel for forms. All tests pass. |
| 2026-12-17 | Roles screen made clearer (plain line for each ready-made role, own roles only when needed). Removed test records from Sample Clinic; browser tests now delete what they create (`npm run e2e` runs `docker/dev/clean-test-data.sql` after passing). |
| 2026-12-17 | "Employee only" renamed "Basic access". Found Sample Clinic's admin had lost Company admin (Meera had it) after a test run; repaired the data. Cause not found: reruns were clean. Removed the one browser-test step that could strip a real admin (the rule has a server test). |
| 2026-12-17 | Correction: the admin lost Company admin because the owner had made Meera a second admin and a test step then removed the admin's role (allowed, since another admin existed). Not an app fault. The test step is removed; Meera is a Company admin again, as the owner set. |
| 2026-12-17 | Loaded the made-up Sunrise Clinic example into Sample Clinic through the API: 1 legal company, 2 branches, 6 departments (ICU under Nursing), 4 more job titles. The test clean-up only removes names ending in a random number, so this stays. |
| 2026-12-17 | Step 0.6 built: Platform menu (Companies, Plans, Usage, Support log), create company with first admin, edit, suspend/reactivate/close, plans and module switches, read-only "view as" with reason, banner and 1-4 hour limit. Tests: 54 backend (7 new), frontend and browser tests. |
| 2026-12-17 | Added the Platform users screen (add by email, change role, remove), a Support role, and hid change buttons from Support. 57 backend tests (3 new). |
| 2026-12-17 | Step 0.7 built: Profile and settings screen, get-started checklist on Home, `company_settings` table with row-level security and isolation tests, date/time format helper. Found and fixed a clash between hiding the checklist and saving settings. 66 backend tests (9 new), 10 frontend tests, 5 browser tests. |
| 2026-12-17 | Step 0.8 built: audit log, file storage and company logo, notifications and bell, scheduled jobs, approval workflow (chains, stand-ins, reminders) with Approvals screens, Excel import for departments, job titles and grades, report framework with Reports screen, Excel/CSV export buttons and saved views. 138 backend, 10 frontend and 9 browser tests pass. |
| 2026-12-18 | Switched off platform "view as" (setting `VIEW_AS_ENABLED`, default false; button hidden; server returns 403 `support.off`; leftover sessions ignored). New test file ViewAsOffTest; PlatformApiTest keeps proving the old rules with the setting on. 140 backend (2 new), 10 frontend tests pass; browser test updated (not re-run). |
| 2026-12-18 | Decided to keep platform actions in `platform_events`, separate from the company audit logs; removed it from known issues. No code change. |
| 2026-12-18 | Jobs page now shows hourly schedules in words ("Every hour, 20 minutes past the hour") instead of the raw code. Frontend only; 10 frontend tests pass; not checked in the browser. Also confirmed in code: the approval-reminder and notification clean-up jobs run one company at a time inside that company's data. |
| 2026-12-18 | Ran the browser tests for the first time since "view as" was switched off: the platform test passes. The approvals test failed only because Sample Clinic has its own General request chain; the test now accepts either "standard" or "own" chain line. All 9 browser tests pass; test records cleaned up. |
| 2026-12-18 | Owner reviewed step 0.8 and agreed it is done as it is. Next session: the rest of 0.9. |
| 2026-12-18 | Step 0.9 finished. Checked the bell and approvals inbox (already built in 0.8, working inside the new layout). Added the installable app: `manifest.webmanifest`, 4 icons (J on teal, with a maskable one), `sw.js`, tags in `index.html`, registered only in the production build. New test `pwa.test.ts`. 14 frontend tests, lint, build and all 9 browser tests (phone width) pass. Not tried on a real phone yet. |
| 2026-12-18 | Owner agreed step 0.9 is done. Real-phone install test waits for hosting (2.10); no tunnel service used. Next: step 0.10 review. |
| 2026-12-18 | 0.10 walk-through: owner did not like the boxed Sign out button. Replaced by a profile menu (round initials badge in the top bar; opens name, email and Sign out). Frontend only; 17 frontend tests and all 9 browser tests pass. Walk-through continues. |
| 2026-12-18 | Step 0.10 done: walk-through finished (owner will change the design later, no other fixes asked). New estimate written in PLAN.md §11: pilot go-live about 1–2 months, everything about 4–6 months, excluding the payroll parallel run. Phase 0 is finished; Phase 1 starts only when the owner says go. |
| 2026-12-18 | Owner said go for Phase 1. Wrote the step 1.1 spec (`docs/specs/1.1-employee-personal-details.md`) with 11 questions. No code yet; waiting for answers. |
| 2026-12-19 | Step 1.1 built after the owner accepted all suggestions. Backend: migration (employees, ID types, ID numbers, bank accounts, custom fields, all with forced row security), AES-GCM field locking, employee numbers, permissions and roles, services, API, audit. Frontend: Employees list, add/change form, profile page (photo, details, ID numbers, bank accounts), Setup → Custom fields, menu entries, English text. Found and fixed with the browser test: the name was squeezed to one letter wide at phone width. 161 backend, 26 frontend, 10 browser tests pass. Committed locally (not pushed); the owner still has to try it and say if 1.1 is done. |
| 2026-12-19 | Added 12 made-up employees (TST-00005 to TST-00016) to Sample Clinic through the API. Renamed People to Users and access and moved it to Setup (text and menu only). 26 frontend and all 10 browser tests pass. |
| 2026-12-19 | Owner agreed step 1.1 is done. Wrote the step 1.2 spec (`docs/specs/1.2-employment-details.md`) with 12 questions. No code yet; waiting for answers. |
| 2026-12-19 | Step 1.2 built after the owner accepted all suggestions. Backend: migration (job and pay history with forced row security, joining date), role limits by branch / legal company / department enforced for employees, job and pay services, My team, manager photos, list filters. Frontend: Job tab, change-job and set-pay side panels, manager search, list columns and filters, My team page and menu entry, English text. The e2e cleanup script now removes test jobs and pay. 183 backend, 40 frontend tests pass; the employee browser test passes at phone width (login and approvals browser tests could not be judged: they depend on the app being on port 5173 and on a sample request in the local database). Not yet committed-tested on the owner's own running copy; servers on 8080/5173 were down at the end of the session. |
| 2026-12-19 | Added sample jobs and pay for the 12 Sample Clinic employees through the API (reporting lines, a promotion, a transfer, a future-dated change, probation, contract, on notice, exited). Owner agreed step 1.2 is done. Next: step 1.3 spec. |
| 2026-12-19 | Wrote the step 1.3 spec (`docs/specs/1.3-employee-history.md`) with 10 questions. No code yet; waiting for answers. |
| 2026-12-19 | Owner said "go with your suggestions" for the 10 questions of step 1.3; recorded in the spec. Built step 1.3. Backend: migration (reason on job and pay rows, `employee_records` with forced row security), two permissions, history service, records service, API. Frontend: History and Records tabs, reason line on the job and pay panels, English text. The e2e cleanup script also removes test records. 195 backend, 46 frontend tests pass; 9 of 10 browser tests pass (the approvals one needs a sample request in the local database, as in the 1.2 session). Types regenerated from a second copy of the app on port 8081 and a second frontend on 5174 (both stopped); the app on 8080 is the older build, restart it to see the new tabs. |
| 2026-12-19 | Owner reviewed the technical choices at the end of the 1.3 spec (including locking performance comments too), kept them as they are, and agreed step 1.3 is done. Next: step 1.4 spec. |
| 2026-12-19 | Reviewed steps 1.4 to 1.11 against the requirements. Owner dropped step 1.4. Question still open: whether to drop the read-tracking part of 1.9 (announcements). No code changes. Next: step 1.5 spec, when the owner says go. |
| 2026-12-19 | Wrote the step 1.5 spec (`docs/specs/1.5-employee-import-export.md`): import employees from Excel and export the Employees list, using the engine from 0.8. 8 questions for the owner. No code yet; waiting for answers. |
| 2026-12-19 | Built step 1.5 after the owner accepted all suggestions. Backend: `EmployeeImport` (the import kind), `EmployeeReport` (the export), name lookups in the organization module, no migration. Frontend: Import and Export buttons on People → Employees (the shared buttons gained a permission, a reload list and filters), English messages for every problem a check can report, a small tested helper for the export link. Found and fixed with the tests: reading company data in a check needs a transaction. The older Reports test now lists the Employees report. 206 backend, 49 frontend tests pass; 9 of 10 browser tests pass (approvals needs a sample request). Used a second copy of the app on ports 8081 and 5174 (both stopped); the app on 8080 is the older build, restart it to see the new buttons. Test records cleaned up. |
| 2026-12-19 | Owner tried step 1.5 and agreed it is done. Next: step 1.6 spec. |
| 2026-12-19 | Wrote the step 1.6 spec (`docs/specs/1.6-employee-documents.md`) with 13 questions. Each item is marked as in the requirements or added by Claude; version history and virus scanning come from PLAN.md section 4.3, not the requirements list. No code yet; waiting for answers. |
| 2026-12-19 | Owner said "go with your suggestions" for the 13 questions of step 1.6; recorded in the spec. Built step 1.6. Backend: migration (document types, documents, older file versions, reminder log, all with forced row security), 5 permissions, services, daily expiry job, Pending documents report, API. Frontend: Documents tab, add / replace / change panels, Setup → Document types, English text. Found and fixed: the shared test database ran out of connection slots once there were many test contexts (each test context now uses a smaller pool); the Reports test now lists Pending documents. 226 backend, 56 frontend tests pass; 9 of 10 browser tests pass. Second copy of the app on 8081 and 5174 used and stopped; the app on 8080 is the older build, restart it to see the new screens. Test records cleaned up. |
| 2026-12-19 | Owner asked for sample documents. Found a real bug first: the 14 starting document types never reached companies that existed before step 1.6 (company rows are hidden by row security while a migration runs, so the insert added nothing). Fixed with a new migration (`V202612191400`, the same way the organization migration does it); new companies were never affected. Then added made-up documents for the Sample Clinic employees through the API (valid, expiring in 12 and 25 days, expired 5 days ago, a replaced file, a withdrawn one, a rejected one, a confidential warning letter) and made Identity documents and Address proof compulsory for Permanent staff, so the Missing line and the Pending documents report have something to show. Second copy of the app on 8081 stopped. |
| 2026-12-19 | Owner agreed step 1.6 is done. Wrote the step 1.7 spec (`docs/specs/1.7-letter-engine.md`) with 14 questions: only the five Phase 1 letters, templates with merge fields, letterhead/signature/stamp per legal company, reference numbers, PDF with OpenHTMLtoPDF (LGPL), bulk generation, saved to the Documents tab. Each part is marked as in the requirements or from PLAN.md. No code yet; waiting for answers. |
| 2026-12-19 | Owner agreed step 1.6 is done and said "go with your suggestions" for the 14 questions of step 1.7; recorded in the spec. Built step 1.7. Backend: migration (templates and their versions, letters, number counters, signing details, all with forced row security), 2 permissions, wording merge and checks, PDF builder, services, API, letters report; the document service gained a way to keep a generated letter as a verified document; the mail service can attach a file. Frontend: Letter templates, Letter signing, Letters tab, People → Letters with bulk, English text. Found and fixed with the tests: a request type name clashed with an existing one in the API description; two identical pictures are one image in a PDF. 244 backend, 66 frontend tests pass; the employee browser test passes. Second copy of the app on 8081 and 5174 used and stopped; the app on 8080 is the older build, restart it to see the new screens. Test records cleaned up. No sample letters were added to the local data. |
| 2026-12-19 | Owner agreed step 1.7 is done. Next: step 1.8 spec. |
| 2026-12-19 | Wrote the step 1.8 spec and, on "go with your suggestions", built it. Backend: migration (policies and their older files, forced row security), `policies.manage`, policy service and API, own document upload / take back, own photo, own letters, profile-change request (approval type, applied on approval), home summary, document accepted / not accepted messages, ID-kind names open to any member. Frontend: the Me group (6 pages), Setup → Policies, Home summary, My requests on the approvals screen, English text, regenerated API types. The documents test was adjusted (the person now rightly gets a "not accepted" message). Second app copy on 8081 and 5174 used and stopped; the app on 8080 is the older build, restart it to see the new screens. Test records cleaned up. |
| 2026-12-19 | Owner agreed step 1.8 is done. Next: step 1.9 spec (announcements). |
| 2026-12-19 | Wrote the step 1.9 spec (announcements) with 7 questions for the owner. No code yet. |
| 2026-12-19 | Wrote the step 1.9 spec and, on "go with your suggestions", built it. Backend: migration (announcements and who read them, forced row security), `announcements.manage`, announcement service and API (post, change, switch off, readers, mine, mark read, file), two message types, unread count on the home summary. Frontend: Setup → Announcements (with the who-read list), Me → Announcements, Home card line, English text, regenerated API types. Second app copy on 8081 and 5174 used and stopped; the app on 8080 is the older build, restart it to see the new screens. Test records cleaned up. |
| 2026-12-19 | Owner agreed step 1.9 is done. Next: step 1.10 spec (HR dashboard). |
| 2026-12-19 | Wrote the step 1.10 spec (HR dashboard, part 1) with 12 questions for the owner. No code yet. |
| 2026-12-19 | Built step 1.10 on "go with your suggestions". Backend: HR dashboard service and API (`/api/v1/dashboard/hr`, optional legal company and branch filter), no new tables. Frontend: HR dashboard page (cards, name lists with Show all, strength bars), menu item, Home link, English text, regenerated API types. Second app copy on 8081 and 5174 used and stopped; the app on 8080 is the older build, restart it to see the new screen. |
| 2026-12-19 | Owner agreed step 1.10 is done. Next: step 1.11 spec (reports, part 1). |
| 2026-12-19 | Wrote the step 1.11 spec (reports, part 1) with 6 questions for the owner. No code yet. |

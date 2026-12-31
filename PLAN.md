# HR ERP SaaS — Complete Build Plan

| | |
|---|---|
| **Product name** | Jolimate (trademark check pending) |
| **Plan version** | 1.0 · 16 Dec 2026 |
| **Original requirements** | `H R requirements.docx` (20 HR modules) |
| **Progress tracking** | `STATUS.md` |
| **Rules for Claude** | `CLAUDE.md` |

**How to read this plan.** Sections 1–4 explain what we are building and how it fits together. Section 5 goes through every phase step by step and includes every item from your requirements document. Items marked **(added)** are not in your document; they are needed for a platform used by many companies, for other countries, or by law. Section 7 shows where each of your 20 modules gets built.

**Contents**
1. What we are building
2. How the platform is organized
3. Technology and architecture
4. Shared engines (built once, used everywhere)
5. Phases 0–7, step by step
6. Quality checklist for every feature
7. Where each requirement module is built
8. How we work together
9. Decisions still needed
10. Risks and how we handle them
11. Rough timeline
12. Glossary

---

## 1. What we are building

A web-based **HR ERP platform sold as SaaS** (subscription) to outside companies. Each client company runs its HR on it — employees, attendance, leave, payroll, hiring, performance and more — and never sees another company's data. Above all client companies sits the **platform admin console**, which you use to run the business.

### Key decisions (16 Dec 2026)

| Topic | Decision |
|---|---|
| Customers | Outside client companies (SaaS) |
| Backend | Java 21 + Spring Boot — one modular app, not microservices |
| Database | PostgreSQL |
| Frontend | React + TypeScript |
| Phones | Mobile-friendly web app (installable PWA) first; Android app in Phase 7 |
| First release | Core HR + self-service + attendance + leave; payroll next |
| Login | Email + password; two-step login for admins |
| Countries | Many countries — country-neutral design; payroll rules as per-country "rule packs", India first |
| Team | You + Claude |
| Hosting | Decided before the first pilot go-live (step 2.10) |

### Not in the first versions (can come later)
- iPhone app (the Android app is in Phase 7)
- Login by SMS/WhatsApp OTP, Google/Microsoft sign-in, or employee-code login for staff without email
- Payroll rule packs for countries other than India — added when a client needs them
- Automatic face matching on selfies (we capture the selfie with each punch; matching later)
- Automatic posting to job boards, e-signatures, background-check company integrations
- Arabic screens — the app is built ready for it; translation when the first client needs it

---

## 2. How the platform is organized

```
Platform (you)
└── Client company — the subscriber, e.g. "ABC Group"
    ├── Legal entity — ABC India Pvt Ltd     (country, currency, registrations, payroll rules)
    │   ├── Branch — Kochi                    (time zone, holidays, weekly offs, GPS area)
    │   └── Branch — Bangalore
    └── Legal entity — ABC LLC, Dubai
        └── Branch — Dubai

Departments, designations and grades are set up per client company.
Each employee belongs to one legal entity and one branch at a time, and reports to a manager.
```

**Why legal entities?** You chose many countries. One client can have companies in several countries, each with its own currency, laws, holidays and payroll. Small clients have just one legal entity and won't notice this level.

### Who uses it

**Platform level**

| Role | What they can do |
|---|---|
| Platform super admin (you) | Everything on the platform |
| Platform support | Look after client companies; "view as" a company to help (logged) |
| Platform billing (Phase 4) | Plans, invoices, payments |

**Company level** — built-in roles; each company can also create its own

| Role | What they can do |
|---|---|
| Company admin | Company setup, users, roles, settings, all modules |
| HR manager | All HR modules, approvals, letters, reports |
| HR executive | Day-to-day HR work for the branches assigned to them |
| Payroll admin | Salary structures, payroll runs, payslips, statutory files |
| Finance | Payroll approval, finance clearance, cost reports |
| Recruiter (Phase 5) | Job openings, candidates, interviews, offers |
| Interviewer (Phase 5) | Only the interviews assigned to them |
| Manager | Automatic for anyone with team members: approve team requests, see team data |
| Employee | Self-service: profile, attendance, leave, payslips, letters, requests |

**Data scope** decides how far a role reaches: *own · team · department · branch · legal entity · whole company*. Example: an HR executive in Kochi sees only Kochi employees.

### Platform admin console — all features, by phase

| Feature | Phase |
|---|---|
| Create, edit, suspend, reactivate, close client companies; invite each company's first admin | 0 |
| Plans: which modules are included, employee limits; module on/off per company | 0 |
| "View as" a company for support — **switched off (owner's decision, 2026-12-18)**; may return later with company approval and hidden private values | Later |
| Platform users and roles (two-step login required) | 0 |
| Global settings: countries, currencies, time zones, languages, document types | 0 |
| Platform announcements to all companies | 0 |
| Usage overview: companies, employees, active users, storage | 0 |
| Platform audit log | 0 |
| Default templates: letter library, leave policy templates, holiday lists by country/state | 1–2 |
| Payroll country rule packs (rates, slabs, limits with effective dates) | 3 |
| Prices, trials, subscriptions, invoices, payments, failed-payment handling | 4 |
| Revenue overview (monthly recurring revenue, trials, cancellations) | 4 |
| Company data export and deletion when a client leaves | 4 |

### How each company's data is kept apart
- Every record carries the ID of the company it belongs to.
- **Lock 1:** the application only ever asks for the signed-in company's records.
- **Lock 2:** PostgreSQL itself (row-level security) refuses to return another company's rows, even if the application has a bug.
- Automated tests try to read, change and delete another company's data, for every table, on every change.
- Only the platform module can work across companies, and every such action is logged.

---

## 3. Technology and architecture

### Stack

| Part | Choice |
|---|---|
| Backend | Java 21, Spring Boot 4.x, Maven, Spring Security, Spring Data JPA (Hibernate), Flyway database migrations, OpenAPI documentation |
| Database | PostgreSQL 18 |
| Frontend | React + TypeScript, Vite, shadcn/ui + Tailwind CSS, TanStack Query and Table, React Hook Form + Zod, react-i18next (translations) |
| Phones | Installable web app (PWA) using the phone's GPS and camera |
| Files | S3-compatible storage (documents, photos, generated PDFs) |
| PDFs | HTML templates turned into PDF (letters, payslips, certificates) |
| Excel | Apache POI (imports and exports) |
| Email | An email-sending service, chosen together with hosting |
| Local development | Docker Compose: PostgreSQL, file storage, test mail inbox |
| Tests | JUnit 5, Testcontainers (real PostgreSQL), Vitest, Playwright |

### One modular app, not microservices
Payroll needs employee, attendance and leave data together, and one app is much easier for the two of us to build, test, deploy and pay for. Inside, the code is split into clear modules that talk only through defined interfaces, so a module can be moved into its own service later if it is ever needed.

### Backend modules

| Module | What it owns | Phase |
|---|---|---|
| platform | Client companies, plans, module switches, platform users, support access, usage | 0 |
| identity | Users, login, passwords, sessions, two-step login, memberships | 0 |
| access | Roles, permissions, data scopes | 0 |
| org | Legal entities, branches, departments, designations, grades, company settings | 0 |
| audit | Audit log | 0 |
| files | File storage | 0 |
| notification | Email and in-app notifications | 0 |
| workflow | Approval workflow engine | 0 |
| jobs | Scheduled jobs | 0 |
| imports | Excel import/export framework | 0 |
| reports | Report framework, scheduled reports, analytics | 0 → 7 |
| employee | Employee master, job history, custom fields | 1 |
| documents | Employee documents, verification, expiry | 1 |
| letters | Letter templates and PDF generation | 1 |
| announcements | Company announcements | 1 |
| dashboard | Dashboard widgets | 1 → 7 |
| attendance | Shifts, rosters, punches, devices, daily processing, corrections | 2 |
| leave | Leave types, policies, balances, requests, holidays | 2 |
| payroll | Pay components, structures, payroll runs, payslips, country rule packs, final settlement | 3 |
| billing | Subscriptions, invoices, payments | 4 |
| recruitment | Requisitions, jobs, candidates, interviews, offers | 5 |
| onboarding | Joining checklists, candidate portal | 5 |
| lifecycle | Probation, confirmation, promotion, transfer | 5 |
| exit | Resignation, clearances, exit interview | 5 |
| performance | KPIs, reviews, ratings, improvement plans | 6 |
| discipline | Incidents, warnings, show-cause notices, actions | 6 |
| training | Training calendar, sessions, certificates, skills | 6 |
| engagement | Recognition, surveys, suggestions, events | 6 |
| assets | Asset register, allocation, returns | 6 |
| grievance | Grievances, POSH cases | 6 |
| compliance | Policies, acknowledgements, compliance calendar | 6 |

### Folder layout (created in step 0.1)

```
hr_software/
├── CLAUDE.md · PLAN.md · STATUS.md
├── H R requirements.docx
├── docs/specs/          one spec per module, written before we build it
├── backend/             Spring Boot app
├── frontend/            React app
└── docker-compose.yml   local database, file storage, test mail inbox
```

### Login and account security
- Email + password, email verification, "forgot password" by email, password strength rules, lockout after repeated failed attempts.
- New users are invited by email and set their own password.
- Sessions are kept on the server, so suspending a user or a company logs them out at once.
- **Two-step login** (authenticator app) required for platform admins; offered to company admins and payroll users.
- One person = one login, even if they work with more than one client company (for example an HR consultant); they switch company inside the app.
- Login history kept for every user.

### Built for many countries from day one
- Each legal entity has a country, currency, fiscal year and language; each branch has a time zone, weekly-off pattern and holiday calendar.
- Money is stored with its currency and exact decimals (some currencies use 3 decimals).
- Times are stored in UTC and shown in the branch's time zone, so night shifts and branches in different countries calculate correctly.
- ID documents and bank details follow the country — India: PAN, Aadhaar (masked), UAN, ESIC number, IFSC; UAE: Emirates ID, passport, visa, labour card, IBAN; any country: passport.
- All screen text goes through translation files; layouts are ready for right-to-left languages such as Arabic.
- Dates, numbers and currencies are formatted for the user's language and country.

### Country rule packs (payroll and labour law)
A rule pack holds one country's pay components, statutory deductions and employer contributions, rates/slabs/limits **with effective dates**, rounding rules, leave-law defaults, public holidays, ID document types, payslip requirements, gratuity/end-of-service rules and statutory file formats. You maintain them from the platform admin console, so when a law changes every client gets the update without a code change. India is built first (Phase 3); other countries are added when a client needs them.

### Environments

| Environment | Where | Used for |
|---|---|---|
| Local | Your Mac (Docker) | Building and first testing |
| Staging | Cloud, same set-up as production | Testing before each release; demos |
| Production | Cloud | Real client companies |

Hosting is chosen before the pilot go-live (step 2.10). Options: DigitalOcean (Bangalore) — simplest; AWS (Mumbai) — most widely trusted, more complex. Everything runs in Docker, so we can move later. If Gulf or European clients need their data kept in their own region, a second copy of the platform can run there.

### Backups and monitoring (from the first deployment)
- Daily database backups plus point-in-time recovery; a restore test every month.
- Uploaded files backed up.
- Error tracking and uptime alerts.
- No personal data in application logs.

---

## 4. Shared engines (built once, used everywhere)

Most of your 20 modules repeat the same few patterns. Each pattern is built once and reused.

### 4.1 Approval workflow engine — Phase 0
- Approval chains set per company and per request type, for example your leave chain: **Employee → Reporting Manager → HR → Final approval (if required)**.
- Steps can be: reporting manager, manager's manager, department head, a role (e.g. HR) or a named person.
- **(added, owner's yes 2026-12-26)** a role step goes only to the holders who cover the requester's branch, legal company or department; different steps for a branch, a department or a kind of leave.
- Conditions, e.g. "leave longer than 3 days also needs HR".
- Approve, reject or send back with comments; full history kept.
- Reminders and escalation when a step waits too long; delegation when an approver is away.
- One "My approvals" inbox for every kind of request.
- **(added, owner's request 2026-12-24)** a "Waiting for your approval" box on Home with the first five requests waiting for that person.
- Used by: profile change requests, attendance corrections, leave, overtime, payroll approval, manpower requisitions, offers, probation confirmation, promotions, transfers, salary revisions, resignations, clearances, asset requests, training nominations.

### 4.2 Letter and document templates — engine in Phase 1, letters added by phase
- Templates with merge fields filled from the database (name, designation, salary, dates…).
- Letterhead, signature and stamp per legal entity; reference numbers; template versions.
- Generate one PDF or many at once; save to the employee's documents; email it; employee downloads it in self-service.

Your 16 letters:

| Letter | Purpose | Phase |
|---|---|---|
| Offer Letter | Candidate selection | 5 |
| Appointment Letter | Employee appointment | 1 |
| Joining Letter | Joining confirmation | 5 |
| Employment Agreement | Employment terms | 1 |
| Welcome Letter | Employee onboarding | 5 |
| Confirmation Letter | Probation completion | 5 |
| Promotion Letter | Employee promotion | 5 |
| Salary Revision Letter | Salary increment | 3 |
| Transfer Letter | Branch/department transfer | 5 |
| Warning Letter | Policy violation | 6 |
| Show-Cause Notice | Explanation request | 6 |
| Appreciation Letter | Employee recognition | 1 |
| Experience Certificate | Employment record | 1 |
| Relieving Letter | Employee exit | 5 |
| Salary Certificate | Salary confirmation | 3 |
| NOC | No-objection certificate | 1 |

### 4.3 Documents and files — Phase 1
- Document types per company, including which are mandatory for which employee types.
- Upload by HR or by the employee; verification status (pending / verified / rejected with a reason).
- Expiry dates with reminders (passports, visas, contracts, certificates).
- Access rules: employees see their own; HR by scope; confidential types restricted.
- Version history; virus scan on upload **(added)**.

### 4.4 Notifications — Phase 0
- Email and in-app notifications from editable templates.
- Each user chooses their notification preferences.
- Later: push notifications (Android app) and WhatsApp (Phase 7).

### 4.5 Scheduled jobs — Phase 0, jobs added by phase
Daily attendance processing, missing-punch alerts, birthday and work-anniversary reminders, document-expiry reminders, probation-due reminders, contract-renewal reminders, leave credit and year-end processing, compliance due dates, approval reminders, scheduled reports.

### 4.6 Audit log — Phase 0
Who did what, when, from where, with old and new values — for every change to business data, every login, every "view as" and every view of sensitive data. Each company sees its own audit log; you see the platform's.

### 4.7 Excel import and export — Phase 0
Download a template → fill it in → upload → see problems row by row before anything is saved → import. Every list can be exported to Excel.

### 4.8 Reports and dashboards — framework in Phase 0, reports added by phase, completed in Phase 7
Filters (legal entity, branch, department, dates), choice of columns, Excel/PDF export, saved reports, scheduled email delivery. Dashboards built from widgets that respect each user's permissions.

### 4.9 Custom fields — Phase 1
Companies add their own fields (text, number, date, dropdown, yes/no) to employee profiles and some other screens, without code changes.

---

## 5. Phases 0–7, step by step

Before building each step, Claude writes a short spec in `docs/specs/` that includes the questions only you can answer.

### Phase 0 — Foundation

**Goal:** the base every module stands on — login, companies, roles, data isolation, the platform admin console and the shared engines.
**Your document's modules:** none directly — everything here is **(added)**, needed for a multi-company SaaS.

| Step | What we build |
|---|---|
| 0.1 | **Project setup:** git repository, backend skeleton (Spring Boot), frontend skeleton (React), Docker for local database / file storage / mail, coding standards, first automated tests, README explaining how to run it |
| 0.2 | **Login and security:** users, email + password, email verification, forgot password, invitations, lockout, server sessions, login history (two-step login moved: before real client data) |
| 0.3 | **Multi-tenancy:** client companies (tenants), memberships, company switcher, row-level security, isolation tests |
| 0.4 | **Organization structure:** legal entities (country, currency, fiscal year, registration numbers, letterhead), branches (address, time zone, GPS location and radius, weekly-off pattern), departments with sub-departments, designations, grades, employee categories, employment types |
| 0.5 | **Roles and permissions:** permission list per module, built-in roles, custom roles, data scopes, checks on every screen and API |
| 0.6 | **Platform admin console v1:** client companies (create / edit / suspend / reactivate / close), invite first admin, plans and module switches, employee limits, usage overview, support log (**done**). Platform users (admin and support roles) are also done. "View as" was built, then switched off on 2026-12-18 (code kept; turned on only by the `VIEW_AS_ENABLED` setting). Editing global settings and announcements are left for later (owner's choice, 2026-12-17) |
| 0.7 | **Company setup (done, logo moved to 0.8 with file storage):** company profile and logo, setup checklist for new companies, users and role assignment (basic version built in 0.5), company settings (date format, language, employee ID format) |
| 0.8 | **Shared engines v1:** audit log, file storage (and the company logo upload), notifications (email + in-app), scheduled jobs, approval workflow engine, Excel import/export framework, report framework |
| 0.9 | **App shell** (moved before 0.6): sign-in screens, main layout with a menu that shows only enabled modules and permitted screens, company switcher, notification bell, "My approvals" inbox, phone-friendly layout, translations set up, installable as a PWA |
| 0.10 | **Review with you:** walk-through on your Mac, fixes, and a new estimate for the remaining phases |

**Questions for you:** product name; your company's web domain; default employee ID format (e.g. ABC-0001); names you prefer for the built-in roles.

**Done when:** you (as platform admin) can create a client company and invite its admin; that admin can sign in, set up legal entities, branches, departments and roles, and invite users; automated tests prove one company cannot see another's data; every change shows in the audit log.

---

### Phase 1 — Core HR and Self-Service

**Goal:** a complete, searchable employee database with documents, letters and employee self-service.
**Your document's modules:** 2 Employee Management · 13 Documents & HR Records · 18 HR Letters (engine + first letters) · 20 Self-Service (part 1) · 1 HR Dashboard (part 1)

#### 1.1 Employee personal details — module 2
- Employee ID (automatic, in the company's format)
- Employee name · Profile photograph · Date of birth · Gender
- Contact number · Email address · Residential address
- Emergency contact details · Blood group (optional)
- **(added)** Permanent address, nationality, marital status (optional), personal and work email
- **(added)** Country-specific ID numbers (masked on screen) and bank accounts in the country's format
- **(added)** Custom fields chosen by the company

#### 1.2 Employment details — module 2
- Date of joining · Employee designation · Department · Branch · Reporting manager
- Employment type · Employment status · Probation period · Confirmation date
- Work location · Employee category
- Salary structure — in Phase 1 we record the agreed pay (annual CTC, currency, effective date); full salary structures come with payroll in Phase 3
- **(added)** Legal entity, grade, contract end date (for renewals), notice period
- All job details are kept with effective dates, so the history builds itself

#### 1.3 Employee records and history — module 2
- Employee profile (one page with tabs)
- Employee history (timeline of every change, with date and who made it)
- Promotion history · Transfer history · Salary revision history
- Disciplinary records (entries for now; full module in Phase 6)
- Performance history (entries for now; full module in Phase 6)

#### 1.4 Directory and organization chart — DROPPED (owner, 2026-12-19)
Not in the requirements. The Employees list already searches and filters, and the organization chart is not needed to run HR. Can be raised again later as a small separate request.

#### 1.5 Bulk import and export — (added)
Import existing employees from Excel with row-by-row checking before saving; export any list.

#### 1.6 Employee documents — module 13
- Employee qualification certificates · Identity documents · Address proof
- Employment agreements · Appointment letters · Promotion letters · Salary revision letters
- Warning letters · Experience certificates · Relieving letters · Resignation letters
- Performance evaluation records · Background verification records · Employee policy acknowledgements
- Document expiry reminders · Document verification status
- **(added)** Mandatory documents per employee type; pending-documents list per employee

#### 1.7 Letter engine — module 18
Templates, merge fields, letterhead per legal entity, PDF, bulk generation (see 4.2).
First letters: Appointment Letter · Employment Agreement · Experience Certificate · NOC · Appreciation Letter.

#### 1.8 Employee Self-Service, part 1 — module 20
- View personal profile
- Update permitted personal details (sent to HR for approval)
- Download HR letters
- View company announcements
- Access company policies (documents now; acknowledgements in Phase 6)
- Track HR requests ("My requests")
- **(added)** View and upload my documents

#### 1.9 Announcements — (added, used by module 20)
To the whole company, a legal entity, a branch or a department; shows who has read them.

#### 1.10 HR Dashboard, part 1 — module 1
- Total number of employees · Active employees · New joinings
- Employees on probation · Upcoming birthdays · Work anniversaries
- Upcoming contract renewals · Employees under notice period (from status; full exit process in Phase 5)
- Pending HR approvals · Pending employee documents
- Department-wise employee strength · Branch-wise employee strength

#### 1.11 Reports, part 1 — module 19
Employee master report · New joining report · Department-wise employee report · Branch-wise employee report · Employee document pending report

#### 1.12 Employee sign-in access — (added, owner's request 2026-12-19; not in the requirements)
An **Access tab** on the employee profile (invite to sign in, send again, link to an existing sign-in after confirmation, roles, remove access), a **Sign-in** filter on the Employees list, and a **bulk invite** (up to 200 at a time) for imported people. Closes the gap that imported people, and anyone added without the invitation tick, cannot get a working self-service sign-in. Setup → Users and access stays. Spec: docs/specs/1.12-employee-sign-in-access.md.

#### 1.13 Own-record rule — (added, owner's request 2026-12-22; not in the requirements)
On their **own** record everyone except a Company admin acts as an ordinary employee: an HR permission does not let a person change their own details, job, pay, ID numbers, bank accounts, disciplinary or performance records, documents (add, replace, check, withdraw), punches (add, cancel) or shift. They use Me → My profile (changes approved by someone else) or ask another HR person. A Company admin may still change their own record; the audit log says "Changed own record (as Company admin)". Closes the gap found on 2026-12-22 that the reach check never asked "is this person you?". Spec: docs/specs/1.13-own-record-rule.md.

**Questions for you:** which personal details employees may change themselves; mandatory documents per employee type; the employment types and statuses you want; your current letter formats; the default probation period.

**Done when:** HR can add or import employees, manage their documents and generate letters as PDFs; employees can sign in, see their profile, request changes and download letters; the dashboard shows live numbers.

---

### Phase 2 — Attendance and Leave → first pilot go-live

**Goal:** daily attendance and leave fully running for 1–2 pilot client companies.
**Your document's modules:** 5 Attendance Management · 6 Leave Management · 1 HR Dashboard (attendance part) · 20 Self-Service (part 2)

#### 2.1 Time set-up — module 5
- Shifts: start/end, breaks, night shifts that cross midnight, **(added)** flexible hours
- Grace time, late-arrival and early-departure rules, half-day and full-day hour limits
- **(added)** Shift rosters and rotations
- **(added 2026-12-25)** Two choices when lateness or leaving early is excused (R3, built). Extra shifts (double shifts), a warning for long duty across dates, and the hours over the overtime limit shown beside it (R1, R2, R4, built 2026-12-25; each company sets its own). Rules in `docs/specs/working-time-plan.md`, section 9
- Weekly off management — pattern per branch (e.g. every Sunday; 2nd and 4th Saturday; Friday–Saturday)
- Holiday calendars per country/state/branch; **(added)** optional holidays

#### 2.2 Punching in and out — module 5
- Daily attendance tracking · Employee punch-in · Employee punch-out
- Mobile attendance (phone web app)
- GPS-based attendance (if required) — allowed only within the branch's radius; exceptions for field staff
- Face recognition attendance (optional) — Phase 2 takes a selfie with each punch for HR to check; automatic face matching later (needs employee consent; face data needs careful handling under privacy laws)
  - **Owner's decision 2026-12-22:** the selfie with each punch and face recognition both move to a later step; 2.2 is built without them (no selfie, no consent screen, no keeping time).
- Biometric attendance integration — punches from office machines (brands to confirm; many ZKTeco/eSSL machines can send punches straight to a server, otherwise we sync from their PC software)
  - **Owner's decision 2026-12-22:** left out of 2.2; it becomes step **2.2b** once the machine brand and model are known. The punch record already has a "machine" source.
- **(added)** Web punch from a computer, optionally only from the office network
- **(added)** Manual entry by HR with a reason (audited)
- Note: a phone web app cannot fully stop "fake GPS" apps; the Android app in Phase 7 makes this stronger.

#### 2.3 Attendance calculation (runs automatically every day) — module 5
- Full-day attendance · Half-day calculation · Weekly offs · Holiday attendance
- Late arrival tracking · Early departure tracking
- Missing punch-in alerts · Missing punch-out alerts
- Overtime calculation (rules per company: minimum minutes, rates, approval needed or not)
  - **Owner's decision 2026-12-29:** overtime counts only when it was asked for before the work; replaces the automatic overtime for days from 2026-12-30 (step 2.6c, built).
- **(added)** Month-end attendance lock before payroll

#### 2.3b "Attendance starts on" date — (added, owner's request 2026-12-31; not in the requirements)
Spec: `docs/specs/2.3b-attendance-start-date.md` (built 2026-12-31; the owner tries it next). One date for each legal company, in Setup → Attendance rules. Days before the date stay empty, and the month can still be locked.

#### 2.4 Corrections — module 5
Attendance regularization · Attendance correction requests (through the approval engine; optional monthly limits)
- **(added, owner 2026-12-24)** Fixes to 2.3 days-off gaps: missing punch and punch-out reminder, recalculation after holiday or weekly-off changes, locked months protected, short work marked, days-off count in the month list

#### 2.5 Leave types and policies — module 6
- Leave types: Casual leave · Sick leave · Earned leave · Annual leave · Maternity leave · Paternity leave · Loss of pay · Compensatory off · **(added)** company-defined types
- Leave policy configuration per legal entity / branch / employee group, starting from country templates:
  - yearly entitlement and how it is credited (monthly, quarterly, yearly or all at once)
  - pro-rata for new joiners; who is eligible (e.g. only after probation)
  - minimum/maximum days per request; advance notice; half-days allowed or not
  - **(added)** whether weekends/holidays between leave days count ("sandwich rule")
  - documents required (e.g. medical certificate); negative balance allowed or not
  - Leave carry-forward (limits, expiry) · Leave encashment (limits; at year end or exit)
  - **(added)** paid / half-paid / unpaid stages (needed in some countries, e.g. UAE sick leave)
- Compensatory off earned by working on holidays or weekly offs, with expiry

#### 2.6 Leave in daily use — module 6
- Leave application (shows the balance before submitting) · Leave approval
- Leave approval workflow: **Employee → Reporting Manager → HR Department → Final Approval (if required)**
- Leave cancellation · Leave balance tracking · Employee leave history
- Leave calendar (team, department, company)
- **(added)** Year-end processing: carry forward, lapse, encashment
- **(added)** HR balance adjustments with a reason (audited)
- Loss-of-pay days passed on to payroll (Phase 3)

#### 2.6c Planned overtime, extra shifts and work on days off — (added, owner's request 2026-12-29; not in the requirements)
Spec: `docs/specs/2.6c-planned-extra-work.md`. The manager asks before the work, the employee accepts or declines, the app compares the plan with the punches, the manager confirms. No extra work of any kind counts without this. Parts 1 to 6 are built (2026-12-29; the owner tries them next):

| Part | Work | Priority |
|---|---|---|
| 1 | Fix requests that get stuck when withdrawn or sent back; tell employees when an extra shift is added or removed | Essential |
| 2 | Remove "Does not need to punch": everyone follows a fixed shift or flexible hours | Essential |
| 3 | People without a shift: reminders to HR, give a shift from the list, comp off no longer missed | Essential |
| 4 | Planned overtime; late arrival kept separate (company setting); automatic overtime ends | Essential |
| 5 | Extra shifts with an answer from the employee, a change option and a reason | Essential |
| 6 | Work on weekly offs and holidays asked for before the day, each with its own benefit | Essential |
| 7 | Limits per week, month and quarter; warnings for short rest and many nights in a row | Later (owner, 2026-12-29) |
| 8 | Payroll admin reads the approved totals; the shift form warns when a few minutes late would cost half a day | Later, before payroll |

- **Not now:** unplanned overtime (owner decides later), one punch a day, employees asking for overtime, a supervisor role, different overtime rules per branch.
- **Before payroll (Phase 3), with a labour-law consultant:** overtime inside long shifts (after 8 hours a day or a weekly limit), the overtime rate, limits per state, and extra time nobody asked for.

#### 2.7 Employee Self-Service, part 2 — module 20
Spec: `docs/specs/2.7-employee-self-service-part-2.md` (built 2026-12-30; the owner tries it next). The pages below were built in steps 2.1 to 2.6; this step added the shortcuts and the extra work line on Home.

View attendance · Request attendance corrections · Apply for leave · View leave balance · View company holidays · **(added)** punch in/out · **(added)** team calendar and approvals for managers

#### 2.8 HR Dashboard, part 2 — module 1
Spec: `docs/specs/2.8-hr-dashboard-part-2.md` (built 2026-12-30; the owner tries it next).

Employees on leave · Employees absent today · Employees with late arrivals · Employees with missing punch records · Monthly attendance summary

#### 2.9 Reports, part 2 — modules 5, 6, 19
Spec: `docs/specs/2.9-reports-part-2.md` (built 2026-12-31; the owner tries it next).
Attendance report · Monthly attendance reports (month totals built 2026-12-25) · Branch-wise attendance reports · Leave report · Department-wise leave reports · Employee leave history · **(added)** late/early report, overtime report, attendance register

#### 2.10 Getting ready for the pilot go-live — (added)
- Choose hosting and the email-sending service; set up staging and production with HTTPS on your domain
- Backups (with a tested restore), error tracking, uptime alerts
- Terms of Service, Privacy Policy and Data Processing Agreement (you, with a lawyer)
- Short user guides for HR, managers and employees
- Import the pilot companies' employees, policies and holidays
- A simple support process (how clients report problems)

★ **Pilot go-live** with 1–2 client companies (invoiced by hand until Phase 4).

**Questions for you:** the pilot clients' shifts, grace time, half-day and overtime rules; GPS radius (selfies come later); biometric machine brands and models; their leave policies and approval chains; leave year (January–December or April–March).

**Done when:** pilot employees punch in every day (phone, web or biometric machine); managers approve leave and corrections; HR gets correct monthly attendance and leave reports; the month-end lock works.

---

### Phase 3 — Payroll engine and India rule pack

**Goal:** correct monthly payroll for the pilot companies, proven by a parallel run.
**Your document's modules:** 7 Payroll & Salary Management · 1 HR Dashboard (payroll part) · 20 Self-Service (part 3) · 18 HR Letters (salary letters)

#### 3.1 Salary structures — module 7
- Employee salary structure with: Basic salary · HRA · Conveyance allowance · Special allowance · Other allowances (as a ready template the company can change)
- **(added)** Pay components of any kind — earnings, deductions, employer contributions — with formulas (e.g. HRA = 40% of Basic)
- **(added)** Structure templates by grade; annual pay (CTC) breakdown; effective dates
- **(added)** Pay calendars and pay groups per legal entity; currency per legal entity; rounding rules

#### 3.2 Monthly inputs — module 7
- Attendance-based salary calculation · Loss of pay deduction (from Phase 2)
- Overtime payments (from Phase 2) · Incentives · Performance bonuses
- Advance salary (recovered over months) · **(added)** loans with monthly recovery
- **(added)** One-time earnings/deductions by Excel upload
- **(added)** Arrears when a salary revision is back-dated

#### 3.3 Monthly payroll run — module 7
- Monthly payroll processing: open the month → lock attendance → pre-checks (missing bank details, joiners, leavers) → calculate → review (compare with last month) → fix → **payroll approval** → lock
- Payslip generation (PDF; employees download in self-service; email optional)
- Salary transfer records (bank transfer file in each bank's format; payment status)
- **(added)** Re-run before lock; separate runs for bonuses or final settlements

#### 3.4 India rule pack — modules 7 and 17
- Professional tax (state-wise slabs, including states that collect half-yearly)
- Employee State Insurance (ESI) (eligibility limit, contribution periods)
- Provident Fund — employee and employer shares, pension split, wage ceiling, voluntary PF (your document lists "PF and ESI records" under compliance)
- **(added)** Labour Welfare Fund (state-wise)
- **(added)** Income tax deducted at source (TDS) on salary — old/new regime, investment declarations and proofs, monthly projection, quarterly return data, annual tax certificate for employees. Not in your document, but Indian employers must do it. India's new Income-tax Act applies from April 2026, so section and form names are confirmed with a CA when we build this.
- **(added)** Gratuity and statutory bonus calculations
- **(added)** New labour codes: the "wages" definition (the 50% rule) — confirm with a CA how it applies to PF and gratuity when we build this
- **(added)** Statutory files and reports: PF ECR file, ESI contribution file, PT and LWF reports
- All rates and limits are dated settings, maintained in the platform admin console

#### 3.5 Salary revision — modules 2, 7, 14
Salary revision with effective date, approval and arrears · Salary Revision Letter · history on the employee profile

#### 3.6 Full and final settlement calculation — modules 7, 16
Last salary, leave encashment, notice pay (recovery or payout), gratuity, deduction of advances / loans / unreturned assets, F&F statement (PDF). The exit process that uses it is built in Phase 5.

#### 3.7 Payroll reports — modules 1, 7, 19
Payroll reports · Employee salary report · Monthly payroll summary (dashboard) · **(added)** payroll register, component-wise report, bank statement, variance report, statutory reports

#### 3.8 Employee Self-Service, part 3 — modules 18, 20
Download payslips · Salary Certificate · **(added)** India: tax declarations and proof upload

#### 3.9 Parallel run and sign-off — (added)
Run 1–2 months alongside the pilot companies' current payroll; compare every employee; a CA checks; then switch over.

#### 3.10 Next country packs — (added)
You choose the second country based on clients (e.g. UAE: WPS salary file, end-of-service gratuity, no income tax).

**Questions for you:** the pilot companies' salary components and formulas; PF on full basic or capped; which states for PT and LWF; pay day; how loss-of-pay days are counted (calendar days, working days or a fixed 30); banks used for salary transfer; whether TDS is in the first payroll release or handled outside for the first months.

**Done when:** one full month's payroll matches the pilot company's existing payroll (or CA-checked figures) for every employee; payslips, bank file and statutory files are correct.

---

### Phase 4 — SaaS business layer (selling to many companies)

**Goal:** new companies can sign up, try, pay and be managed without manual work.
**Your document's modules:** none — everything here is **(added)**.

| Step | What we build |
|---|---|
| 4.1 | **Plans and prices:** module bundles, price per employee per month and/or flat price, monthly or yearly, several currencies, add-on modules, trial length |
| 4.2 | **Subscriptions and payments** with a payment provider (e.g. Razorpay for India; Stripe or Paddle for other countries — decided then): recurring payments, upgrades/downgrades, billing by employee count |
| 4.3 | **Tax invoices** (GST for India; VAT where needed), invoice numbering, credit notes, receipts |
| 4.4 | **Failed payments:** reminders → grace period → read-only → suspension |
| 4.5 | **Self sign-up:** sign-up page → email check → trial company → setup wizard (country, legal entity, branches, policies from country templates) → optional demo data → invite employees |
| 4.6 | **Platform admin billing views:** revenue, trials, failed payments, discounts/coupons, manual invoices |
| 4.7 | **Company lifecycle:** trial → active → overdue → suspended → cancelled → data export → deletion after the retention period |
| 4.8 | **Marketing website, demo company and help centre** (can be simple) |

**Questions for you:** pricing; currencies; payment provider; trial length; what happens when a client doesn't pay; refund policy.

**Done when:** a new company can sign up, try the product, pay online and get a correct invoice, and is suspended automatically if it stops paying.

---

### Phase 5 — Employee lifecycle

**Goal:** from job opening to exit, without typing the same data twice.
**Your document's modules:** 3 Recruitment & ATS · 4 Onboarding & Joining · 14 Transfer, Promotion & Confirmation · 16 Resignation & Exit · 20 Self-Service (resignation)

#### 5.1 Recruitment and Applicant Tracking — module 3
- Manpower requisition (with approval) · Job vacancy creation · Job descriptions (templates) · Job advertisements (careers page per company, shareable links)
- Candidate applications (careers page, manual entry, résumé upload) · Resume database (search, tags) · Candidate tracking
- Interview scheduling (rounds, panel, calendar invites) · Interview scorecards · Interview notes · Interview status
- Technical assessments · Assessment results · Reference checks · Background verification
- Candidate selection · Offer letter generation (with approval; candidate accepts online) · Candidate rejection records
- Recruitment source tracking · Recruitment cost analysis · Time-to-hire reports
- Pipeline stages from your document: **Manpower Request → Job Posting → Candidate Application → Resume Screening → Interview Scheduling → Assessment & Evaluation → Final Selection → Offer Letter → Joining Confirmation**
- **(added)** Candidate consent, and how long candidate data is kept

#### 5.2 Onboarding and joining — module 4
- Employee registration form (filled by the candidate before joining, in a candidate portal) · Employee information form
- Joining checklist (templates per role/branch; tasks for HR, IT, admin and the manager) · Onboarding completion status
- Welcome letter · Appointment letter · Employment agreement · Joining letter
- Qualification certificate collection · Previous employment documents · Identity proof collection · Address proof collection · Bank details · Passport-size photograph · Emergency contact form
- Company policy acknowledgement · Code of conduct acknowledgement
- IT asset allocation · Company ID card request · Email ID creation request (as tasks; the asset register comes in Phase 6)
- Department introduction · Induction training
- **(added)** Candidate becomes an employee in one click, with all data carried over

#### 5.3 Probation, confirmation, promotion and transfer — module 14
- Probation tracking · Probation review (manager form) · Employee confirmation · Probation extension
- Promotion requests · Promotion approval · Designation changes
- Department transfers · Branch transfers · **(added)** transfers between legal entities/countries
- Reporting manager changes · Salary revision approval
- Transfer letters · Promotion letters · Confirmation letters

#### 5.4 Resignation and exit — modules 16, 20
- Exit workflow from your document: **Employee Resignation → Manager Approval → HR Review → Handover → Asset Clearance → Finance Clearance → Full & Final Settlement → Relieving Letter**
- Resignation submission (self-service) · Resignation approval
- Notice period calculation · Notice period tracking · Notice period waiver
- Exit interview · Employee feedback
- Knowledge transfer · Work handover · Document handover · Company asset return
- Department clearance · HR clearance · Finance clearance
- Full and final settlement (from 3.6) · Relieving letter · Experience certificate
- Employee exit status · Employee turnover reports
- **(added)** Termination and absconding cases; eligible-for-rehire flag; sign-in switched off after the last working day

#### 5.5 Reports — module 19
Recruitment report · Resignation report · Employee turnover report · Probation review report

**Questions for you:** hiring approval chain; interview rounds; offer approval; onboarding checklist contents; probation length and review form; notice periods by grade; who does each clearance; exit interview questions.

**Done when:** a candidate goes from requisition to employee without retyping anything; an employee can resign and leave with all clearances, final settlement and letters done.

---

### Phase 6 — People and compliance

**Goal:** the remaining HR modules.
**Your document's modules:** 8 Performance · 9 Discipline & Warnings · 10 Training · 11 Engagement & Welfare · 12 Assets · 15 Grievances · 17 Policies & Compliance · 20 Self-Service (part 4)

#### 6.1 Performance management — module 8
Useful for monitoring academic mentors, sales executives, admission counsellors and other employees.
- Monthly performance evaluation · Quarterly performance evaluation · Annual performance appraisal
- Employee KPI tracking (KPI library per role) · Target achievement (manual entry or Excel import) · Productivity analysis
- Department-wise performance · Individual employee analysis
- Self-appraisal · Manager feedback · HR feedback · Performance ratings
- Strength and weakness analysis · Areas requiring improvement · Corrective action plans
- Performance Improvement Plan (PIP) · Improvement deadlines · Follow-up reviews
- Employee recognition · Promotion recommendations (feed into 5.3)
- Rating scale from your document (each company can edit it):

| Rating | Performance |
|---|---|
| 5 | Outstanding |
| 4 | Excellent |
| 3 | Good |
| 2 | Needs Improvement |
| 1 | Unsatisfactory |

#### 6.2 Discipline and warnings — module 9
- Late attendance records · Attendance irregularities (pulled automatically from attendance) · Leave policy violations · Unauthorized absence · Misconduct records
- Verbal warning records · Written warning letters · Show-cause notices · Explanation letters · Employee responses (through self-service)
- Disciplinary action records · Suspension records · Final warning records
- HR remarks · Management decisions · Repeat violation tracking

#### 6.3 Training and development — module 10
- Employee training requirements · Training calendar
- Induction training · Department training · Technical training · Soft skills training · Communication skills · Leadership development
- Training attendance · Training feedback · Training assessments · Training completion certificates (PDF)
- Employee skill matrix · Training effectiveness reports

#### 6.4 Engagement and welfare — module 11
- Employee birthday reminders · Work anniversary reminders
- Employee appreciation · Employee recognition · Employee of the month
- Festival celebrations · Team activities · Staff meetings · Employee welfare activities · Employee engagement calendar
- Employee feedback · Employee satisfaction surveys (anonymous option) · Suggestion box (anonymous option)
- Employee grievances (linked to 6.6)

#### 6.5 Asset management — module 12
- Company laptop allocation · Mobile phone allocation · SIM card allocation · ID card allocation · Office equipment allocation · Accessories allocation
- Asset handover forms · Asset return requests · Asset condition reports
- Damaged asset records · Lost asset records
- Employee-wise asset register · Asset clearance during resignation (linked to 5.4)

#### 6.6 Grievance management — module 15
- Employee complaint submission (option to stay anonymous) · Complaint category · Confidential grievance records
- Assigned HR personnel · Investigation details · Management review · Resolution actions
- Employee feedback · Grievance closure · Pending grievance reports
- POSH cases (India): Internal Committee members, confidential handling, timelines, annual report data

#### 6.7 HR policies and compliance — module 17
- HR policy handbook · Attendance policy · Leave policy · Payroll policy · Employee conduct policy · Code of ethics · Working hours policy · Overtime policy · Probation policy · Notice period policy · Grievance policy · POSH policy and related records — all with versions and employee acknowledgements
- Statutory compliance calendar (per country/state) · Compliance due-date reminders
- Labour law documentation · PF and ESI records · Professional tax records (where applicable)
- Shops and Establishments compliance (registration and renewal per branch)
- Applicable registers and returns (generated from system data where possible)

#### 6.8 Employee Self-Service, part 4 — module 20
View performance feedback · Submit grievances · **(added)** self-appraisal, surveys, suggestions, training, asset and policy acknowledgements

#### 6.9 Letters — module 18
Warning Letter · Show-Cause Notice

#### 6.10 Reports — module 19
Employee performance report · Employee appraisal report · Employee training report · Disciplinary action report · Asset allocation report

**Questions for you:** review cycles and forms; KPIs per role; discipline rules; asset types; grievance categories and committee members; compliance items per state/country.

**Done when:** every item in modules 8, 9, 10, 11, 12, 15 and 17 works, with its reports.

---

### Phase 7 — Reports, analytics, Android app and integrations

**Goal:** management insight, the Android app and connections to other tools.
**Your document's modules:** 19 HR Reports & Analytics · 1 HR Dashboard (final)

#### 7.1 All reports — module 19
Check and complete all 19: Monthly HR report · Employee master report · New joining report · Resignation report · Employee turnover report · Attendance report · Leave report · Payroll report · Department-wise employee report · Branch-wise employee report · Recruitment report · Employee performance report · Employee training report · Disciplinary action report · Asset allocation report · Employee document pending report · Probation review report · Employee salary report · Employee appraisal report.
Plus saved reports, scheduled emails (e.g. the Monthly HR report on the 1st of each month) and Excel/PDF export.

#### 7.2 Analytics — (added)
Headcount trends, turnover, hiring funnel and time-to-hire, absenteeism, leave trends, payroll cost trends, performance distribution.

#### 7.3 HR Dashboard, final — module 1
All 19 items from your document checked: Total number of employees · Active employees · New joinings · Employees on probation · Employees on leave · Employees absent today · Employees with late arrivals · Employees with missing punch records · Upcoming birthdays · Work anniversaries · Upcoming contract renewals · Employees under notice period · Pending HR approvals · Pending employee documents · Monthly attendance summary · Monthly payroll summary · Department-wise employee strength · Branch-wise employee strength · Employee turnover report.
**(added)** Separate dashboards for managers, employees and you (platform).

#### 7.4 Android app — (added)
The web app packaged for the Play Store (e.g. with Capacitor), push notifications, stronger GPS checks; an iPhone app if needed.

#### 7.5 Integrations — (added)
WhatsApp notifications (payslip ready, leave approved, punch reminders) · accounting export of payroll journals · calendar invites · API and webhooks for clients · Google/Microsoft sign-in for larger clients.

#### 7.6 More country packs
As clients need them.

**Done when:** management receives the monthly HR report automatically; all 19 reports are correct and export properly; the Android app is on the Play Store.

---

## 6. Quality checklist for every feature

A feature is "done" only when:
- It matches its spec, and all your questions in the spec are answered
- Each company's data stays separate — automated tests prove it
- Only the right roles can see and do it, on screens and in the API
- Every change is in the audit log, and sensitive data is masked
- Calculations (attendance, leave, payroll) have tests with known correct answers
- It works on a phone screen, and all its text can be translated
- You have tried it with sample data
- STATUS.md is updated

---

## 7. Where each requirement module is built

| # | Module (your document) | Phase(s) |
|---|---|---|
| 1 | HR Dashboard | 1, 2, 3; completed in 7 |
| 2 | Employee Management | 1 |
| 3 | Recruitment & Applicant Tracking (ATS) | 5 |
| 4 | Employee Onboarding & Joining | 5 |
| 5 | Attendance Management | 2 |
| 6 | Leave Management | 2 |
| 7 | Payroll & Salary Management | 3 |
| 8 | Employee Performance Management | 6 |
| 9 | Employee Discipline & Warning Management | 6 |
| 10 | Employee Training & Development | 6 |
| 11 | Employee Engagement & Welfare | 6 |
| 12 | Employee Asset Management | 6 |
| 13 | Employee Documents & HR Records | 1 |
| 14 | Employee Transfer, Promotion & Confirmation | 5 (salary revision in 3) |
| 15 | Employee Grievance Management | 6 |
| 16 | Resignation & Employee Exit Management | 5 (final settlement calculation in 3) |
| 17 | HR Policy & Compliance Management | 6 (statutory payroll rules in 3) |
| 18 | HR Letters & Document Automation | Engine in 1; letters in 1, 3, 5, 6 |
| 19 | HR Reports & Analytics | Each phase adds its reports; completed in 7 |
| 20 | Employee Self-Service Portal (ESS) | 1, 2, 3, 5, 6 |

---

## 8. How we work together

### For each module
1. **Spec** — Claude writes `docs/specs/<step>-<module>.md`: screens, fields, rules, who can do what, notifications, reports, unusual cases, and questions for you.
2. **Your answers** — you answer the questions (in chat is fine); Claude records them in the spec.
3. **Build** — database changes, backend, screens, tests.
4. **You test** — on your Mac (later on staging) with sample data.
5. **Finish** — Claude fixes what you find and updates STATUS.md; the work is saved in git.

### Your part
- Decide the business rules (you know your clients and HR practice)
- Test every feature and report anything odd
- Provide sample data with real names and numbers changed
- Find pilot clients; get a CA to check payroll results
- Own the accounts: GitHub, hosting, domain, email service, payment provider

### Claude's part
- Design, code, database, tests, documentation
- Setup and deployment steps, explained in plain words
- Keeping CLAUDE.md, PLAN.md and STATUS.md up to date

### Every session
Claude starts by reading STATUS.md and ends by updating it, so nothing is lost between sessions.

---

## 9. Decisions still needed

The live status of each item is in STATUS.md.

| Decision | Needed by |
|---|---|
| Product name | Step 0.1 |
| Your company's web domain (for code package names; later the website) | Step 0.1 |
| Sample employee list and current letter formats | Phase 1 |
| Pilot client companies, their leave policies and attendance rules | Phase 2 |
| Biometric machine brands/models | Phase 2 |
| Hosting provider and region; email-sending service | Step 2.10 (before the pilot) |
| Pilot clients' payroll details; TDS in the first payroll release or not | Phase 3 |
| Pricing, currencies, payment provider | Phase 4 |
| Second payroll country | After Phase 3 |
| iPhone app; Arabic screens; login without email | When clients need them |

---

## 10. Risks and how we handle them

| Risk | How we handle it |
|---|---|
| The project is very large | Phases; pilot go-live after Phase 2; shared engines reused everywhere |
| One company sees another's data | Two locks plus automated tests on every change |
| Payroll mistakes | Tests with known answers, a 1–2 month parallel run, CA sign-off |
| Laws change | Rates and rules are dated settings, not code |
| Every country's tax law is huge | Country packs only when a client needs them |
| Personal data protection (India's DPDP Act, Europe's GDPR, Gulf data laws) | Encryption, masking, access logs, consent, data export and deletion, contracts with clients |
| Fake GPS punches | Geofence now (accuracy and distance kept with each punch); selfie later; stronger checks in the Android app |
| Some client staff have no email address | Add mobile OTP or employee-code login when a client needs it |
| Only one person on the business side | Clear docs, STATUS.md, simple hosting |

---

## 11. Rough timeline

**Re-estimated 2026-12-18, at the end of Phase 0.** Phase 0 took about 3 days (16–18 Dec 2026) against the first guess of 3–4 weeks. Phase 0 was mostly well-known building blocks, so the later phases will not all be that fast. What slows a phase down is not the building but (1) waiting for your decisions on leave, attendance and payroll rules, (2) your testing and feedback, and (3) real-world checks such as the payroll parallel run.

| Phase | First guess | New guess (building time, if your answers arrive quickly) |
|---|---|---|
| 0 Foundation | 3–4 weeks | **Done in about 3 days** |
| 1 Core HR + Self-Service | 3–4 weeks | 1–2 weeks |
| 2 Attendance + Leave → pilot | 4–5 weeks | 2–3 weeks, plus time to set up the pilot companies' rules |
| 3 Payroll + India pack | 6–8 weeks, then a 1–2 month parallel run | 3–5 weeks, then the same 1–2 month parallel run (fixed by the calendar, not by building) |
| 4 SaaS business layer | about 3 weeks | 1–2 weeks |
| 5 Employee lifecycle | 5–6 weeks | 2–4 weeks |
| 6 People and compliance | 5–6 weeks | 2–4 weeks |
| 7 Reports, analytics, Android app | 3–4 weeks | 2–3 weeks |

**Reading it:** the pilot go-live could be about 1–2 months away, and everything else about 4–6 months, not counting the payroll parallel run and hosting and legal set-up. The biggest risks to these dates are late answers to the "Waiting on you" list in STATUS.md, payroll rules that turn out more complex than expected, and fixes after real users try it. These are still guesses built on one finished phase; we re-estimate again after Phase 2 (pilot).

---|---|
| 0 Foundation | 3–4 weeks |
| 1 Core HR + Self-Service | 3–4 weeks |
| 2 Attendance + Leave → pilot | 4–5 weeks |
| 3 Payroll + India pack | 6–8 weeks, then a 1–2 month parallel run |
| 4 SaaS business layer | about 3 weeks |
| 5 Employee lifecycle | 5–6 weeks |
| 6 People and compliance | 5–6 weeks |
| 7 Reports, analytics, Android app | 3–4 weeks |

About 3 months to the pilot go-live, and roughly 9–12 months for everything. These are rough guesses: the real pace depends mostly on how quickly rules are decided and features are tested. We re-estimate after Phase 0.

---

## 12. Glossary

| Term | Meaning |
|---|---|
| SaaS | Software sold as a subscription and used in the browser |
| Tenant / client company | One subscribing company and all of its data |
| Legal entity | A registered company inside a client (usually one per country) |
| Platform admin | You — the owner of the product, above all client companies |
| PWA | A web app that can be installed on a phone's home screen like an app |
| Row-level security (RLS) | A PostgreSQL feature that hides rows that don't belong to the signed-in company |
| Modular monolith | One application split into clear internal modules |
| Migration | A versioned script that changes the database structure |
| Country rule pack | One country's payroll and labour-law settings, with effective dates |
| Geofence | The allowed area around a branch for GPS punching |
| Parallel run | Running the new payroll alongside the old one and comparing results |
| Staging | A copy of the live system used for testing before release |
| Two-step login (2FA) | A code from an authenticator app in addition to the password |
| CTC | Cost to company — the annual pay package |
| LOP | Loss of pay |
| F&F | Full and final settlement |
| PF / ESI / PT / LWF / TDS | Indian statutory items: Provident Fund, Employees' State Insurance, Professional Tax, Labour Welfare Fund, Tax Deducted at Source |
| WPS | Wage Protection System — salary file required in the UAE |
| ESS | Employee Self-Service |
| ATS | Applicant Tracking System |
| PIP | Performance Improvement Plan |
| POSH | Prevention of Sexual Harassment (India) |

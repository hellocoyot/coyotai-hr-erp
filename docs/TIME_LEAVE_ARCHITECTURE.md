# Time, attendance, leave and shared approvals

This is the implemented Phase 3 core. `PHASE_3_DEVELOPMENT.md` records verification and release gaps; it does not claim full production acceptance.

## Boundaries and reuse

The existing modular monolith, OIDC/BFF, `TenantTransactions`, permissions, organization scopes, employee records, dated employment/assignments, own-record links, audit and in-app notifications are reused. Shared approvals live in `shared/workflow`; they call domain handlers inside the same transaction as the final decision. No separate leave approval engine or employee store is introduced.

```mermaid
flowchart LR
  D[Immutable calendar / shift / policy versions] --> S[Resolved employee schedule]
  E[Existing dated employment] --> S
  S --> R[Immutable raw events]
  R --> C[Normalization / pairs / calculation revision]
  A[Approved append-only correction] --> C
  L[Approved leave day snapshots] --> C
  C --> F[Finalized period snapshot]
  F --> O[Approved overtime / comp-off]
  W[Shared sequential workflow] --> A
  W --> L
  W --> O
  O --> G[Immutable leave ledger]
  L --> G
```

## Configuration and schedules

`time_definitions` is a common registry for WORK_CALENDAR, HOLIDAY_CALENDAR, SHIFT and ATTENDANCE_POLICY; `time_definition_versions` stores typed, validated immutable configuration. Unknown properties fail validation. Work calendars use a one-to-eight-week pattern anchored to a date, plus explicit date exceptions; no day of the week is hardcoded as an off day. Holiday calendars have explicit country, region, year and branch applicability, mandatory/optional catalog flags and an overlap rule. Optional holiday selection is pending, so an optional catalog entry does not silently become an off day.

Scheduling resolves existing employment and assignment rows for each work date, verifies scope and applicability, and stores their organization IDs, immutable version references, IANA zone, start/end instants and rule snapshot. Overnight work remains one scheduled work date. Ambiguous/gap local timestamps and impossible resolved durations are rejected. Conflicts include both shifts' configured minimum rest. Bulk/range operations are bounded, previewable and retry-safe with an assignment key.

One active occurrence is permitted per employee/work date. An unused open occurrence may be cancelled with an audited reason and replaced; raw/calculated attendance or active requests prevent cancellation. Cancelled occurrence data is retained. Policy revisions cannot rewrite previously resolved schedules or finalized results.

Authorized HR may explicitly backfill an inactive employee record only for dates before today in the schedule's time zone, subject to the same dated employment, assignment and scope checks. This permits historical completeness without reactivating the record. New schedules today/future remain blocked for inactive records.

## Punches, calculations and finalization

Raw source events are INSERT/SELECT only for the runtime role, deduplicated by tenant/source/source-ID/event-key. Manual, integration, biometric and CSV source metadata can be recorded through the authorized API; file/device ingestion adapters are not implemented. Events explicitly reference the intended schedule. Web events derive the employee from the verified link and timestamp from the server; clients cannot backdate them or supply another employee ID.

Each calculation retains the normalized disposition of every event, matched IN/OUT pairs, first/last times, gross/break/net minutes, independent exceptions and immutable policy ID. Unknown directions are either unresolved or alternated by explicit policy. Near duplicates remain in the source/history. Off-clock gaps reduce the remaining fixed unpaid break deduction rather than charging the same break twice.

Missing-punch regularization requires a frozen policy's route and deadline. Approved requests add immutable adjustments and recalculate open attendance; raw events are untouched. AM/PM leave splits the shift at its elapsed-time midpoint and halves the expected minutes and fixed unpaid break. Full leave removes the work requirement; conflicting work is retained and flagged. Dated exit yields NOT_SCHEDULED when unused; employment/assignment/leave-work conflicts prevent finalization.

Periods are legal-entity ranges. Finalization requires complete schedules for eligible dates, calculated records, no incomplete punches, no unresolved requests or work conflicts, and calculations that include every raw event/adjustment. Snapshots retain exact revision IDs. Finalized periods reject new source events, adjustments, calculations and schedule status changes. Reopen requires privilege, version and reason, and preserves earlier snapshots. These are trusted attendance results, not payroll processing.

## Leave accounting

Leave types and immutable policy versions are separate from dated employee enrollments. Overlaps for the same employee/type are rejected; assignments are explicit rather than inferred from ambiguous organizational defaults. Enrollment eligibility is checked against dated employment. A prospective end action records history and permits a new policy enrollment. Applications spanning versions or leave years must be split. Draft submission rechecks the same dated schedule IDs and chargeable day snapshots.

Ledger amounts use PostgreSQL numeric/Java BigDecimal with four decimal places. Available balance is `sum(balance_delta - reserved_delta)`. Submission reserves units; approval debits the balance and releases the reservation in one event; rejection/withdrawal releases the reservation; approved full cancellation creates one compensating credit after its workflow. Transaction locks and unique event keys prevent duplicate approvals, double accrual and competing reservations from overdrawing the configured limit. Untracked types permit usage without an entitlement restriction and are labelled accordingly in ESS.

Monthly accrual credits each enrollment/month once, counts eligible joining/exit/transfer dates, and applies configured calendar-day proration. A zero event makes an ineligible full-month-only run retry-safe. Historical entries are never edited. Carry-forward, expiry lots, encashment, annual variants and scheduled jobs remain pending.

## Shared approvals and overtime

Published routes contain one to five explicit authorized tenant approvers. Instances retain the resolved sequence and original requester, employee and organization. Only the current assignee may act; self approval, stale versions, foreign tenant IDs and out-of-scope actions are rejected. Domain updates, history, audit and actual in-app notifications commit together. No email, delegation or escalation is simulated.

Overtime uses a current finalized attendance revision. Effective policy precedence is branch+category, branch, category, then tenant default; equal-precedence ambiguity is rejected. Within a policy, the latest version effective on the work date applies. Eligibility uses finalized net work, calendar classification, thresholds and rounding. One occurrence can generate one compensation approval. Comp-off credits reference the approved record and one immutable leave-ledger event, with an eligible target enrollment. Salary, prior authorization, expiry and post-compensation reopen reconciliation remain pending.

## Security and operations

Every tenant-owned row carries the tenant ID; foreign keys include tenant identity. RLS uses the verified membership, own employee link and frozen organization scope. Historical leave-request ledger rows remain readable by the appropriate historical scope; an approver outside the employee's current scope does not receive the current balance in request context. Only configuration managers with tenant scope can publish organization-wide rules/routes. New migrations declare permissions without granting them to existing users.

API business routes remain under `/api/v1/tenant/{tenantId}`. See `TimeController`, `RegularizationController`, `LeaveController`, `OvertimeController`, `TimeReportController` and `WorkflowController` for exact contracts; OpenAPI is available in the local authenticated development app. Lists and mutations are bounded; exports fail rather than silently truncate above 5,000 rows. CSV quoting/formula protection is shared with the existing employee export. Runtime PostgreSQL connections disable JIT and default to a 30-second statement timeout, configurable through `DB_STATEMENT_TIMEOUT_MS`.

Typed DTOs and explicitly projected JDBC map responses share an ISO date/time JSON contract. `ApiValues` normalizes SQL date/time values before returning those maps so enrollment, workflow and ledger screens receive date strings rather than epoch numbers.

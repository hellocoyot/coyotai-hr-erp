# Work from home (draft)

> **Status: draft for the owner to check (2026-12-26). Nothing is built.** Work from home is not in the requirements file or PLAN.md, so it has no step number yet. It is built only after the owner answers the questions, says yes to building it, and it is added to PLAN.md. The owner planned to decide after the client meeting (STATUS.md item 36).

**Who:** HR sets the rules; employees ask; managers approve; HR sees who works from home.

**In one sentence:** a person can work from home on some days, on fixed weekdays or always, and those days count as worked days with a "Work from home" mark.

## The three types

| Type | Example | Who sets it | Request needed? | Limit applies? |
|---|---|---|---|---|
| **1. Sometimes** | Office staff who need a day at home | The person asks | Yes, each time | Yes |
| **2. Fixed days** | Home every Monday and Tuesday | HR, on the employee's Job tab | No | No |
| **3. Always** | Remote staff | HR, on the employee's Job tab | No | No |

Everyone is type 1 or office only, unless HR sets type 2 or 3. HR sets those from a date, and the history is kept.

## What already exists and is reused
- The **approval engine**: chains the company can change, messages, reminders, send back, withdraw. Nobody approves their own request.
- **Attendance calculation**, late marks, overtime approval, corrections and the month lock.
- **Personal time settings** on the Job tab, each from a date: own weekly offs, and "Does not need to punch" (Present on every working day, no late marks, no overtime).
- **Leave policies** choose people by branch, employment type, category and grade. The same way of choosing is used here.
- The **"Exempt from the location check"** list stays for field staff. It has no dates and gives no mark, so it is not used for work from home.

## Settings (Setup → Work from home)
Each company chooses its own. A change counts from a date (empty = today). Earlier days do not change, and locked months never change.

| Setting | Choices | Suggested value |
|---|---|---|
| Work from home | On / off | **Off** |
| Who may ask (type 1) | Everyone, or by branch, employment type, category, grade | **Everyone** |
| Most days in a week | A number, or no limit | **2** |
| Most days in a month | A number, or no limit | **8** |
| Half days | Yes / no | **Yes** |
| Ask at least this many days before | 0 or more | **1** |
| Ask for past days | No, or up to a number of days | **No** |
| Approval needed | Yes / no | **Yes**, the reporting manager |
| Punching at home | Needed / not needed | **Needed** |
| Overtime on days a person asked for (type 1) | Counts / does not count | **Does not count** |
| Overtime on fixed days and for "always" (types 2 and 3) | Counts / does not count | **Counts**, with the usual approval |

- **Different groups:** a company can have several sets of rules, tried from top to bottom, as with leave policies. A person gets the first set that fits. Someone who fits none cannot ask.
- **An extra HR approval step** is added in Setup → Approvals, as for other requests.

## How it works

### A. Asking for a day (type 1)
- **Me → Work from home → Ask:** one date or a range, full day or half day (first or second half), and a reason (10 to 500 characters).
- The form shows the days left this week and this month.
- Weekly offs and holidays inside a range are skipped and use no limit.
- Refused: a day with another open or approved request, a day in a locked month, a day before joining or after leaving, and a day over the limit.
- Status: waiting, sent back, approved, rejected, withdrawn, cancelled.
- **Until it is approved, the office rules apply to that day.**

### B. Limits
- Waiting and approved days count. Rejected, withdrawn and cancelled days do not.
- A half day counts as 0.5.
- A range over two weeks or two months counts in each one separately.

### C. Punching on a day at home
- The branch's location check, office network list and "phones only" rule are skipped **for that day only**. For type 3 this is every day.
- The day is the shift's day. A night shift that starts on a day at home stays at home until its punch-out after midnight.
- On a half day at home the checks are skipped for the whole day, because the person travels in between.
- A location is not asked for or kept on a day at home.

### D. Attendance
- The result is worked out as on any other day: Present, Half day, Absent, Late, Left early, Missing punch. The mark **Work from home** (or **Work from home, half day**) is added beside it.
- A half day at home is **not** a half day of work. Hours at home and in the office are added together.
- Punching needed and no punch: Absent, as in the office.
- Punching not needed: Present without late marks or overtime.
- It is not leave. No balance is used and the day counts as worked for payroll.
- Overtime that does not count is still shown, marked "not counted".
- Weekly offs, holidays and approved leave come first: such a day gets no mark. Work on a day off keeps its own approval.

### D2. Leave and work from home on the same day
**Owner's rule (2026-12-26):** a person cannot have approved leave and approved work from home for the same time. Half a day of leave and half a day at home are allowed when they are different halves.

| Leave | Work from home | Allowed? |
|---|---|---|
| Full day | Full or half day | No |
| First half | First half | No |
| First half | Second half | Yes |
| Second half | First half | Yes |
| Half day | Full day | No; only the other half can be at home |

How the rule is kept (Claude's suggestion, question 21):
- **Asking for work from home over leave** that is approved or waiting is refused, and the form says why.
- **Asking for leave on a day at home** is allowed, because people fall ill. When the leave is approved, work from home is cancelled for that time only and given back to the limit. With half a day of leave, the other half stays at home.
- **Fixed days and always:** the leave takes that time; the setting itself does not change.
- The check is made when asking **and again when approving**, so two requests approved at the same moment cannot both pass.
- On a day with half leave and half at home, the person only has to work the home half.

### E. Coming to the office instead, or cancelling
- The person taps **I am at the office today**. The mark goes away and the office checks apply. This works for all three types, for that one day.
- An approved day can be cancelled by the person until the day starts, and by HR with a reason until the month is locked.

### F. Fixed days and always (types 2 and 3)
- Employee → Job tab → **Work from home**: No, Fixed days (tick the weekdays) or Always, with a start date and an optional end date.
- HR may set this for someone who fits no set of rules.
- A person with fixed days may ask for other days too, within the limit. The fixed days do not use up the limit.
- **Branch:** every person still belongs to a branch, which gives the time zone and the holidays. Someone far from every office gets a branch of their own kind, for example "Remote – Kerala". Weekly offs can also be set for one person.
- A move to another branch does not end the setting. HR ends it with a date.

### G. Screens (phone first)
- **Me → Work from home:** my days, days left, ask, cancel.
- **Me → Punch in and out:** "You are working from home today" and the button "I am at the office today".
- **Me → My attendance** and **People → Attendance:** the mark, and a filter for HR and managers.
- **Approvals** and **My requests:** already there; they show this new kind.
- **Employee → Job tab:** the setting for types 2 and 3.
- **Setup → Work from home:** the settings above.
- When work from home is off, none of this is shown. Old marks stay visible.

### H. Messages
Through the shared engine: request received, approved, rejected, sent back, cancelled by HR, reminder to the approver.

### I. Reports
- The Attendance report gets a "Work from home" column (full, half or empty) and a filter.
- The month totals get a column with the number of days at home.

### J. Permissions
No new permission is planned.
- Asking for yourself: everyone with an employee record. Approving: the approval chain.
- Settings: `attendance.setup`. Types 2 and 3 for a person: `attendance.assign`. Seeing days: `attendance.view`. Cancelling for someone: `attendance.manage`.
- The own-record rule (1.13) holds: HR cannot set types 2 or 3 for themself.

## Not included
Tracking the location at home, screenshots, activity or mouse tracking, a home-office allowance, and work from another country. None is in the requirements, and the tracking ones raise privacy questions.

## Data
- New tables, each with `tenant_id`, forced row security and isolation tests: rule sets and who they are for (with dates), requests and their days, the personal setting (with dates), and single days changed to the office.
- The day result keeps the mark, so later changes to the rules do not alter it.
- Every change is written to the audit log.

## Edge cases to test
- Limits: the last allowed day and the one after; half days; a range over a week end and over a month end; the limit lowered while requests are waiting.
- Waiting on the morning of the day: office checks apply. Approved during the day: home rules from then on.
- Leave and work from home: every row of the table in D2, for all three types; leave approved for a day already at home; both approved at the same moment; the leave cancelled afterwards (work from home does not come back by itself).
- A holiday added on an approved day: no mark, and the day is given back.
- Night shift from a day at home into an office day, and the other way round.
- "I am at the office today" after punching in from home.
- The setting switched off with approved days ahead; type 3 ended in the middle of a month.
- Settings changed from a past date: open months are recalculated, locked months are refused.
- No manager, or a person without a sign-in.
- Another company cannot read or change anything.

## Questions for you
Each has my suggestion. "Go with your suggestions" is enough.

1. **Three types** as in the table at the top? *Suggest: yes.*
2. **Rules per group.** Several sets of rules, as with leave policies, or one set for the whole company? *Suggest: several; a small company just uses one.*
3. **Per company or per legal company?** *Suggest: per legal company, like leave policies.*
4. **Limits** of 2 days a week and 8 a month to start with, and no limit for types 2 and 3? *Suggest: yes.*
5. **The week** for the limit: Monday to Sunday for everyone? *Suggest: yes.*
6. **At the limit:** refuse the request, or let the manager allow more? *Suggest: refuse. HR can use fixed days for a special case.*
7. **Half days** allowed? *Suggest: yes.*
8. **Asking late.** One day before, no past days? *Suggest: yes. Each company can allow the same day or past days.*
9. **Who approves?** *Suggest: the reporting manager only; a company can add HR.*
10. **Punching at home** needed, for all three types? *Suggest: yes. ("Does not need to punch" is removed in step 2.6c, owner 2026-12-29.)*
11. **Checks skipped at home:** location, office network and "phones only", all three? *Suggest: yes, otherwise some people cannot punch at home.*
12. **Location at home:** not asked for and not kept? *Suggest: yes, for privacy.*
13. **Overtime on days asked for** does not count? *Suggest: yes, a company can change it.*
14. **Overtime for fixed days and always** counts, with approval? *Suggest: yes, because it is their normal place of work.*
15. **Coming to the office:** the person says so with one tap, without approval? *Suggest: yes.*
16. **Cancelling:** the person until the day starts, HR until the month is locked? *Suggest: yes.*
17. **HR entering a day for someone** without a sign-in, or who forgot? *Suggest: yes, with a reason and without approval.*
18. **Waiting requests at the month lock.** *Suggest: the lock is refused and lists them, as with corrections.*
19. **Switching it off** with approved days ahead: keep those days or cancel them? *Suggest: cancel them from the date it ends, and tell the people.*
20. **When to build it?** *Suggest: after step 2.6 (leave in daily use), because leave and work from home must not clash on the same day.*
21. **Leave and work from home on the same day.** Your rule is in D2. Is the way it is kept right: work from home over leave is refused, and approved leave cancels work from home for that time? *Suggest: yes.*

## To ask the pilot clients (item 36)
- Do you allow work from home? For whom, and how many days?
- Do some people always work from home? In which states do they live? (This may matter for state taxes in payroll, Phase 3; to be checked with a payroll adviser.)
- Must people punch at home? Does overtime at home count?
- Do you use an office network list for computer punches?

## Done when
Questions answered and recorded here · added to PLAN.md · all three types work with known-answer tests · limits and month lock enforced · isolation tests · permissions and own-record rule · audit entries · all text translatable · works at phone width · STATUS.md updated.

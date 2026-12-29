# Working time, leave and holidays: the plan for every company

> **Changed on 2026-12-29 by [step 2.6c](2.6c-planned-extra-work.md):** from 30 December 2026, overtime, extra shifts and work on days off count only when they were asked for before the work and accepted. What this document says about automatic overtime, late minutes made up first, extra shifts added after the work and "Does not need to punch" holds only for earlier days.

Written 2026-12-25 at the owner's request. **The owner accepted it the same day. Section 7 shows what is built.**
It covers six Setup screens, because together they decide a person's day and later their pay: **Shifts · Attendance rules · Punching rules · Holidays · Leave types · Leave policies** (and the weekly offs on **Branches**).

How it was checked: the specs 2.1 to 2.5, all past decisions, the program itself, 60 real-life situations put through the app's own day calculator, and 7 more through the whole app in a temporary test (removed afterwards). Leave requests, balances and payroll are not built yet, so those parts were checked on paper only.

## 1. How the app decides one day (in this order)

1. **Which branch** is the person in on that day? The branch gives the clock, the weekly offs and the holidays.
2. **Is it a day off?** A whole weekly off comes first, then a public holiday, then a half weekly off. Otherwise it is a working day.
3. **Which shift?** The person's own shift; if none, the branch's default shift; if none, "No shift".
4. **Which punches belong to the day?** First in to last out. Night work belongs to the day it starts.
5. **How many hours?** First in to last out, minus the unpaid break.
6. **Result:** Present, Half day, Absent, Weekly off, Holiday, Missing punch or No shift. Late, Left early and Overtime are marks beside it.
7. **Work on a day off** is recorded with its hours. The leave policy can turn it into a compensatory off (comp off).
8. **Month lock:** HR locks the month, then payroll (Phase 3) will use it.

Every setting counts from a date, so old days never change by themselves.

## 2. What every company sets up, in this order

| Step | Screen | What to set | If forgotten today |
|---|---|---|---|
| 1 | Branches | Time zone and weekly offs of each branch | Sundays count as working days, so people show Absent |
| 2 | Shifts | Start, end, break, full-day and half-day hours, grace | No shift to choose |
| 3 | Shifts, default of each branch | The shift most people there work | Days show "No shift" and nobody is told |
| 4 | Employee, Job tab | A person's own shift, when different | They follow the branch's default |
| 5 | Holidays | A calendar for **this year and next year**, followed by every branch | On 1 January all holidays become working days, so people show Absent |
| 6 | Attendance rules | Overtime, approval, alerts | Starting values: 30 minutes, 4 hours a day, manager approves, rate 1.5 |
| 7 | Punching rules | GPS, computers, office network, people without the GPS check | Anyone can punch from anywhere |
| 8 | Employee, Job and Access tabs | "Reports to" and a sign-in for everyone | Requests go to the Company admins; without a sign-in overtime waits for ever |
| 9 | Leave types, Leave policies | A policy that fits everyone, and whether it gives comp off | People only have Loss of pay; work on days off earns nothing |
| 10 | Attendance | Watch one full week, fix, then lock the month at its end | Mistakes reach payroll |

## 3. Settings for each kind of company

| Company | Shift | Break | Full / half day | Weekly off | Fits today? |
|---|---|---|---|---|---|
| **Office** | 09:00–18:00 | 60 min | 8 / 4 h | Sunday, or Saturday and Sunday, or 2nd and 4th Saturday | ✅ Yes |
| **Shop, clinic** | 10:00–19:00 | 60 min | 8 / 4 h | One day for the whole branch | ✅ One day for the branch, or each person's own (G1 built 2026-12-25) |
| **Restaurant with two sittings** (11–15 and 19–23) | 11:00–23:00 | 240 min | 8 / 4 h | One day for the whole branch | ⚠️ Yes for hours; work past midnight breaks (fault F1) |
| **Factory, three shifts** | 06:00–14:00, 14:00–22:00, 22:00–06:00 | 30 min | 7.5 / 3.75 h | One day for the whole branch | ⚠️ HR changes shifts by hand (up to 200 people at once); faults F1 and F2 |
| **Security, 12 hours**, 8 normal and the rest overtime | 08:00–16:30 and 20:00–04:30 | 30 min | 8 / 4 h | Different for each guard | ✅ Overtime works (3 h 30 min); own weekly offs since 2026-12-25. ⚠️ A shift set as 08:00–20:00 gives **no** overtime |
| **Hospital** | Day, evening and night shifts as in a factory | 30 min | 7.5 / 3.75 h | Different for each nurse | ⚠️ G1, F1 and F2 are built (2026-12-25); 24-hour duty is still open (G5) |
| **IT, flexible hours** | Flexible, 07:00–22:00 | 60 min | 8 / 4 h | Saturday and Sunday | ✅ Yes, until someone works past midnight (F1) |
| **Field and sales staff** | Any, without the GPS check | 60 min | 8 / 4 h | As the branch | ✅ Yes, if they punch on their phone |
| **Directors and others who never punch** | – | – | – | – | ✅ Present on working days (G2 built 2026-12-25) |
| **Outside India** | As above, with the branch's own time zone | | | For example Saturday and Sunday | ⚠️ Attendance yes. Weekly overtime (USA) and night rates (UAE) no. Clock changes: item 50 |

The numbers are examples. Each client gives its own.

**Choose the full-day hours with care.** They decide who loses half a day. With 09:00–18:00 and a 1-hour break the shift gives exactly 8 hours. When the full day is also set to 8 hours, someone who is **11 minutes** late (grace 10) gets a **Half day**. When it is set to 7 hours, the same person is **Present, with a Late mark**, and only more than 1 hour late becomes a Half day. So ask every client: "From how many minutes late does a person lose half a day?" and set the full-day hours from the answer.

## 4. Every situation: what happens today, and the plan

✅ correct · ⚠️ works, but a rule needs your decision · ❌ wrong result

### Ordinary days (shift 09:00–18:00, 1-hour break, full day 8 h, grace 10 minutes)

| Situation | Today | Plan |
|---|---|---|
| In 09:00, out 18:00 | ✅ Present, 8 h | Keep |
| Late or early within the grace | ✅ Present | Keep |
| In 10:00, out 19:00 (late, then makes up the hour) | ⚠️ Present, Late 60 min **and 1 h overtime** for only 8 hours of work | Q1 |
| In 13:00, out 20:00 | ⚠️ Half day **and 2 h overtime** | Q1 |
| In 09:11, out 18:00 (just past the grace), full day set to 8 h | ⚠️ **Half day**, Late 11 min | Q7: set lower full-day hours |
| The same, full day set to 7 h | ✅ Present, Late 11 min | Keep |
| In 19:00, out 21:00 (comes only after the shift) | ⚠️ **Absent and 2 h overtime** | Q1 |
| Works 3 h 50 min / 4 h | ✅ Absent / Half day (the half-day limit has no grace) | Keep |
| Part-time shift 09:00–13:00, full day 4 h | ✅ Present; 2 h more is overtime | Keep |
| Shorter hours for some weeks (for example Ramadan) | ✅ Change the shift hours from one date, and back from another | Keep |
| Pressed In instead of Out, or In, Out, In again and no Out | ✅ Missing punch, then a correction | Keep |
| Pressed Out twice | ✅ The last one counts | Keep |
| In 07:00, out 18:00 (early arrival) | ✅ 10 h shown, no overtime | Keep |
| Out 18:29 / 18:30 | ✅ No overtime / 30 min overtime | Keep |
| Works until 23:59 | ✅ Present; overtime stops at 4 h | Keep; the company can raise the limit |
| Works until 01:00 | ❌ Missing punch | F1 |
| Goes out for 3 hours in the middle | ✅ Counted as work (your rule: first in to last out) | Keep |
| Forgot a punch | ✅ Missing punch, corrected before the lock | Keep |
| No punch at all | ✅ Absent | Leave replaces it in step 2.6 |
| Late too often | ✅ Nothing automatic (your rule) | Keep |

### Evening and night

| Situation | Today | Plan |
|---|---|---|
| Night 22:00–06:00, or 12 hours 20:00–08:00 | ✅ Counted on the day it starts | Keep |
| Night, out late, next shift is again a night | ✅ Up to 4 h after the end | Keep |
| Night, out 06:01, morning shift follows | ❌ Missing punch for the whole night | F1 |
| Night, out 05:50, in 05:55 for the morning shift | ❌ Missing punch on both days | F2 |
| Evening 14:00–23:00, out 23:59 | ✅ Present, 59 min overtime | Keep |
| Evening 14:00–23:00, out **00:15** | ❌ Missing punch, all hours lost; a day off after it shows Missing punch too | F1 |
| Shift 00:00–08:00, in at 23:50 | ❌ Missing punch, day after day | F2 |
| Flexible hours, out 00:30 | ❌ Missing punch | F1 |
| HR enters the night shift **after** the night was worked | ❌ Both days Missing punch, also after "Calculate again" | F6 |
| Works a day off from 18:00 to 01:00 | ❌ Missing punch on the day off | F1 |
| Two shifts, same day | ⚠️ Overtime, at most the daily limit (4 h at the start) | R1, R4 |
| Day or evening shift, then the whole night; or a night, then the morning shift | ❌ Missing punch, 0 hours | R4 |
| 24-hour duty | ❌ A shift with the same start and end cannot be saved; Missing punch, 0 hours | R2, R4 |
| Clocks change that night | ⚠️ Clock time counted, not real hours | Item 50 |

### Weekly offs and holidays

| Situation | Today | Plan |
|---|---|---|
| Not working on them | ✅ Weekly off / Holiday | Keep |
| Holiday on a weekly off | ✅ Weekly off, counted once | Keep |
| Works the full day | ✅ Hours recorded. **1 comp off once the manager has approved the work** (days from 2026-12-25), when the policy gives it; nothing otherwise | Q2 |
| Works 4 hours | ✅ Half a comp off, the same way | Q2 |
| Works 09:00–22:00 (12 h) | ⚠️ 1 comp off after approval; the extra 4 h earn nothing (decided with payroll) | Q2 |
| Night shift that **starts** on a holiday | ✅ Work on a holiday, all hours | Keep |
| Night shift that ends on a holiday morning | ✅ An ordinary night; the holiday itself stays free | Keep |
| Half Saturday, works the half | ✅ Present | Keep |
| Half Saturday, stays until 18:00 or later | ⚠️ Present; the extra hours earn nothing | Q3 |
| Different weekly offs for people in one branch | ✅ Each person can have their own, from a date (built 2026-12-25) | G1 |
| Optional holiday | ❌ Absent, because picking is not built yet | Step 2.6 |
| No calendar for the new year | ❌ Holidays become working days, no warning | F4 |

### People and changes

| Situation | Today | Plan |
|---|---|---|
| Joins in the middle of a month | ✅ Days before joining stay empty | Keep |
| Leaves, also when HR enters it late | ✅ Days after the last day go away | Keep |
| Leaves and comes back later | ✅ The days between stay empty | Keep |
| Moves to another branch | ✅ Each day follows that day's branch, weekly off and shift | Keep |
| Shift hours, weekly offs or a holiday changed for past days | ✅ Calculated again; locked months stay | Keep |
| No shift given | ❌ "No shift", even with 9 h of work; not in the totals, and the month can still be locked | F3 |
| Overtime approved, then a punch is corrected | ✅ The manager is asked again | Keep |
| Works one day at another branch that checks GPS | ⚠️ Cannot punch there, because the place of the person's own branch is checked | Correction request, or no GPS check for that person |
| No phone, no internet or no sign-in | ✅ HR adds the punches; overtime then waits for ever without a sign-in | F5 |
| Client visit, duty outside | ✅ "Do not count this day against me", approved by the manager, one day at a time | Keep |
| Work from home | ✅ No GPS check for that person (your decision) | Item 36 |
| Office closed suddenly (strike, flood) | ✅ Add a holiday. A calendar shared by several branches changes all of them, so give that branch its own | Keep |
| Office closes at noon on a festival | ⚠️ Holidays are whole days only; HR corrects each person | Ask clients |
| Absent on Saturday and Monday: is Sunday still paid? | Not decided | Payroll (Phase 3) |
| Mistake found after the lock | ✅ A Company admin opens the month, with a reason. After salaries are paid it becomes a payroll correction | Phase 3 |

### Leave

| Situation | Today | Plan |
|---|---|---|
| Any approved leave | ❌ The day shows Absent; asking for leave is not built yet | Step 2.6 |
| Half-day leave and half a day of work | Not built | 2.6: together a full day, no Late mark for the leave half |
| Weekly off or holiday inside a leave | The choice is stored per leave type | 2.6 uses it |
| Punching on a leave day | Not built | 2.6: show it to HR; leave and work must not both count |
| A holiday is added inside a leave already approved | Not built | 2.6: give the day back when the type does not count holidays |
| Comp off earned, then the punch is cancelled | Not built | 2.6: the day earned goes away too; when already used, HR is told |
| Leave still waiting at month end | Not built | 2.6: the month cannot be locked, as with corrections |
| Alerts during leave | Not built | 2.6: no "you have not punched in" message |

## 5. What must be fixed or added

### Faults (all six fixed on 2026-12-25; the tables in section 4 show how it was before the plan was built)
- **F1. Punch-out after midnight or after a night shift.** One rule for all: a punch-out closes the shift the person is still in. After a night shift: up to 4 hours after its end (already your rule), also when another shift follows. After a day, evening or flexible shift: until 05:00 the next morning, or the start of the next shift if that is sooner. Later than that it stays Missing punch and HR checks.
- **F2. Punch-in just before the next shift.** After someone has finished a shift, a punch-in up to 2 hours before their next shift starts belongs to that next shift, also just before midnight.
- **F3. Days with "No shift" are hidden.** They are missing from the month totals and the Excel file, and do not stop the month lock. Show them, and do not lock until they are solved.
- **F4. No warning for missing set-up.** Show HR a short list: branches without weekly offs, default shift, or a holiday calendar for this year (and next year from 1 November), and people with no manager or no leave policy.
- **F5. Overtime of people without a sign-in** can never be approved. Let HR approve it on the Attendance page.
- **F6. A shift entered after it was worked.** Saved punches keep the day they were given, so a night entered late stays broken. When a shift changes for past days, work out again which day each punch belongs to (locked months stay as they are). This changes the 2026-12-24 decision that saved punches are not moved.

### Gaps (not possible today; none is spelled out in your requirements document, so each needs your yes)
- **G1. A person's own weekly off** (shops, hospitals, security, restaurants). Suggest: yes, before the first client of this kind. The person's own days from a date; otherwise the branch's.
- **G2. People who do not need to punch** (directors, owners). Suggest: yes. A tick on the employee, from a date: working days count as Present unless on leave.
- **G3. A monthly shift plan** (roster: who works which shift on which day). Suggest: only when a client needs it. You said "not now" on 2026-12-20.
- **G4. Overtime rules of other countries** (weekly limit, night rate, rest-day rate). Suggest: with the first client in that country.
- **G5. 24-hour duty and double shifts.** Suggest: after the clients answer item 39. ✅ Built 2026-12-25 as rules R2 and R4 of section 9; how clients pay it is still to ask.

## 6. Questions for the owner
**Answered 2026-12-25: the owner accepted every suggestion, the six faults first.** Q4 (rate 2.0 in India) still waits for a labour-law consultant.

- **Q1. Overtime when the person came late.** Should overtime count only after the shift's normal hours (start to end, minus the break) have been worked that day? *Suggest: yes.* In 10:00, out 19:00 gives no overtime; in 10:00, out 20:00 gives 1 hour; coming only after the shift gives none.
- **Q2. Work on a weekly off or holiday.** You removed the approval on 2026-12-24; now you ask about it again. *Suggest: bring back one company setting, "Work on a day off must be approved by the manager", switched on. Until approved, it earns nothing. After approval it earns the comp off of the leave policy. Extra pay, and whether a person can get both, is decided with payroll (Phase 3), because state law may ask for both (section 8).*
- **Q3. Half Saturday.** Should work beyond the half day count as overtime? *Suggest: yes, beyond half of the full-day hours, with the same minimum, limit and approval.*
- **Q4. Starting overtime rate in India.** The app starts at 1.5. The sources below say twice the normal wage. *Suggest: start at 2.0 for Indian companies, after a labour-law consultant confirms. A company can still change it.*
- **Q5. F1 to F6:** fix all six? *Suggest: yes.*
- **Q6. G1 and G2:** build both? *Suggest: yes, both before the pilot if a pilot client needs them.*
- **Q7. A few minutes past the grace.** Keep the rule, and let each company choose its full-day hours (section 3)? *Suggest: yes, and add one line on the shift form that says how late a person can come before it becomes a Half day.*

Every change counts from the day it is built; earlier days keep their result.

## 7. Order of work (agreed 2026-12-25)
1. ✅ F1, F2 and F6: which day a punch belongs to. Built 2026-12-25.
2. ✅ F3, F4 and F5: warnings, totals and the lock. Built 2026-12-25.
3. ✅ Q1, Q3 and Q7: overtime, and the line on the shift form. Built 2026-12-25. Two points settled by the owner while building: within the late grace a person counts as on time for overtime too, and on a half Saturday overtime starts after half of the shift's **normal** hours (Q3 said half of the full-day hours).
4. ✅ Q2: approval of work on days off. Built 2026-12-25, see "Work on days off" in [2.3](2.3-daily-attendance.md). Extra pay waits for payroll.
5. ✅ G1 and G2. Built 2026-12-25, see "Set for one person" in [2.3](2.3-daily-attendance.md).
6. Step 2.6, leave in daily use, with the leave table above as its test list.
   Of the rules in section 9, R1 to R4 are all ✅ built (2026-12-25).
7. One trial month with made-up companies: office, shop, factory, hospital, security, flexible. Every day is compared with an answer worked out by hand.
8. Payroll (Phase 3) only after that.

## 8. To confirm with a labour-law consultant or CA
These come from articles, not from the law text. Each state can have its own rules.
- **India, overtime:** twice the ordinary wage for work beyond 8 hours a day or 48 hours a week, with limits that differ from state to state ([India Briefing](https://india-briefing.com/news/complete-guide-to-overtime-regulations-for-private-companies-in-india-38926.html)). The app starts at 1.5, ignores overtime below 30 minutes and has a daily limit, but no limit for a week or for three months. Ask whether each of these is allowed.
- **India, long shifts:** a 12-hour shift set as 08:00–20:00 gives no overtime in the app. Set the normal 8 hours as the shift (section 3).
- **India, work on a weekly off or holiday:** one article says the day off must be given within 3 days ([SalaryBox](https://salarybox.in/blog/working-hours-weekly-off-rules-in-india-under-new-labour-codes-2026/)). The sample policy keeps a comp off for 60 days.
- **Kerala, work on a national or festival holiday:** one page says twice the wage **and** another day off ([Simpliance](https://simpliance.in/nfh_detail/kerala)). Ask before the pay part of Q2 is decided.
- **UAE:** 25% extra for overtime and 50% extra at night ([Zoho](https://www.zoho.com/en-ae/payroll/academy/compliance/working-hours-overtime-and-ramadan-rules-in-uae.html)). **USA:** 1.5 times beyond 40 hours a week ([Deel](https://www.deel.com/blog/global-overtime-laws-by-country/)).

## 9. Real hours, long duty, excused lateness and extra shifts (written 2026-12-25; **all four are built**)
R1 to R3 are the owner's recommendations. R4 and the points marked *(Claude)* were suggested by Claude; the owner asked to write all of it into this plan. All four are extras that the requirements document does not spell out. Like every rule here, each counts from a date, and earlier days and locked months do not change.

**How it was before:** checked in the program on 2026-12-25. A person has one shift a day and nobody can mark a second one. The hours of a finished day are first in to last out, minus the break, and are saved in full. Only the overtime is cut at the company's daily limit, and nobody is told how much was cut. When a duty runs past the time the app can follow, the day shows Missing punch with 0 hours; the punches themselves are kept.

### R1. All actual hours are recorded, apart from approval and payment limits ✅ Built 2026-12-25
- The hours worked are always the real ones. An approval, a rejection or a limit never changes them.
- *(Claude)* The day, the approval request and the reports show the overtime worked, the limit, and what is over it. Example: shift 06:00–14:00, out 22:00: "Overtime 8 h, limit 4 h, 4 h over the limit".
- *(Claude)* A day with two separate shifts counts each one from its own in to its own out. Example: 06:00–14:00, home, then 18:00–22:00: the 4 hours at home are not work. For one shift, "first in to last out" stays as the owner decided.

### R2. Duty may cross dates, but 24 hours of work is never assumed to be allowed ✅ Built 2026-12-25
- A long duty is recorded as it happened, on the day it starts, also past midnight.
- *(Claude)* A company sets after how many hours without a break between duties HR gets a **warning** (for example 12). It is a warning only: it never hides, cuts or refuses hours.
- The app never says that a long duty is legal. What each country and state allows, and the rest needed between duties, must be confirmed with a labour-law consultant.

### R3. Two choices when lateness or leaving early is excused (answers item 52) ✅ Built 2026-12-25
- **Excuse the late mark only.** The mark goes away; hours, status and overtime stay as they are.
- **Excuse the late mark and give credit for the missed time.** The late minutes also count towards the full day and are not taken off the overtime.
- *(Claude)* The real hours stay as they are and the credit is shown beside them: "Worked 9 h, credit 1 h". The credit is never more than the late minutes.

Known answers (shift 09:00–18:00, 1-hour break, full day 8 h, grace 10 minutes, in at 10:00):

| Out | Real hours | Late mark only | With credit |
|---|---|---|---|
| 18:00 | 7 h | Half day | Present |
| 19:00 | 8 h | Present, no overtime | Present, 1 h overtime |
| 20:00 | 9 h | Present, 1 h overtime | Present, 2 h overtime |

### R4. Extra shifts (double shifts), for every company ✅ Built 2026-12-25
1. The manager or HR adds an **extra shift** for one person on one day, before or after the work.
2. The app then joins the punches to the right shift, also past midnight (evening then night, night then morning, 24-hour duty).
3. A company setting says how it counts: **as overtime** (the starting choice) or **as a second shift** with its own pay.
4. It counts for pay only after approval. The hours are recorded in any case (R1).
5. Companies without double shifts change nothing. This is not a monthly shift plan (G3 stays "only when a client needs it").

**As built (R1, R2, R4).** Settings on Setup → Attendance rules, each company its own, counting from a date (nothing before 2026-12-25):

| Setting | Choices | Starts as |
|---|---|---|
| People can be given extra shifts | on, off | off |
| An extra shift counts as | overtime (its hours), or a second shift (one whole or half shift) | overtime |
| The daily overtime limit also holds for extra shifts | on, off (only when it counts as overtime) | off |
| Warn about duty longer than | 4 to 48 hours, or empty for never | 12 hours |

Known answers (morning 06:00–14:00, evening 14:00–22:00, night 22:00–06:00, no break, limit 4 h; extra shifts count as overtime unless the row says otherwise):

| Own shift | Extra shift | Punches | Result |
|---|---|---|---|
| Morning | none | 06:00–22:00 | Present 16 h, overtime 4 h, 4 h over the limit, long duty 16 h |
| Evening | night | 14:00–06:00 without punching in between | Present 8 h + extra 8 h overtime, long duty 16 h |
| Evening | night, second shift | the same | Present 8 h + 1 extra shift |
| Night | morning of the next day | 22:00–14:00 | Night: Present 8 h. Next day: extra 8 h |
| Morning | evening and night | 06:00 to 14:00 the next day | Present 8 h + 8 h + 8 h; the next day Present 8 h; long duty 32 h |
| Morning | night | 06:00–14:00, home, 22:00–06:00 | Present 8 h + extra 8 h, no long duty |
| Evening | morning and night, nobody came for them | 13:30–22:10 | Present 8 h 40 min, both extra shifts "Not worked", nothing to approve |
| Weekly off | night | 21:30–06:00 | Weekly off + extra 8 h overtime, no comp off for the same hours |

Details, *(Claude)*; tell Claude if one should be different:
- An extra shift belongs to the date it starts on. Someone who stays in without punching changes shift when the first one ends. A punch-in up to 2 hours before the extra shift is for the extra shift.
- HR with the right to give people a shift, or the direct manager, adds and removes it, from 2026-12-25 up to a year ahead: at most 2 a day, fixed hours only, at most 2 hours of overlap (for handing over), never in a locked month.
- Approval is always asked, once the day is over (approval type "Extra shift", first the reporting manager). HR decides for people without a sign-in. When the hours change later, it is asked again. Waiting approvals and missing punches of extra shifts hold up the month lock.
- An extra shift worked for less than the shortest overtime does not count. Coming early for it is recorded, but is no overtime.
- Work on a day off outside the extra shift is still work on a day off, with its own approval.
- Someone who does not need to punch gets the extra shift as planned, after approval.
- A pause of 2 hours or more ends a duty. The long duty stands on the day the duty began.
- Extra shifts cannot be switched off from a date on which some still stand.

### Decided, and still open
- **R3** is answered (owner, 2026-12-25): whoever approves picks one of the two, and leaving early has the same two choices. As built: see [2.4](2.4-attendance-corrections.md).
- **R4: overtime limit** is answered: each company chooses, starting with no (owner, 2026-12-25).
- **Still open, for payroll:** at which rate a second shift is paid, and how a hospital, a factory and a security company pay double shifts (item 39). Nothing is paid from attendance yet.

### Order
R3 first, then R1, R4 and R2 (owner: "build all three", 2026-12-25). Step 2.6 is next.

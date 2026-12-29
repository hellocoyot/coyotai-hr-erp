package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.application.WorkCalendar.Kind;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftRules;
import ai.coyot.hr.attendance.application.WorkCalendar.WorkDay;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The attendance rules for one person on one day, as plain arithmetic with no database. Times are on the branch's
 * clock. See docs/specs/2.3-daily-attendance.md.
 *
 * <p>Worked time = first IN to last OUT, minus the shift's break. On every day the break only comes out of the time beyond the half-day
 * hours, so staying longer never counts for less. A working day is Present at the full-day hours, Half
 * day at the half-day hours, otherwise Absent (before the day is closed: in progress). Weekly offs and holidays keep their status and only note that the
 * person worked. Punches that do
 * not pair up are a missing punch once the day is closed (before that: in progress).
 * Coming late or leaving early within the grace does not cost the full day; the worked time stays the real one.
 * Late and early marks exist only for fixed shifts on ordinary working days. Overtime starts once the shift's normal
 * hours have been worked, on a half-day weekly off once half of them have. From {@link #PLANNED_WORK_FROM} on there is no
 * overtime here: only extra work that was asked for and accepted counts, see {@link #extra}.
 */
final class DayCalculator {

    enum Status { PRESENT, HALF_DAY, ABSENT, WEEKLY_OFF, HOLIDAY, MISSING_PUNCH, NO_SHIFT, NOT_EMPLOYED, IN_PROGRESS,
        ON_LEAVE, UNPAID_LEAVE }

    /** A punch on the branch's clock. */
    record Entry(boolean in, LocalDateTime at) {
    }

    /** Company overtime rule: nothing below {@code minMinutes} counts, and at most {@code dailyLimitMinutes} a day. */
    record OvertimeRule(int minMinutes, int dailyLimitMinutes) {
    }

    /** {@code overLimitMinutes}: overtime worked beyond the daily limit, shown but not counted. */
    record Result(Status status, int workedMinutes, int lateMinutes, int earlyMinutes, int overtimeMinutes,
            boolean workedOnOffDay, LocalDateTime firstIn, LocalDateTime lastOut, int creditMinutes, int overLimitMinutes) {

        Result(Status status, int workedMinutes, int lateMinutes, int earlyMinutes, int overtimeMinutes, boolean workedOnOffDay,
                LocalDateTime firstIn, LocalDateTime lastOut) {
            this(status, workedMinutes, lateMinutes, earlyMinutes, overtimeMinutes, workedOnOffDay, firstIn, lastOut, 0, 0);
        }
    }

    /**
     * From this day on, overtime counts only after the shift's normal hours: minutes late past the grace are made up
     * first, and a half-day weekly off can have overtime too (owner's decisions, 2026-12-25). Earlier days keep the old
     * rule, also when calculated again: every minute after the shift's end, and none on a half-day weekly off.
     */
    static final LocalDate OVERTIME_AFTER_NORMAL_HOURS = LocalDate.of(2026, 12, 25);

    /**
     * From this day on, minutes late or early within the shift's grace do not cost the full day (owner's decision,
     * 2026-12-25). Earlier days keep the old rule, also when calculated again.
     */
    static final LocalDate GRACE_KEEPS_FULL_DAY = LocalDate.of(2026, 12, 25);

    /**
     * From this day on, extra work of any kind counts only when it was asked for before and accepted (owner's decision,
     * 2026-12-29). Earlier days keep the old rule, also when calculated again: overtime and work on a day off are found
     * from the punches.
     */
    static final LocalDate PLANNED_WORK_FROM = LocalDate.of(2026, 12, 30);

    private DayCalculator() {
    }

    /**
     * @param entries the day's punches (not cancelled), in any order
     * @param employed whether the person was employed on this date
     * @param closed whether the day is over (the person can no longer punch for it)
     */
    static Result calculate(WorkDay day, boolean employed, List<Entry> entries, boolean closed, OvertimeRule overtime) {
        return calculate(day, employed, entries, closed, overtime, false);
    }

    /**
     * @param credit an approver excused the late arrival or the early leaving with credit for the missed time: the part of
     *     the shift that was missed counts towards the full day, and is not taken off the overtime. The worked time stays
     *     the real one; the credit is a number of its own.
     */
    static Result calculate(WorkDay day, boolean employed, List<Entry> entries, boolean closed, OvertimeRule overtime,
            boolean credit) {
        if (!employed) {
            return new Result(Status.NOT_EMPLOYED, 0, 0, 0, 0, false, null, null);
        }
        var sorted = entries.stream().sorted(java.util.Comparator.comparing(Entry::at)).toList();
        var shift = day.shift();
        var offDay = day.kind() != Kind.WORKING;
        var offStatus = day.kind() == Kind.WEEKLY_OFF ? Status.WEEKLY_OFF : Status.HOLIDAY;

        var firstIn = sorted.stream().filter(Entry::in).findFirst().map(Entry::at).orElse(null);
        // Punches that do not pair up are a missing punch once the day is over, on a day off too.
        var unfinished = closed ? Status.MISSING_PUNCH : Status.IN_PROGRESS;
        if (sorted.isEmpty()) {
            if (offDay) {
                return new Result(offStatus, 0, 0, 0, 0, false, null, null);
            }
            if (shift == null) {
                return new Result(Status.NO_SHIFT, 0, 0, 0, 0, false, null, null);
            }
            return new Result(closed ? Status.ABSENT : Status.IN_PROGRESS, 0, 0, 0, 0, false, null, null);
        }
        if (firstIn == null) { // only OUT punches
            return new Result(offDay || shift != null ? unfinished : Status.NO_SHIFT, 0, 0, 0, 0, false, null, null);
        }

        var late = lateMinutes(day, shift, firstIn);
        var last = sorted.getLast();
        if (last.in()) { // the day does not end with an OUT
            if (!offDay && shift == null) {
                return new Result(Status.NO_SHIFT, 0, 0, 0, 0, false, firstIn, null);
            }
            return new Result(unfinished, 0, offDay ? 0 : late, 0, 0, false, firstIn, null);
        }
        var lastOut = last.at();
        var gross = (int) Duration.between(firstIn, lastOut).toMinutes();
        var breakMinutes = breakMinutes(shift, gross);
        if (offDay) {
            var off = Math.max(0, gross - breakMinutes);
            return new Result(offStatus, off, 0, 0, 0, off > 0, firstIn, lastOut);
        }
        var worked = Math.max(0, gross - breakMinutes);
        if (shift == null) {
            return new Result(Status.NO_SHIFT, worked, 0, 0, 0, false, firstIn, lastOut);
        }
        var full = shift.fullDayMinutes();
        var half = shift.halfDayMinutes();
        if (day.halfDayOff()) {
            full = full / 2;
            half = half / 2;
        }
        var early = earlyMinutes(day, shift, lastOut);
        var missed = credit ? missed(day, shift, late, early, firstIn, lastOut) : Duration.ZERO;
        var whole = (int) Duration.between(firstIn, lastOut).plus(missed).toMinutes(); // rounded once: punches have seconds
        var credited = whole - breakMinutes(shift, whole);
        var isFull = credited >= full || workedWithGrace(day, shift, firstIn, lastOut, missed) >= full;
        var status = isFull ? Status.PRESENT : credited >= half ? Status.HALF_DAY : Status.ABSENT;
        if (status == Status.ABSENT && !closed) { // the person may still come back, for example after lunch
            return new Result(Status.IN_PROGRESS, worked, late, 0, 0, false, firstIn, lastOut);
        }
        var beyond = overtimeMinutes(day, shift, missed.isPositive(), late, firstIn, lastOut, worked, overtime);
        var counted = Math.min(beyond, overtime.dailyLimitMinutes());
        return new Result(status, worked, late, early, counted, false, firstIn, lastOut, credited - worked, beyond - counted);
    }

    // ----- leave -----

    /**
     * The part of the day that is left to work beside half a day of leave: the shift is cut in the middle, and the
     * hours for a full day, for a half day and the break are halved. So coming for the other half on time is the whole
     * of what is expected. A day without a shift, or with half of it off already, stays as it is.
     */
    static WorkDay besideHalfLeave(WorkDay day, boolean firstHalfOnLeave) {
        var s = day.shift();
        if (s == null || day.kind() != Kind.WORKING || day.halfDayOff()) {
            return day;
        }
        if (s.flexible()) {
            return with(day, day.date(), new ShiftRules(s.id(), s.name(), true, null, null, false, s.breakMinutes() / 2,
                    s.fullDayMinutes() / 2, s.halfDayMinutes() / 2, s.lateGraceMinutes(), s.earlyGraceMinutes()));
        }
        var start = day.date().atTime(s.startTime());
        var end = shiftEnd(day, s);
        var middle = start.plusMinutes(Duration.between(start, end).toMinutes() / 2);
        var from = firstHalfOnLeave ? middle : start;
        var to = firstHalfOnLeave ? end : middle;
        return with(day, from.toLocalDate(), new ShiftRules(s.id(), s.name(), false, from.toLocalTime(), to.toLocalTime(),
                to.toLocalDate().isAfter(from.toLocalDate()), s.breakMinutes() / 2, s.fullDayMinutes() / 2,
                s.halfDayMinutes() / 2, s.lateGraceMinutes(), s.earlyGraceMinutes()));
    }

    private static WorkDay with(WorkDay day, LocalDate date, ShiftRules shift) {
        return new WorkDay(date, day.kind(), day.halfDayOff(), day.holidayName(), day.optionalHolidayName(), day.locationId(),
                day.shiftSource(), shift, day.extras());
    }

    /**
     * The half that was to be worked on a day with half a day of leave, before {@link #adjust}: only its full hours count.
     * Overtime follows the company's usual rule for both halves (owner's decision, 2026-12-26): it starts where the whole
     * shift ends, so the hours covered by the leave are never overtime, and only time punched in counts.
     */
    static Result calculateBesideLeave(WorkDay day, boolean firstHalfOnLeave, boolean employed, List<Entry> entries, boolean closed,
            OvertimeRule rule, boolean credit) {
        var r = calculate(besideHalfLeave(day, firstHalfOnLeave), employed, entries, closed, rule, credit);
        var beyond = day.halfDayOff() ? r.overtimeMinutes() + r.overLimitMinutes() : overtimeBesideLeave(day, r, entries, credit, rule);
        var counted = Math.min(beyond, rule.dailyLimitMinutes());
        return new Result(r.status() == Status.HALF_DAY ? Status.ABSENT : r.status(), r.workedMinutes(), r.lateMinutes(),
                r.earlyMinutes(), counted, r.workedOnOffDay(), r.firstIn(), r.lastOut(), r.creditMinutes(), beyond - counted);
    }

    /** The overtime on a day with half a day of leave, before the daily limit; {@code day} is the whole day, not the half. */
    private static int overtimeBesideLeave(WorkDay day, Result r, List<Entry> entries, boolean credit, OvertimeRule rule) {
        var shift = day.shift();
        var decided = r.status() == Status.PRESENT || r.status() == Status.HALF_DAY || r.status() == Status.ABSENT;
        if (shift == null || r.lastOut() == null || !decided || !day.date().isBefore(PLANNED_WORK_FROM)) {
            return 0;
        }
        int raw;
        if (shift.flexible()) { // no hours of its own, so it begins after the hours of a whole day
            var present = (int) present(entries, null).toMinutes();
            raw = present - breakMinutes(shift, present) - shift.fullDayMinutes();
        } else {
            var makeUp = credit || day.date().isBefore(OVERTIME_AFTER_NORMAL_HOURS) ? 0 : r.lateMinutes();
            raw = (int) present(entries, shiftEnd(day, shift)).toMinutes() - makeUp;
        }
        return raw <= 0 || raw < rule.minMinutes() ? 0 : raw;
    }

    /** The time between each punch-in and the punch-out after it, counted from {@code since}. The time in between is not work. */
    private static Duration present(List<Entry> entries, LocalDateTime since) {
        var total = Duration.ZERO;
        LocalDateTime in = null;
        for (var e : entries.stream().sorted(java.util.Comparator.comparing(Entry::at)).toList()) {
            if (e.in()) {
                in = e.at();
            } else if (in != null) {
                var from = since != null && in.isBefore(since) ? since : in;
                if (e.at().isAfter(from)) {
                    total = total.plus(Duration.between(from, e.at()));
                }
                in = null;
            }
        }
        return total;
    }

    /**
     * The day with half a day of leave, after {@link #adjust}: with the other half worked it is a full day, else the
     * leave makes it a half day.
     */
    static Result withHalfLeave(Result r) {
        var status = switch (r.status()) {
            case ABSENT -> Status.HALF_DAY;
            case HALF_DAY -> Status.PRESENT; // an approver counted the other half as worked
            default -> r.status();
        };
        return new Result(status, r.workedMinutes(), r.lateMinutes(), r.earlyMinutes(), r.overtimeMinutes(), r.workedOnOffDay(),
                r.firstIn(), r.lastOut(), r.creditMinutes(), r.overLimitMinutes());
    }

    /** A whole day of leave stays leave whatever was punched. The hours are shown, and earn nothing. */
    static Result onLeave(Result r, boolean paid) {
        return r.status() == Status.NOT_EMPLOYED ? r
                : new Result(paid ? Status.ON_LEAVE : Status.UNPAID_LEAVE, r.workedMinutes(), 0, 0, 0, false, r.firstIn(), r.lastOut());
    }

    /** What may be laid over the plain result: HR's Absent mark, or an approved regularization. */
    enum Override { REMOVE_MARKS, PRESENT, HALF_DAY }

    static Result adjust(Result r, Kind kind, boolean markedAbsent, Override regularized) {
        var status = r.status();
        var late = r.lateMinutes();
        var early = r.earlyMinutes();
        if (markedAbsent && status == Status.MISSING_PUNCH) {
            status = kind == Kind.WORKING ? Status.ABSENT : kind == Kind.WEEKLY_OFF ? Status.WEEKLY_OFF : Status.HOLIDAY;
            late = 0;
        }
        if (regularized != null && kind == Kind.WORKING && status != Status.IN_PROGRESS && status != Status.NOT_EMPLOYED) {
            if (regularized != Override.HALF_DAY) {
                late = 0;
                early = 0;
            }
            if (regularized != Override.REMOVE_MARKS) {
                status = regularized == Override.PRESENT ? Status.PRESENT : Status.HALF_DAY;
            }
        }
        return new Result(status, r.workedMinutes(), late, early, r.overtimeMinutes(), r.workedOnOffDay(), r.firstIn(),
                r.lastOut(), r.creditMinutes(), r.overLimitMinutes());
    }

    /** Only time beyond a half day is taken as break, so a longer stay never counts for less. */
    private static int breakMinutes(ShiftRules shift, int gross) {
        return shift == null ? 0 : Math.min(shift.breakMinutes(), Math.max(0, gross - shift.halfDayMinutes()));
    }

    /** The worked time as if someone late or early within the grace had come and left exactly on time; 0 when no grace applies. */
    private static int workedWithGrace(WorkDay day, ShiftRules shift, LocalDateTime firstIn, LocalDateTime lastOut, Duration missed) {
        if (!fixed(day, shift) || day.date().isBefore(GRACE_KEEPS_FULL_DAY)) {
            return 0;
        }
        var start = day.date().atTime(shift.startTime());
        var end = shiftEnd(day, shift);
        var from = firstIn.isAfter(start) && !firstIn.isAfter(start.plusMinutes(shift.lateGraceMinutes())) ? start : firstIn;
        var to = lastOut.isBefore(end) && !lastOut.isBefore(end.minusMinutes(shift.earlyGraceMinutes())) ? end : lastOut;
        var gross = (int) Duration.between(from, to).plus(missed).toMinutes();
        return gross - breakMinutes(shift, gross);
    }

    /** The part of the shift, on the clock, missed by a late arrival or early leaving that has a mark. */
    private static Duration missed(WorkDay day, ShiftRules shift, int late, int early, LocalDateTime firstIn, LocalDateTime lastOut) {
        if (late == 0 && early == 0) {
            return Duration.ZERO;
        }
        var start = day.date().atTime(shift.startTime());
        var end = shiftEnd(day, shift);
        var cameAt = firstIn.isBefore(end) ? firstIn : end;
        var leftAt = lastOut.isAfter(start) ? lastOut : start;
        return (late == 0 ? Duration.ZERO : Duration.between(start, cameAt))
                .plus(early == 0 ? Duration.ZERO : Duration.between(leftAt, end));
    }

    private static boolean fixed(WorkDay day, ShiftRules shift) {
        return shift != null && !shift.flexible() && !day.halfDayOff();
    }

    private static int lateMinutes(WorkDay day, ShiftRules shift, LocalDateTime firstIn) {
        if (!fixed(day, shift) || day.kind() != Kind.WORKING) {
            return 0;
        }
        var start = day.date().atTime(shift.startTime());
        if (firstIn.isAfter(start.plusMinutes(shift.lateGraceMinutes()))) {
            return (int) Duration.between(start, firstIn).toMinutes();
        }
        return 0;
    }

    private static int earlyMinutes(WorkDay day, ShiftRules shift, LocalDateTime lastOut) {
        if (!fixed(day, shift)) {
            return 0;
        }
        var end = shiftEnd(day, shift);
        if (lastOut.isBefore(end.minusMinutes(shift.earlyGraceMinutes()))) {
            return (int) Duration.between(lastOut, end).toMinutes();
        }
        return 0;
    }

    /** The overtime worked, before the daily limit. */
    private static int overtimeMinutes(WorkDay day, ShiftRules shift, boolean credited, int late, LocalDateTime firstIn,
            LocalDateTime lastOut, int worked, OvertimeRule rule) {
        var afterNormalHours = !day.date().isBefore(OVERTIME_AFTER_NORMAL_HOURS);
        int raw;
        if (!day.date().isBefore(PLANNED_WORK_FROM)) {
            return 0;
        }
        if (day.halfDayOff()) { // it is not known which half is off, so only the hours can tell
            raw = afterNormalHours ? worked - normalMinutes(day, shift) / 2 : 0;
        } else if (shift.flexible()) {
            raw = worked - shift.fullDayMinutes();
        } else if (credited) { // the missed time is not made up first, but only real work after the shift counts
            var end = shiftEnd(day, shift);
            raw = (int) Duration.between(firstIn.isAfter(end) ? firstIn : end, lastOut).toMinutes();
        } else {
            raw = (int) Duration.between(shiftEnd(day, shift), lastOut).toMinutes() - (afterNormalHours ? late : 0);
        }
        return raw <= 0 || raw < rule.minMinutes() ? 0 : raw;
    }

    // ----- extra work -----

    enum ExtraState { PLANNED, IN_PROGRESS, WORKED, NOT_WORKED, MISSING_PUNCH }

    /**
     * {@code full}/{@code half}: how much of the shift was worked. {@code counted}: the hours inside the planned time.
     * {@code overtime}: what of it may count as overtime, before any limit.
     */
    record ExtraResult(ExtraState state, int workedMinutes, int countedMinutes, int overtimeMinutes, boolean full, boolean half) {
    }

    /** What agreed extra work of any kind comes to, from the punches that are its share of the day. */
    static ExtraResult extra(LocalDate date, WorkCalendar.Extra extra, List<Entry> entries, boolean stayedIn, boolean stayedOn,
            boolean closed, OvertimeRule rule) {
        var slot = Duty.slot(date, extra);
        if (extra.kind() != ai.coyot.hr.attendance.domain.ExtraShift.Kind.OVERTIME) {
            var dayOff = extra.kind() == ai.coyot.hr.attendance.domain.ExtraShift.Kind.DAY_OFF;
            var r = extra(date, extra.shift(), entries, stayedIn, stayedOn, closed, rule, dayOff || !date.isBefore(PLANNED_WORK_FROM));
            return !dayOff ? r
                    : new ExtraResult(r.state(), r.workedMinutes(), r.countedMinutes(), 0, r.full(), r.half());
        }
        if (entries.isEmpty()) {
            return new ExtraResult(closed ? ExtraState.NOT_WORKED : ExtraState.PLANNED, 0, 0, 0, false, false);
        }
        if (entries.getLast().in() || entries.stream().noneMatch(Entry::in)) {
            return new ExtraResult(closed ? ExtraState.MISSING_PUNCH : ExtraState.IN_PROGRESS, 0, 0, 0, false, false);
        }
        var counted = Duty.inside(entries, slot.start(), slot.end());
        return new ExtraResult(ExtraState.WORKED, Duty.inside(entries, LocalDateTime.MIN, LocalDateTime.MAX), counted,
                counted < rule.minMinutes() ? 0 : counted, false, false);
    }

    /**
     * What an extra shift, or work on a day off, comes to. The hours are the real ones, less the shift's break; only
     * those inside the planned time count. Before {@link #PLANNED_WORK_FROM} staying longer counted too.
     * Handing over costs nobody the full shift: someone who came straight from another shift ({@code stayedIn}), or went
     * straight on to one ({@code stayedOn}), is taken as having come and left on time for it.
     *
     * @param untilPlannedEnd staying longer than planned does not count
     */
    private static ExtraResult extra(LocalDate date, ShiftRules shift, List<Entry> entries, boolean stayedIn, boolean stayedOn,
            boolean closed, OvertimeRule rule, boolean untilPlannedEnd) {
        if (entries.isEmpty()) {
            return new ExtraResult(closed ? ExtraState.NOT_WORKED : ExtraState.PLANNED, 0, 0, 0, false, false);
        }
        var in = entries.stream().filter(Entry::in).map(Entry::at).findFirst().orElse(null);
        if (in == null || entries.getLast().in()) {
            return new ExtraResult(closed ? ExtraState.MISSING_PUNCH : ExtraState.IN_PROGRESS, 0, 0, 0, false, false);
        }
        var out = entries.getLast().at();
        var slot = Duty.slot(date, null, shift);
        var from = stayedIn && in.isAfter(slot.start()) ? slot.start() : in;
        var to = stayedOn && out.isBefore(slot.end()) ? slot.end() : out;
        var asPlanned = calculate(new WorkDay(date, Kind.WORKING, false, null, null, null, WorkCalendar.ShiftSource.OWN, shift), true,
                List.of(new Entry(true, from), new Entry(false, to)), true, rule).status();
        var last = untilPlannedEnd && out.isAfter(slot.end()) ? slot.end() : out;
        var beyond = net(shift, in.isBefore(slot.start()) ? slot.start() : in, last);
        return new ExtraResult(ExtraState.WORKED, net(shift, in, out), beyond, beyond < rule.minMinutes() ? 0 : beyond,
                asPlanned == Status.PRESENT, asPlanned == Status.HALF_DAY);
    }

    private static int net(ShiftRules shift, LocalDateTime from, LocalDateTime to) {
        var gross = Math.max(0, (int) Duration.between(from, to).toMinutes());
        return gross - breakMinutes(shift, gross);
    }

    /** The hours the shift gives someone who comes and leaves on time; with flexible hours, the full-day hours. */
    private static int normalMinutes(WorkDay day, ShiftRules shift) {
        if (shift.flexible()) {
            return shift.fullDayMinutes();
        }
        var span = (int) Duration.between(day.date().atTime(shift.startTime()), shiftEnd(day, shift)).toMinutes();
        return span - breakMinutes(shift, span);
    }

    private static LocalDateTime shiftEnd(WorkDay day, ShiftRules shift) {
        var end = day.date().atTime(shift.endTime());
        return shift.crossesMidnight() ? end.plusDays(1) : end;
    }
}

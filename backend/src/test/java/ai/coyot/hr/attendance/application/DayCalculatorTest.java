package ai.coyot.hr.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.attendance.application.DayCalculator.Entry;
import ai.coyot.hr.attendance.application.DayCalculator.OvertimeRule;
import ai.coyot.hr.attendance.application.DayCalculator.Status;
import ai.coyot.hr.attendance.application.WorkCalendar.Kind;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftRules;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftSource;
import ai.coyot.hr.attendance.application.WorkCalendar.WorkDay;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Known-answer tests: each case is a worked example from docs/specs/2.3-daily-attendance.md. */
class DayCalculatorTest {

    static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);
    static final OvertimeRule OT = new OvertimeRule(30, 240);
    // 09:00-18:00, 60 min break, full day 8h, half day 4h, 10 min grace both ways
    static final ShiftRules OFFICE = new ShiftRules(UUID.randomUUID(), "Office", false, LocalTime.of(9, 0),
            LocalTime.of(18, 0), false, 60, 480, 240, 10, 10);
    static final ShiftRules NIGHT = new ShiftRules(UUID.randomUUID(), "Night", false, LocalTime.of(22, 0),
            LocalTime.of(6, 0), true, 30, 450, 225, 0, 0);
    static final ShiftRules FLEX = new ShiftRules(UUID.randomUUID(), "Flex", true, null, null, false, 0, 480, 240, 0, 0);

    static WorkDay day(Kind kind, boolean halfOff, ShiftRules shift) {
        return new WorkDay(MONDAY, kind, halfOff, kind == Kind.HOLIDAY ? "Founders day" : null, null, UUID.randomUUID(),
                shift == null ? ShiftSource.NONE : ShiftSource.OWN, shift);
    }

    static Entry in(int h, int m) {
        return new Entry(true, MONDAY.atTime(h, m));
    }

    static Entry out(int h, int m) {
        return new Entry(false, MONDAY.atTime(h, m));
    }

    static DayCalculator.Result calc(WorkDay d, List<Entry> e, boolean closed) {
        return DayCalculator.calculate(d, true, e, closed, OT);
    }

    @Test
    void fullDayOnTimeIsPresentWithNoMarks() {
        var r = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(18, 0)), true);
        assertThat(r.status()).isEqualTo(Status.PRESENT);
        assertThat(r.workedMinutes()).isEqualTo(480);
        assertThat(r.lateMinutes()).isZero();
        assertThat(r.earlyMinutes()).isZero();
        assertThat(r.overtimeMinutes()).isZero();
    }

    @Test
    void shortHoursAreAbsentOnlyOnceTheDayIsOver() {
        var punches = List.of(in(9, 20), out(12, 0));
        var open = calc(day(Kind.WORKING, false, OFFICE), punches, false);
        assertThat(open.status()).isEqualTo(Status.IN_PROGRESS);
        assertThat(open.workedMinutes()).isEqualTo(160);
        assertThat(open.lateMinutes()).isEqualTo(20);
        assertThat(open.earlyMinutes()).isZero();
        assertThat(open.lastOut()).isEqualTo(MONDAY.atTime(12, 0));
        var over = calc(day(Kind.WORKING, false, OFFICE), punches, true);
        assertThat(over.status()).isEqualTo(Status.ABSENT);
        assertThat(over.earlyMinutes()).isEqualTo(360);
    }

    @Test
    void lateWithinGraceIsNotLateButBeyondGraceCountsFromShiftStart() {
        var within = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 10), out(18, 10)), true);
        assertThat(within.lateMinutes()).isZero();
        var beyond = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 11), out(18, 11)), true);
        assertThat(beyond.lateMinutes()).isEqualTo(11);
    }

    @Test
    void leavingEarlyBeyondGraceIsMarked() {
        var r = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(16, 30)), true);
        assertThat(r.earlyMinutes()).isEqualTo(90);
        assertThat(r.workedMinutes()).isEqualTo(390);
        assertThat(r.status()).isEqualTo(Status.HALF_DAY);
        var near = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(17, 50)), true);
        assertThat(near.earlyMinutes()).isZero();
    }

    @Test
    void halfDayAtHalfDayHoursAndAbsentBelow() {
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(13, 0)), true).status())
                .isEqualTo(Status.HALF_DAY); // 4h: no break until the time passes a half day
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(12, 59)), true).status())
                .isEqualTo(Status.ABSENT);
    }

    @Test
    void aShortStayOnAWorkingDayKeepsAllItsTime() {
        var r = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(9, 20)), true);
        assertThat(r.workedMinutes()).isEqualTo(20);
    }

    @Test
    void noPunchesOnWorkingDayIsAbsentOnlyOnceClosed() {
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(), true).status()).isEqualTo(Status.ABSENT);
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(), false).status()).isEqualTo(Status.IN_PROGRESS);
    }

    @Test
    void inWithoutOutIsMissingPunchOnceClosed() {
        var closed = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0)), true);
        assertThat(closed.status()).isEqualTo(Status.MISSING_PUNCH);
        assertThat(closed.workedMinutes()).isZero();
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0)), false).status())
                .isEqualTo(Status.IN_PROGRESS);
    }

    @Test
    void lastPunchBeingInIsMissingPunchEvenAfterAnEarlierPair() {
        var r = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(13, 0), in(14, 0)), true);
        assertThat(r.status()).isEqualTo(Status.MISSING_PUNCH);
    }

    @Test
    void onlyAnOutIsMissingPunch() {
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(out(18, 0)), true).status())
                .isEqualTo(Status.MISSING_PUNCH);
    }

    @Test
    void severalPairsUseFirstInToLastOut() {
        var r = calc(day(Kind.WORKING, false, OFFICE), List.of(out(18, 0), in(9, 0), out(12, 0), in(13, 0)), true);
        assertThat(r.status()).isEqualTo(Status.PRESENT);
        assertThat(r.workedMinutes()).isEqualTo(480);
    }

    @Test
    void onADayOffTheBreakOnlyComesOutOfTimeBeyondAHalfDay() {
        var short45 = calc(day(Kind.WEEKLY_OFF, false, OFFICE), List.of(in(10, 0), out(10, 45)), true);
        assertThat(short45.workedMinutes()).isEqualTo(45);
        assertThat(short45.workedOnOffDay()).isTrue();
        // Half day 240, break 60: the time stays at 240 until the whole break is used up, then grows again.
        for (var expected : new int[][] {{240, 240}, {241, 240}, {270, 240}, {300, 240}, {301, 241}, {540, 480}}) {
            var out = out(10 + expected[0] / 60, expected[0] % 60);
            var r = calc(day(Kind.WEEKLY_OFF, false, OFFICE), List.of(in(10, 0), out), true);
            assertThat(r.workedMinutes()).isEqualTo(expected[1]);
        }
    }

    @Test
    void anUnfinishedDayOffIsAMissingPunchOnceTheDayIsOver() {
        for (var kind : List.of(Kind.WEEKLY_OFF, Kind.HOLIDAY)) {
            assertThat(calc(day(kind, false, OFFICE), List.of(in(9, 0)), true).status()).isEqualTo(Status.MISSING_PUNCH);
            assertThat(calc(day(kind, false, OFFICE), List.of(out(9, 0)), true).status()).isEqualTo(Status.MISSING_PUNCH);
            assertThat(calc(day(kind, false, OFFICE), List.of(in(9, 0)), false).status()).isEqualTo(Status.IN_PROGRESS);
        }
    }

    @Test
    void theAbsentMarkAndRegularizationsAreLaidOverTheResult() {
        var missing = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 30)), true);
        assertThat(DayCalculator.adjust(missing, Kind.WORKING, true, null).status()).isEqualTo(Status.ABSENT);
        assertThat(DayCalculator.adjust(missing, Kind.WEEKLY_OFF, true, null).status()).isEqualTo(Status.WEEKLY_OFF);
        var lateAndShort = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 30), out(15, 0)), true);
        var cleared = DayCalculator.adjust(lateAndShort, Kind.WORKING, false, DayCalculator.Override.REMOVE_MARKS);
        assertThat(cleared.status()).isEqualTo(lateAndShort.status());
        assertThat(cleared.lateMinutes()).isZero();
        assertThat(cleared.earlyMinutes()).isZero();
        var present = DayCalculator.adjust(lateAndShort, Kind.WORKING, false, DayCalculator.Override.PRESENT);
        assertThat(present.status()).isEqualTo(Status.PRESENT);
        assertThat(present.lateMinutes()).isZero();
        var half = DayCalculator.adjust(missing, Kind.WORKING, false, DayCalculator.Override.HALF_DAY);
        assertThat(half.status()).isEqualTo(Status.HALF_DAY);
        // A day that has become a day off is not changed by an old regularization.
        assertThat(DayCalculator.adjust(lateAndShort, Kind.HOLIDAY, false, DayCalculator.Override.PRESENT).status())
                .isEqualTo(lateAndShort.status());
    }

    private static DayCalculator.Result excused(ShiftRules shift, Entry in, Entry out, boolean credit) {
        var d = day(Kind.WORKING, false, shift);
        return DayCalculator.adjust(DayCalculator.calculate(d, true, List.of(in, out), true, OT, credit), Kind.WORKING, false,
                DayCalculator.Override.REMOVE_MARKS);
    }

    private static void excuse(Entry in, Entry out, boolean credit, Status status, int worked, int credited, int overtime) {
        var r = excused(OFFICE, in, out, credit);
        assertThat(r.status()).isEqualTo(status);
        assertThat(r.workedMinutes()).isEqualTo(worked);
        assertThat(r.creditMinutes()).isEqualTo(credited);
        assertThat(r.overtimeMinutes()).isEqualTo(overtime);
        assertThat(r.lateMinutes()).isZero();
        assertThat(r.earlyMinutes()).isZero();
    }

    /** The table of rule R3 in docs/specs/working-time-plan.md. */
    @Test
    void anExcuseTakesOnlyTheMarkOrCreditsTheMissedTimeToo() {
        excuse(in(10, 0), out(18, 0), false, Status.HALF_DAY, 420, 0, 0);
        excuse(in(10, 0), out(18, 0), true, Status.PRESENT, 420, 60, 0);
        excuse(in(10, 0), out(19, 0), false, Status.PRESENT, 480, 0, 0);
        excuse(in(10, 0), out(19, 0), true, Status.PRESENT, 480, 60, 60);
        excuse(in(10, 0), out(20, 0), false, Status.PRESENT, 540, 0, 60);
        excuse(in(10, 0), out(20, 0), true, Status.PRESENT, 540, 60, 120);
        // Leaving early, alone and with a late arrival.
        excuse(in(9, 0), out(16, 0), false, Status.HALF_DAY, 360, 0, 0);
        excuse(in(9, 0), out(16, 0), true, Status.PRESENT, 360, 120, 0);
        excuse(in(10, 0), out(16, 0), true, Status.PRESENT, 300, 180, 0);
        // The other side stays within its grace: that is no missed time, and the day is full all the same.
        excuse(in(10, 0), out(17, 55), true, Status.PRESENT, 415, 60, 0);
        // The break is not credited as work: a short stay had none taken off yet.
        excuse(in(15, 0), out(18, 0), true, Status.PRESENT, 180, 300, 0);
    }

    /** Real punches have seconds; losing a minute to rounding would leave a Half day. */
    @Test
    void theSecondsOfAPunchDoNotCostTheCreditedDay() {
        var came = new Entry(true, MONDAY.atTime(10, 0, 40));
        var left = new Entry(false, MONDAY.atTime(16, 0, 20));
        for (var r : List.of(excused(OFFICE, came, out(18, 0), true), excused(OFFICE, in(9, 0), left, true), excused(OFFICE, came, left, true))) {
            assertThat(r.status()).isEqualTo(Status.PRESENT);
            assertThat(r.workedMinutes() + r.creditMinutes()).isEqualTo(480);
        }
    }

    @Test
    void creditIsNeverMoreThanTheMissedPartOfTheShift() {
        // On time: nothing to credit, and no more overtime.
        excuse(in(9, 5), out(20, 0), true, Status.PRESENT, 595, 0, 120);
        // Came only after the shift: overtime counts the real work, not the time since the shift's end.
        excuse(in(19, 0), out(21, 0), true, Status.PRESENT, 120, 480, 120);
        // Left again before the shift began.
        excuse(in(6, 0), out(8, 0), true, Status.PRESENT, 120, 480, 0);
        // A missing punch stays one: there are no hours to add to.
        var missing = DayCalculator.calculate(day(Kind.WORKING, false, OFFICE), true, List.of(in(10, 0)), true, OT, true);
        assertThat(missing.status()).isEqualTo(Status.MISSING_PUNCH);
        assertThat(missing.creditMinutes()).isZero();
        // Flexible hours, a half day off and days off have no marks, so no credit.
        assertThat(excused(FLEX, in(10, 0), out(15, 0), true).creditMinutes()).isZero();
        for (var d : List.of(day(Kind.WORKING, true, OFFICE), day(Kind.HOLIDAY, false, OFFICE))) {
            assertThat(DayCalculator.calculate(d, true, List.of(in(11, 0), out(15, 0)), true, OT, true).creditMinutes()).isZero();
        }
        // A night shift, late and until after midnight.
        var night = excused(NIGHT, new Entry(true, MONDAY.atTime(23, 0)), new Entry(false, MONDAY.plusDays(1).atTime(7, 0)), true);
        assertThat(night.status()).isEqualTo(Status.PRESENT);
        assertThat(night.creditMinutes()).isEqualTo(60);
        assertThat(night.overtimeMinutes()).isEqualTo(60);
        // Someone who need not punch has nothing to excuse.
        var free = DayCalculator.withoutPunching(DayCalculator.calculate(day(Kind.WORKING, false, OFFICE), true,
                List.of(in(10, 0), out(18, 0)), true, OT, true), Kind.WORKING, true);
        assertThat(free.creditMinutes()).isZero();
    }

    @Test
    void weeklyOffAndHolidayStayAndNoteWork() {
        assertThat(calc(day(Kind.WEEKLY_OFF, false, OFFICE), List.of(), true).status()).isEqualTo(Status.WEEKLY_OFF);
        assertThat(calc(day(Kind.HOLIDAY, false, OFFICE), List.of(), true).status()).isEqualTo(Status.HOLIDAY);
        var worked = calc(day(Kind.HOLIDAY, false, OFFICE), List.of(in(10, 0), out(14, 0)), true);
        assertThat(worked.status()).isEqualTo(Status.HOLIDAY);
        assertThat(worked.workedOnOffDay()).isTrue();
        assertThat(worked.workedMinutes()).isEqualTo(240); // not longer than a half day: no break taken off
        assertThat(worked.overtimeMinutes()).isZero();
        assertThat(worked.lateMinutes()).isZero();
    }

    @Test
    void halfDayWeeklyOffHalvesTheHoursAndHasNoLateOrEarlyMarks() {
        var r = calc(day(Kind.WORKING, true, OFFICE), List.of(in(9, 0), out(14, 0)), true); // worked 4h
        assertThat(r.status()).isEqualTo(Status.PRESENT);
        assertThat(r.lateMinutes()).isZero();
        assertThat(r.earlyMinutes()).isZero();
        var short_ = calc(day(Kind.WORKING, true, OFFICE), List.of(in(9, 0), out(12, 0)), true); // worked 2h
        assertThat(short_.status()).isEqualTo(Status.HALF_DAY);
    }

    @Test
    void overtimeNeedsTheMinimumAndIsCappedAtTheDailyLimit() {
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(18, 29)), true).overtimeMinutes()).isZero();
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(18, 30)), true).overtimeMinutes()).isEqualTo(30);
        assertThat(calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(23, 59)), true).overtimeMinutes()).isEqualTo(240);
    }

    /** Overtime of a day on the office shift (09:00-18:00) with one punch in and one out. */
    static int overtime(LocalDate date, String in, String out) {
        return worked(date, OFFICE, false, LocalTime.parse(in), LocalTime.parse(out)).overtimeMinutes();
    }

    @Test
    void overtimeStartsOnceTheMinutesMissedByComingLateAreMadeUp() {
        var first = DayCalculator.OVERTIME_AFTER_NORMAL_HOURS;
        assertThat(overtime(first, "09:00", "20:00")).isEqualTo(120);
        assertThat(overtime(first, "10:00", "19:00")).isZero(); // 8 hours of work, no more
        assertThat(overtime(first, "10:00", "19:29")).isZero(); // 29 minutes are under the minimum
        assertThat(overtime(first, "10:00", "19:30")).isEqualTo(30);
        assertThat(overtime(first, "10:00", "20:00")).isEqualTo(60);
        assertThat(overtime(first, "13:00", "20:00")).isZero();
        assertThat(overtime(first, "13:00", "23:00")).isEqualTo(60);
        // coming early never makes overtime by itself
        assertThat(overtime(first, "07:00", "18:00")).isZero();
        assertThat(overtime(first, "07:00", "19:00")).isEqualTo(60);
        // coming only after the shift gives none, until the normal hours have been worked
        assertThat(overtime(first, "18:00", "20:00")).isZero();
        assertThat(overtime(first, "19:00", "23:59")).isZero();
        assertThat(overtime(first, "18:00", "05:00")).isEqualTo(120);
        // the daily limit still holds
        assertThat(overtime(first, "09:00", "23:59")).isEqualTo(240);
    }

    @Test
    void comingLateWithinTheGraceCostsNoOvertime() {
        var first = DayCalculator.OVERTIME_AFTER_NORMAL_HOURS;
        assertThat(overtime(first, "09:05", "18:30")).isEqualTo(30);
        assertThat(overtime(first, "09:10", "18:30")).isEqualTo(30);
        assertThat(overtime(first, "09:10:59", "18:30")).isZero();
        assertThat(overtime(first, "09:11", "18:30")).isZero(); // past the grace every late minute counts: 19 are left
        assertThat(overtime(first, "09:11", "18:41")).isEqualTo(30);
    }

    @Test
    void overtimeAfterComingLateOnANightShiftAndOnAPartTimeShift() {
        var first = DayCalculator.OVERTIME_AFTER_NORMAL_HOURS;
        assertThat(worked(first, NIGHT, false, LocalTime.of(23, 0), LocalTime.of(7, 0)).overtimeMinutes()).isZero();
        assertThat(worked(first, NIGHT, false, LocalTime.of(23, 0), LocalTime.of(8, 0)).overtimeMinutes()).isEqualTo(60);
        var morning = new ShiftRules(UUID.randomUUID(), "Morning", false, LocalTime.of(9, 0), LocalTime.of(13, 0), false, 0, 240, 120, 10, 10);
        assertThat(worked(first, morning, false, LocalTime.of(9, 0), LocalTime.of(15, 0)).overtimeMinutes()).isEqualTo(120);
        assertThat(worked(first, morning, false, LocalTime.of(10, 0), LocalTime.of(15, 0)).overtimeMinutes()).isEqualTo(60);
    }

    @Test
    void daysBeforeTheNewOvertimeRulesKeepTheOldOne() {
        var before = DayCalculator.OVERTIME_AFTER_NORMAL_HOURS.minusDays(1);
        assertThat(overtime(before, "10:00", "19:00")).isEqualTo(60);
        assertThat(overtime(before, "19:00", "21:00")).isEqualTo(180);
        assertThat(overtime(before, "20:00", "20:20")).isEqualTo(140);
        assertThat(overtime(before, "23:21", "23:21")).isEqualTo(240);
        assertThat(halfSaturday(before, OFFICE, "09:00", "18:00")).isZero();
    }

    static int halfSaturday(LocalDate date, ShiftRules shift, String in, String out) {
        return worked(date, shift, true, LocalTime.parse(in), LocalTime.parse(out)).overtimeMinutes();
    }

    @Test
    void onAHalfDayOffOvertimeStartsAfterHalfTheNormalHours() {
        var first = DayCalculator.OVERTIME_AFTER_NORMAL_HOURS;
        assertThat(halfSaturday(first, OFFICE, "09:00", "13:00")).isZero();
        assertThat(halfSaturday(first, OFFICE, "09:00", "14:00")).isZero(); // the fifth hour is the break
        assertThat(halfSaturday(first, OFFICE, "09:00", "14:29")).isZero();
        assertThat(halfSaturday(first, OFFICE, "09:00", "14:30")).isEqualTo(30);
        assertThat(halfSaturday(first, OFFICE, "09:00", "18:00")).isEqualTo(240);
        assertThat(halfSaturday(first, OFFICE, "09:00", "20:00")).isEqualTo(240); // the daily limit
        // which half is off is not known, so the hours count, not the clock
        assertThat(halfSaturday(first, OFFICE, "14:00", "18:00")).isZero();
        assertThat(halfSaturday(first, OFFICE, "12:30", "18:00")).isEqualTo(30);
        // lower full-day hours do not turn the usual half Saturday into overtime
        var seven = new ShiftRules(UUID.randomUUID(), "Office 7", false, LocalTime.of(9, 0), LocalTime.of(18, 0), false, 60, 420, 210, 10, 10);
        assertThat(halfSaturday(first, seven, "09:00", "13:00")).isZero();
        assertThat(halfSaturday(first, seven, "09:00", "18:00")).isEqualTo(240);
        // flexible hours: half of the full-day hours; a night shift: half of its own
        assertThat(halfSaturday(first, FLEX, "10:00", "14:00")).isZero();
        assertThat(halfSaturday(first, FLEX, "10:00", "15:00")).isEqualTo(60);
        assertThat(halfSaturday(first, NIGHT, "22:00", "02:00")).isZero(); // 3 h 45 min is half of 7 h 30 min
        assertThat(halfSaturday(first, NIGHT, "22:00", "05:00")).isEqualTo(165);
    }

    /** The result of a closed day with one punch in and one out; an out before the in is on the next morning. */
    static DayCalculator.Result worked(LocalDate date, ShiftRules shift, boolean halfOff, LocalTime in, LocalTime out) {
        var d = new WorkDay(date, Kind.WORKING, halfOff, null, null, UUID.randomUUID(), ShiftSource.OWN, shift);
        var last = (out.isBefore(in) ? date.plusDays(1) : date).atTime(out);
        return calc(d, List.of(new Entry(true, date.atTime(in)), new Entry(false, last)), true);
    }

    static Status office(LocalDate date, String in, String out) {
        return worked(date, OFFICE, false, LocalTime.parse(in), LocalTime.parse(out)).status();
    }

    @Test
    void lateOrEarlyWithinTheGraceStillCountsAsAFullDay() {
        var first = DayCalculator.GRACE_KEEPS_FULL_DAY;
        assertThat(office(first, "09:01", "18:00")).isEqualTo(Status.PRESENT);
        assertThat(office(first, "09:00:30", "18:00")).isEqualTo(Status.PRESENT);
        assertThat(office(first, "09:10", "18:00")).isEqualTo(Status.PRESENT);
        assertThat(office(first, "09:00", "17:50")).isEqualTo(Status.PRESENT);
        assertThat(office(first, "09:10", "17:50")).isEqualTo(Status.PRESENT);
        // past the grace, at either end, nothing is forgiven there
        assertThat(office(first, "09:11", "18:00")).isEqualTo(Status.HALF_DAY);
        assertThat(office(first, "09:00", "17:49")).isEqualTo(Status.HALF_DAY);
        assertThat(office(first, "09:05", "17:49")).isEqualTo(Status.HALF_DAY);
        assertThat(office(first, "09:05", "13:04")).isEqualTo(Status.ABSENT); // the half day has no grace
        // the hours shown stay the real ones, with no marks
        var r = worked(first, OFFICE, false, LocalTime.of(9, 1), LocalTime.of(18, 0));
        assertThat(r.workedMinutes()).isEqualTo(479);
        assertThat(r.lateMinutes()).isZero();
        assertThat(r.overtimeMinutes()).isZero();
    }

    @Test
    void graceKeepsTheFullDayOnANightShiftButNotWithoutGraceOrOnAHalfDayOff() {
        var first = DayCalculator.GRACE_KEEPS_FULL_DAY;
        var night = new ShiftRules(UUID.randomUUID(), "Night", false, LocalTime.of(22, 0), LocalTime.of(6, 0), true, 30, 450, 225, 10, 10);
        assertThat(worked(first, night, false, LocalTime.of(22, 10), LocalTime.of(5, 50)).status()).isEqualTo(Status.PRESENT);
        assertThat(worked(first, night, false, LocalTime.of(22, 11), LocalTime.of(6, 0)).status()).isEqualTo(Status.HALF_DAY);
        assertThat(worked(first, NIGHT, false, LocalTime.of(22, 1), LocalTime.of(6, 0)).status()).isEqualTo(Status.HALF_DAY);
        assertThat(worked(first, OFFICE, true, LocalTime.of(9, 1), LocalTime.of(13, 0)).status()).isEqualTo(Status.HALF_DAY);
    }

    @Test
    void daysBeforeTheGraceRuleKeepTheOldOne() {
        var before = DayCalculator.GRACE_KEEPS_FULL_DAY.minusDays(1);
        assertThat(office(before, "09:01", "18:00")).isEqualTo(Status.HALF_DAY);
        assertThat(office(before, "09:00", "17:55")).isEqualTo(Status.HALF_DAY);
        assertThat(office(before, "09:00", "18:00")).isEqualTo(Status.PRESENT);
    }

    @Test
    void flexibleShiftHasNoLateOrEarlyAndOvertimeIsBeyondFullDay() {
        var r = calc(day(Kind.WORKING, false, FLEX), List.of(in(11, 0), out(19, 45)), true); // 525 min
        assertThat(r.status()).isEqualTo(Status.PRESENT);
        assertThat(r.lateMinutes()).isZero();
        assertThat(r.earlyMinutes()).isZero();
        assertThat(r.overtimeMinutes()).isEqualTo(45);
    }

    @Test
    void noShiftIsNoShiftWhetherOrNotThePersonPunched() {
        assertThat(calc(day(Kind.WORKING, false, null), List.of(), true).status()).isEqualTo(Status.NO_SHIFT);
        var punched = calc(day(Kind.WORKING, false, null), List.of(in(9, 0), out(17, 0)), true);
        assertThat(punched.status()).isEqualTo(Status.NO_SHIFT);
        assertThat(punched.workedMinutes()).isEqualTo(480);
    }

    @Test
    void notEmployedBeatsEverything() {
        var r = DayCalculator.calculate(day(Kind.HOLIDAY, false, OFFICE), false, List.of(in(9, 0), out(17, 0)), true, OT);
        assertThat(r.status()).isEqualTo(Status.NOT_EMPLOYED);
    }

    @Test
    void nightShiftEndsTheNextMorning() {
        var d = day(Kind.WORKING, false, NIGHT);
        var r = calc(d, List.of(new Entry(true, MONDAY.atTime(22, 0)),
                new Entry(false, MONDAY.plusDays(1).atTime(6, 45))), true);
        assertThat(r.status()).isEqualTo(Status.PRESENT); // 525 - 30 = 495
        assertThat(r.workedMinutes()).isEqualTo(495);
        assertThat(r.overtimeMinutes()).isEqualTo(45);
        var early = calc(d, List.of(new Entry(true, MONDAY.atTime(22, 0)),
                new Entry(false, MONDAY.plusDays(1).atTime(4, 0))), true);
        assertThat(early.earlyMinutes()).isEqualTo(120);
    }

    // ----- half a day of leave (step 2.6) -----

    private static DayCalculator.Result half(WorkDay d, boolean first, List<Entry> punches) {
        return DayCalculator.withHalfLeave(DayCalculator.calculateBesideLeave(d, first, true, punches, true, OT, false));
    }

    @Test
    void halfADayOfLeaveSplitsTheShiftInTheMiddle() {
        var office = day(Kind.WORKING, false, OFFICE);
        assertThat(DayCalculator.besideHalfLeave(office, true).shift().startTime()).isEqualTo(LocalTime.of(13, 30));
        assertThat(DayCalculator.besideHalfLeave(office, false).shift().endTime()).isEqualTo(LocalTime.of(13, 30));
        // 13:30 to 18:00 less half the break is half of the 8 hours.
        var afternoon = half(office, true, List.of(in(13, 30), out(18, 0)));
        assertThat(afternoon.status()).isEqualTo(Status.PRESENT);
        assertThat(afternoon.workedMinutes()).isEqualTo(240);
        assertThat(afternoon.lateMinutes()).isZero();
        assertThat(half(office, true, List.of(in(13, 45), out(18, 15))).lateMinutes()).isEqualTo(15);
        var morning = half(office, false, List.of(in(9, 0), out(13, 30)));
        assertThat(morning.status()).isEqualTo(Status.PRESENT);
        assertThat(morning.earlyMinutes()).isZero();
        // The other half was not worked, or too short: the leave alone makes it a half day.
        assertThat(half(office, false, List.of()).status()).isEqualTo(Status.HALF_DAY);
        assertThat(half(office, false, List.of(in(9, 0), out(12, 0))).status()).isEqualTo(Status.HALF_DAY);
    }

    @Test
    void eitherHalfOfLeaveEarnsOvertimeOnlyForWorkAfterTheWholeShift() {
        var office = day(Kind.WORKING, false, OFFICE);
        // Work during the leave earns none, in either half.
        assertThat(half(office, false, List.of(in(9, 0), out(18, 0))).overtimeMinutes()).isZero();
        assertThat(half(office, true, List.of(in(9, 0), out(18, 0))).overtimeMinutes()).isZero();
        // After the normal end of the day it does, the same for both.
        assertThat(half(office, true, List.of(in(13, 30), out(20, 0))).overtimeMinutes()).isEqualTo(120);
        assertThat(half(office, false, List.of(in(9, 0), out(20, 0))).overtimeMinutes()).isEqualTo(120);
        // Away for the leave and back in the evening: only the time punched in, not the time since the shift's end.
        assertThat(half(office, false, List.of(in(9, 0), out(13, 30), in(19, 0), out(20, 30))).overtimeMinutes()).isEqualTo(90);
        assertThat(half(office, false, List.of(in(9, 0), out(13, 30), in(16, 0), out(19, 0))).overtimeMinutes()).isEqualTo(60);
        // Two punch-ins in a row: a forgotten punch-out never becomes overtime.
        assertThat(half(office, false, List.of(in(9, 0), in(19, 0), out(20, 30))).overtimeMinutes()).isEqualTo(90);
    }

    @Test
    void theCompanysOvertimeRulesHoldBesideLeaveToo() {
        var office = day(Kind.WORKING, false, OFFICE);
        for (var first : List.of(true, false)) {
            var start = first ? in(13, 30) : in(9, 0);
            var tooLittle = half(office, first, List.of(start, out(18, OT.minMinutes() - 1)));
            assertThat(tooLittle.overtimeMinutes()).isZero();
            var long_ = half(office, first, List.of(start, new Entry(false, MONDAY.atTime(18, 0).plusMinutes(OT.dailyLimitMinutes() + 40))));
            assertThat(long_.overtimeMinutes()).isEqualTo(OT.dailyLimitMinutes());
            assertThat(long_.overLimitMinutes()).isEqualTo(40);
            // An hour late is made up first.
            var late = half(office, first, List.of(first ? in(14, 30) : in(10, 0), out(20, 30)));
            assertThat(late.lateMinutes()).isEqualTo(60);
            assertThat(late.overtimeMinutes()).isEqualTo(90);
        }
    }

    @Test
    void besideLeaveWithFlexibleHoursOvertimeBeginsAfterAWholeDay() {
        var d = day(Kind.WORKING, false, FLEX);
        for (var first : List.of(true, false)) {
            assertThat(half(d, first, List.of(in(9, 0), out(17, 0))).overtimeMinutes()).isZero();
            // Four hours, a pause and three more: seven hours are no more than a whole day.
            assertThat(half(d, first, List.of(in(8, 0), out(12, 0), in(18, 0), out(21, 0))).overtimeMinutes()).isZero();
            assertThat(half(d, first, List.of(in(8, 0), out(20, 0))).overtimeMinutes())
                    .isEqualTo(calc(d, List.of(in(8, 0), out(20, 0)), true).overtimeMinutes()).isPositive();
        }
    }

    @Test
    void besideSecondHalfLeaveOnANightShiftOvertimeBeginsInTheMorning() {
        var night = day(Kind.WORKING, false, NIGHT); // 22:00 to 06:00
        var r = half(night, false, List.of(in(22, 0), new Entry(false, MONDAY.plusDays(1).atTime(7, 0))));
        assertThat(r.overtimeMinutes()).isEqualTo(60);
        assertThat(half(night, false, List.of(in(22, 0), new Entry(false, MONDAY.plusDays(1).atTime(5, 0)))).overtimeMinutes()).isZero();
    }

    @Test
    void halfANightShiftMayBeginAfterMidnight() {
        var night = day(Kind.WORKING, false, NIGHT); // 22:00 to 06:00, middle 02:00 on Tuesday
        var second = DayCalculator.besideHalfLeave(night, true);
        assertThat(second.date()).isEqualTo(MONDAY.plusDays(1));
        assertThat(second.shift().startTime()).isEqualTo(LocalTime.of(2, 0));
        var r = half(night, true, List.of(new Entry(true, MONDAY.plusDays(1).atTime(2, 0)), new Entry(false, MONDAY.plusDays(1).atTime(6, 0))));
        assertThat(r.status()).isEqualTo(Status.PRESENT);
        assertThat(r.lateMinutes()).isZero();
        assertThat(half(night, false, List.of(in(22, 0), new Entry(false, MONDAY.plusDays(1).atTime(2, 0)))).status()).isEqualTo(Status.PRESENT);
    }

    @Test
    void aWholeDayOfLeaveStaysLeaveWhateverWasPunched() {
        var worked = calc(day(Kind.WORKING, false, OFFICE), List.of(in(9, 0), out(21, 0)), true);
        var r = DayCalculator.onLeave(worked, true);
        assertThat(r.status()).isEqualTo(Status.ON_LEAVE);
        assertThat(r.workedMinutes()).isEqualTo(worked.workedMinutes());
        assertThat(r.overtimeMinutes()).isZero();
        assertThat(DayCalculator.onLeave(worked, false).status()).isEqualTo(Status.UNPAID_LEAVE);
    }
}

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
    static int overtime(LocalDate date, LocalTime in, LocalTime out) {
        var d = new WorkDay(date, Kind.WORKING, false, null, null, UUID.randomUUID(), ShiftSource.OWN, OFFICE);
        return calc(d, List.of(new Entry(true, date.atTime(in)), new Entry(false, date.atTime(out))), true).overtimeMinutes();
    }

    @Test
    void whoComesAfterTheShiftHasEndedGetsOvertimeFromThePunchIn() {
        var first = DayCalculator.OVERTIME_FROM_PUNCH_IN;
        assertThat(overtime(first, LocalTime.of(9, 0), LocalTime.of(20, 0))).isEqualTo(120);
        assertThat(overtime(first, LocalTime.of(14, 0), LocalTime.of(20, 0))).isEqualTo(120);
        assertThat(overtime(first, LocalTime.of(18, 0), LocalTime.of(20, 0))).isEqualTo(120);
        assertThat(overtime(first, LocalTime.of(19, 0), LocalTime.of(21, 0))).isEqualTo(120);
        assertThat(overtime(first, LocalTime.of(20, 0), LocalTime.of(20, 20))).isZero();
        assertThat(overtime(first, LocalTime.of(20, 0), LocalTime.of(20, 30))).isEqualTo(30);
        assertThat(overtime(first, LocalTime.of(23, 21), LocalTime.of(23, 21))).isZero();
        assertThat(overtime(first, LocalTime.of(18, 30), LocalTime.of(23, 30))).isEqualTo(240);
    }

    @Test
    void daysBeforeTheNewOvertimeRuleKeepTheOldOne() {
        var before = DayCalculator.OVERTIME_FROM_PUNCH_IN.minusDays(1);
        assertThat(overtime(before, LocalTime.of(19, 0), LocalTime.of(21, 0))).isEqualTo(180);
        assertThat(overtime(before, LocalTime.of(20, 0), LocalTime.of(20, 20))).isEqualTo(140);
        assertThat(overtime(before, LocalTime.of(23, 21), LocalTime.of(23, 21))).isEqualTo(240);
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
}

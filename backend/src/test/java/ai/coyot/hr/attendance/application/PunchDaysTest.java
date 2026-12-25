package ai.coyot.hr.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.attendance.application.PunchDays.Stamp;
import ai.coyot.hr.attendance.application.WorkCalendar.Kind;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftRules;
import ai.coyot.hr.attendance.application.WorkCalendar.WorkDay;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Known answers for the day each punch counts for (owner's decision, 2026-12-25; docs/specs/working-time-plan.md F1, F2). */
class PunchDaysTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 28);

    private static final ShiftRules OFFICE = shift("09:00", "18:00");
    private static final ShiftRules EVENING = shift("14:00", "23:00");
    private static final ShiftRules NIGHT = shift("22:00", "06:00");
    private static final ShiftRules MORNING = shift("06:00", "14:00");
    private static final ShiftRules MIDNIGHT = shift("00:00", "08:00");
    private static final ShiftRules FLEXIBLE = new ShiftRules(UUID.randomUUID(), "F", true, LocalTime.of(7, 0),
            LocalTime.of(19, 0), false, 30, 480, 240, 0, 0);

    private static ShiftRules shift(String start, String end) {
        var from = LocalTime.parse(start);
        var to = LocalTime.parse(end);
        return new ShiftRules(UUID.randomUUID(), "S", false, from, to, to.isBefore(from), 30, 450, 225, 10, 10);
    }

    private record Plan(Kind kind, ShiftRules shift) {
    }

    private static Plan work(ShiftRules shift) {
        return new Plan(Kind.WORKING, shift);
    }

    private static Plan off(ShiftRules shift) {
        return new Plan(Kind.WEEKLY_OFF, shift);
    }

    private static Plan holiday(ShiftRules shift) {
        return new Plan(Kind.HOLIDAY, shift);
    }

    /**
     * The day (0 = Monday) of each punch, in time order. A punch is "I22:00" or "O06:00"; each "+" in front is one day
     * later. The plan is Monday, Tuesday and so on; the days around it are working days of the first and last shift.
     */
    private static List<Integer> days(List<Plan> plan, String... punches) {
        return days(MON, plan, punches);
    }

    private static List<Integer> days(LocalDate first, List<Plan> plan, String... punches) {
        var before = new ArrayList<Stamp>();
        for (var text : punches) {
            var later = text.lastIndexOf('+') + 1;
            var in = text.charAt(later) == 'I';
            var at = first.plusDays(later).atTime(LocalTime.parse(text.substring(later + 1)));
            var day = PunchDays.dayOf(in, at, date -> {
                var i = (int) (date.toEpochDay() - first.toEpochDay());
                var p = i < 0 ? work(plan.getFirst().shift()) : i >= plan.size() ? work(plan.getLast().shift()) : plan.get(i);
                return new WorkDay(date, p.kind(), false, null, null, UUID.randomUUID(), WorkCalendar.ShiftSource.OWN, p.shift());
            }, before);
            before.add(new Stamp(in, at, day));
        }
        return before.stream().map(s -> (int) (s.day().toEpochDay() - first.toEpochDay())).toList();
    }

    @Test
    void anOrdinaryDayStaysOnItsDate() {
        assertThat(days(List.of(work(OFFICE)), "I08:55", "O18:10", "+I09:00", "+O18:00")).containsExactly(0, 0, 1, 1);
        assertThat(days(List.of(work(null)), "I00:10", "O09:00")).containsExactly(0, 0);
        // Split shift with a long break.
        assertThat(days(List.of(work(shift("11:00", "23:00"))), "I11:00", "O15:00", "I18:00", "O23:30")).containsExactly(0, 0, 0, 0);
    }

    // ----- F1: a punch-out closes the shift the person is still in -----

    @Test
    void aPunchOutAfterMidnightClosesADayEveningOrFlexibleShiftUntilFive() {
        assertThat(days(List.of(work(EVENING)), "I14:00", "+O00:15")).containsExactly(0, 0);
        assertThat(days(List.of(work(OFFICE)), "I09:00", "+O01:00")).containsExactly(0, 0);
        assertThat(days(List.of(work(FLEXIBLE)), "I15:00", "+O02:30")).containsExactly(0, 0);
        assertThat(days(List.of(work(null)), "I15:00", "+O02:30")).containsExactly(0, 0);
        assertThat(days(List.of(work(OFFICE)), "I09:00", "+O05:00")).containsExactly(0, 0);
        assertThat(days(List.of(work(OFFICE)), "I09:00", "+O05:01")).containsExactly(0, 1);
        // The day after goes on as usual.
        assertThat(days(List.of(work(EVENING)), "I14:00", "+O00:15", "+I14:00", "++O00:20")).containsExactly(0, 0, 1, 1);
    }

    @Test
    void theNextShiftsStartEndsItSooner() {
        var plan = List.of(work(EVENING), work(shift("04:00", "12:00")));
        assertThat(days(plan, "I14:00", "+O03:59")).containsExactly(0, 0);
        assertThat(days(plan, "I14:00", "+O04:30")).containsExactly(0, 1);
        // On a day off nobody starts at four.
        assertThat(days(List.of(work(EVENING), off(shift("04:00", "12:00"))), "I14:00", "+O04:30")).containsExactly(0, 0);
    }

    @Test
    void workOnADayOffPastMidnightCountsForTheDayOff() {
        assertThat(days(List.of(off(OFFICE), work(OFFICE)), "I18:00", "+O01:00", "+I09:00", "+O18:00")).containsExactly(0, 0, 1, 1);
        assertThat(days(List.of(holiday(EVENING), work(EVENING)), "I14:00", "+O00:15")).containsExactly(0, 0);
        assertThat(days(List.of(work(EVENING), off(EVENING)), "I14:00", "+O00:15")).containsExactly(0, 0);
        // Nobody came in on the day off, so a punch-out after midnight says nothing about it.
        assertThat(days(List.of(off(OFFICE), work(OFFICE)), "+O00:15")).containsExactly(1);
        assertThat(days(List.of(holiday(OFFICE), work(OFFICE)), "+O00:15")).containsExactly(1);
    }

    @Test
    void aForgottenPunchInDoesNotMoveThePunchOutToTheNextDay() {
        assertThat(days(List.of(work(EVENING)), "+O00:15")).containsExactly(0);
        assertThat(days(List.of(work(NIGHT)), "+O06:05")).containsExactly(0);
        assertThat(days(List.of(work(NIGHT), work(MORNING)), "+O06:05")).containsExactly(0);
        // The morning shift has been running for hours, so it is that one's.
        assertThat(days(List.of(work(NIGHT), work(MORNING)), "+O09:30")).containsExactly(1);
        assertThat(days(List.of(work(NIGHT), work(MORNING)), "I22:00", "+O06:00", "+O09:30")).containsExactly(0, 0, 1);
        // A forgotten punch-out: the next day's punch-out stays on the next day.
        assertThat(days(List.of(work(OFFICE)), "I09:00", "+O18:00")).containsExactly(0, 1);
        assertThat(days(List.of(work(OFFICE)), "I09:00", "+I09:00", "+O18:00")).containsExactly(0, 1, 1);
    }

    @Test
    void aNightShiftClosesUpToFourHoursAfterItsEndAlsoBeforeAnotherShift() {
        assertThat(days(List.of(work(NIGHT)), "I22:00", "+O06:00", "+I22:00", "++O06:00")).containsExactly(0, 0, 1, 1);
        assertThat(days(List.of(work(NIGHT)), "I22:00", "+O10:00")).containsExactly(0, 0);
        assertThat(days(List.of(work(NIGHT)), "I22:00", "+O10:01")).containsExactly(0, 1);
        assertThat(days(List.of(work(NIGHT), work(MORNING)), "I22:00", "+O06:01")).containsExactly(0, 0);
        assertThat(days(List.of(work(NIGHT), work(MORNING)), "I22:00", "+O07:30")).containsExactly(0, 0);
        assertThat(days(List.of(work(shift("20:00", "08:00")), work(OFFICE)), "I20:00", "+O08:20", "+I08:55", "+O18:00"))
                .containsExactly(0, 0, 1, 1);
        // Late to the night, and a break after midnight.
        assertThat(days(List.of(work(NIGHT)), "+I00:30", "+O03:00", "+I03:30", "+O06:00")).containsExactly(0, 0, 0, 0);
        // Leap day and month ends need nothing special.
        assertThat(PunchDays.dayOf(false, LocalDate.of(2028, 3, 1).atTime(2, 0),
                d -> new WorkDay(d, Kind.WORKING, false, null, null, UUID.randomUUID(), WorkCalendar.ShiftSource.OWN, NIGHT),
                List.of())).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void aWeeklyOffIsANightOnlyForSomeoneWhoCameInForIt() {
        var plan = List.of(off(NIGHT), work(NIGHT));
        assertThat(days(plan, "I22:00", "+O06:00")).containsExactly(0, 0);
        assertThat(days(plan, "+O06:00")).containsExactly(1);
        assertThat(days(plan, "I12:00", "O16:00", "+I06:00")).containsExactly(0, 0, 1);
        // Daytime work on it can still end after midnight, but not in the morning.
        assertThat(days(plan, "I12:00", "+O00:30")).containsExactly(0, 0);
        assertThat(days(plan, "I12:00", "+O06:00")).containsExactly(0, 1);
    }

    // ----- F2: a punch-in just before the next shift is for that shift -----

    @Test
    void aPunchInUpToTwoHoursBeforeTheNextShiftIsForThatShift() {
        var plan = List.of(work(NIGHT), work(MORNING));
        assertThat(days(plan, "I22:00", "+O05:50", "+I05:55", "+O14:00")).containsExactly(0, 0, 1, 1);
        assertThat(days(plan, "+I04:00")).containsExactly(1);
        assertThat(days(plan, "+I03:59")).containsExactly(0);
        // The night's punch-out was forgotten: the morning is still whole.
        assertThat(days(plan, "I22:00", "+I05:55", "+O14:00")).containsExactly(0, 1, 1);
    }

    @Test
    void aShiftThatStartsAtMidnightTakesThePunchInOfTheEveningBefore() {
        assertThat(days(List.of(work(MIDNIGHT)), "I23:50", "+O08:00", "+I23:55", "++O08:05")).containsExactly(1, 1, 2, 2);
        assertThat(days(List.of(work(MIDNIGHT)), "I22:00")).containsExactly(1);
        assertThat(days(List.of(work(MIDNIGHT)), "I21:59")).containsExactly(0);
        assertThat(days(List.of(work(MIDNIGHT)), "I23:50", "O23:55", "+I00:05", "+O08:00")).containsExactly(1, 1, 1, 1);
        assertThat(days(List.of(work(shift("01:00", "09:00"))), "I23:00")).containsExactly(1);
        assertThat(days(List.of(work(shift("01:00", "09:00"))), "I22:59")).containsExactly(0);
        // After a day off, and on a holiday that starts at midnight.
        assertThat(days(List.of(off(MIDNIGHT), work(MIDNIGHT)), "I23:50", "+O08:00")).containsExactly(1, 1);
        assertThat(days(List.of(work(MIDNIGHT), holiday(MIDNIGHT)), "I23:50", "+O08:00")).containsExactly(1, 1);
    }

    @Test
    void aShiftThatIsStillRunningKeepsItsPunchIn() {
        // Late for the evening shift, with a midnight shift the next day.
        assertThat(days(List.of(work(EVENING), work(MIDNIGHT)), "I22:10")).containsExactly(0);
        assertThat(days(List.of(work(EVENING), work(MIDNIGHT)), "I14:00", "O22:50", "I23:50", "+O08:00")).containsExactly(0, 0, 1, 1);
        assertThat(days(List.of(work(NIGHT), work(MIDNIGHT)), "I22:00")).containsExactly(0);
    }

    // ----- the days before the rule -----

    @Test
    void daysBeforeTheRuleKeepTheOldOne() {
        var early = LocalDate.of(2026, 12, 7);
        // Only a night shift reached into the next date, up to four hours after its end ...
        assertThat(days(early, List.of(work(NIGHT)), "I22:00", "+O10:00", "+I22:00", "++O10:01")).containsExactly(0, 0, 1, 2);
        assertThat(days(early, List.of(work(EVENING)), "I14:00", "+O00:15")).containsExactly(0, 1);
        assertThat(days(early, List.of(work(MIDNIGHT)), "I23:50", "+O08:00")).containsExactly(0, 1);
        // ... or half way to the next shift.
        var plan = List.of(work(NIGHT), work(shift("08:00", "16:00")));
        assertThat(days(early, plan, "I22:00", "+O06:59")).containsExactly(0, 0);
        assertThat(days(early, plan, "I22:00", "+O07:01")).containsExactly(0, 1);
        assertThat(days(early, List.of(work(NIGHT), work(MORNING)), "I22:00", "+O06:01")).containsExactly(0, 1);
        assertThat(days(early, List.of(off(NIGHT), work(NIGHT)), "+O06:00")).containsExactly(1);
        assertThat(days(early, List.of(off(NIGHT), work(NIGHT)), "I22:00", "+O06:00")).containsExactly(0, 0);
    }

    @Test
    void theFirstDayOfTheRuleIsWholeAndTheDayBeforeStaysAsItWas() {
        var before = PunchDays.FROM.minusDays(1);
        assertThat(days(before, List.of(work(EVENING)), "I14:00", "+O00:15")).containsExactly(0, 1);
        assertThat(days(before, List.of(work(NIGHT)), "I22:00", "+O06:00")).containsExactly(0, 0);
        assertThat(days(before, List.of(work(MIDNIGHT)), "I23:50", "+I23:50", "++O08:00")).containsExactly(0, 2, 2);
        assertThat(days(PunchDays.FROM, List.of(work(EVENING)), "I14:00", "+O00:15")).containsExactly(0, 0);
    }

    // ----- times typed in a correction request -----

    private static WorkDay day(Kind kind, ShiftRules shift, int later) {
        return new WorkDay(MON.plusDays(later), kind, false, null, null, UUID.randomUUID(), WorkCalendar.ShiftSource.OWN, shift);
    }

    private static LocalTime until(boolean in, ShiftRules shift, ShiftRules next) {
        return PunchDays.nextMorningUntil(in, day(Kind.WORKING, shift, 0), day(Kind.WORKING, next, 1));
    }

    @Test
    void aTypedTimeIsTheNextMorningUpToTheLastMomentButNeverAtTheShiftsStart() {
        assertThat(until(true, NIGHT, null)).isEqualTo(LocalTime.of(10, 0));
        assertThat(until(true, NIGHT, NIGHT)).isEqualTo(LocalTime.of(10, 0));
        assertThat(until(true, NIGHT, shift("08:00", "16:00"))).isEqualTo(LocalTime.of(5, 59)); // from 06:00 it is the next shift's
        assertThat(until(true, OFFICE, OFFICE)).isNull();
        assertThat(until(false, NIGHT, MORNING)).isEqualTo(LocalTime.of(10, 0));
        assertThat(until(false, OFFICE, OFFICE)).isEqualTo(LocalTime.of(5, 0));
        assertThat(until(false, FLEXIBLE, FLEXIBLE)).isEqualTo(LocalTime.of(5, 0));
        assertThat(until(false, EVENING, shift("04:00", "12:00"))).isEqualTo(LocalTime.of(4, 0));
        assertThat(until(false, shift("04:00", "12:00"), shift("04:00", "12:00"))).isEqualTo(LocalTime.of(3, 59));
        assertThat(until(false, MIDNIGHT, MIDNIGHT)).isNull();
        // 16:00 to 14:00: four hours after the end would swallow the 16:00 start.
        assertThat(until(true, shift("16:00", "14:00"), null)).isEqualTo(LocalTime.of(15, 59));
        assertThat(until(false, shift("23:30", "23:00"), null)).isEqualTo(LocalTime.of(23, 29));
    }

    @Test
    void aTypedPunchInMayBeTheEveningBeforeAShiftThatStartsAtMidnight() {
        assertThat(PunchDays.eveningBeforeFrom(day(Kind.WORKING, MIDNIGHT, 0))).isEqualTo(LocalTime.of(22, 0));
        assertThat(PunchDays.eveningBeforeFrom(day(Kind.WORKING, shift("01:30", "09:00"), 0))).isEqualTo(LocalTime.of(23, 30));
        assertThat(PunchDays.eveningBeforeFrom(day(Kind.WORKING, shift("02:00", "10:00"), 0))).isNull();
        assertThat(PunchDays.eveningBeforeFrom(day(Kind.WORKING, FLEXIBLE, 0))).isNull();
        assertThat(PunchDays.eveningBeforeFrom(day(Kind.WORKING, null, 0))).isNull();
    }

    @Test
    void aTimeTypedForAnEarlierDayFollowsTheOldRule() {
        var night = day(Kind.WORKING, NIGHT, -14);
        var office = day(Kind.WORKING, OFFICE, -14);
        var next = day(Kind.WORKING, shift("08:00", "16:00"), -13);
        assertThat(PunchDays.nextMorningUntil(true, night, next)).isEqualTo(LocalTime.of(7, 0));
        assertThat(PunchDays.nextMorningUntil(false, night, next)).isEqualTo(LocalTime.of(7, 0));
        assertThat(PunchDays.nextMorningUntil(false, office, next)).isNull();
        assertThat(PunchDays.eveningBeforeFrom(day(Kind.WORKING, MIDNIGHT, -14))).isNull();
    }
}

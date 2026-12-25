package ai.coyot.hr.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.attendance.application.DayCalculator.Entry;
import ai.coyot.hr.attendance.application.DayCalculator.OvertimeRule;
import ai.coyot.hr.attendance.application.WorkCalendar.Extra;
import ai.coyot.hr.attendance.application.WorkCalendar.Kind;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftRules;
import ai.coyot.hr.attendance.application.WorkCalendar.WorkDay;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Known answers for sharing out the punches of a day among its shifts (docs/specs/working-time-plan.md, R2 and R4). */
class DutyTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 28);
    private static final OvertimeRule RULE = new OvertimeRule(30, 240);

    private static ShiftRules shift(String start, String end, boolean flexible) {
        var from = LocalTime.parse(start);
        var to = LocalTime.parse(end);
        var span = Math.floorMod((int) Duration.between(from, to).toMinutes(), 1440);
        return new ShiftRules(UUID.randomUUID(), "S", flexible, from, to, to.isBefore(from), 0, flexible ? 480 : span, 120, 10, 10);
    }

    private static ShiftRules shift(String start, String end) {
        return shift(start, end, false);
    }

    private static WorkDay day(Kind kind, boolean half, ShiftRules own, ShiftRules... extras) {
        return new WorkDay(MON, kind, half, null, null, UUID.randomUUID(), WorkCalendar.ShiftSource.OWN, own, true,
                java.util.Arrays.stream(extras).map(e -> new Extra(e.id(), e)).toList());
    }

    /** "I06:00", "O14:00", "+O02:00" (the next day). */
    private static List<Entry> punches(String... texts) {
        var out = new ArrayList<Entry>();
        for (var t : texts) {
            var later = t.lastIndexOf('+') + 1;
            out.add(new Entry(t.charAt(later) == 'I', MON.plusDays(later).atTime(LocalTime.parse(t.substring(later + 1)))));
        }
        return out;
    }

    /** Minutes of the own shift, then of each extra one. */
    private static List<Integer> minutes(WorkDay day, String... punches) {
        var shares = Duty.share(day, punches(punches), 30);
        var out = new ArrayList<Integer>();
        out.add(shares.own().gross());
        day.extras().forEach(e -> out.add(shares.of(e.id()).gross()));
        return out;
    }

    private static DayCalculator.ExtraResult extra(WorkDay day, String... punches) {
        var e = day.extras().getFirst();
        var share = Duty.share(day, punches(punches), 30).of(e.id());
        return DayCalculator.extra(MON, e.shift(), share.entries(), share.stayedIn(), share.stayedOn(), true, RULE);
    }

    @Test
    void handingOverCostsNeitherShiftItsFullDay() {
        var after = day(Kind.WORKING, false, shift("06:00", "14:30"), shift("14:00", "22:00"));
        assertThat(minutes(after, "I06:00", "O22:00")).containsExactly(510, 450);
        assertThat(extra(after, "I06:00", "O22:00").full()).isTrue();
        assertThat(extra(after, "I06:00", "O22:00").workedMinutes()).isEqualTo(450);
        var before = day(Kind.WORKING, false, shift("14:00", "22:00"), shift("06:00", "14:30"));
        assertThat(minutes(before, "I06:00", "O22:00")).containsExactly(480, 480);
        assertThat(extra(before, "I06:00", "O22:00").full()).isTrue();
        assertThat(minutes(before, "I06:00", "O14:25", "I14:27", "O22:00")).containsExactly(480, 480);
    }

    @Test
    void theTimeBetweenTwoShiftsBelongsToTheOwnOneWhenThePersonStays() {
        var after = day(Kind.WORKING, false, shift("06:00", "14:00"), shift("16:00", "22:00"));
        assertThat(minutes(after, "I06:00", "O22:00")).containsExactly(600, 360);
        assertThat(minutes(after, "I06:00", "O14:00", "I15:50", "O22:00")).containsExactly(480, 370);
        assertThat(minutes(after, "I06:00", "O14:00", "I14:10", "O15:00", "I15:50", "O22:00")).containsExactly(480, 470);
        var before = day(Kind.WORKING, false, shift("14:00", "22:00"), shift("06:00", "10:00"));
        assertThat(minutes(before, "I06:00", "O22:00")).containsExactly(720, 240);
        assertThat(minutes(before, "I06:00", "O10:15", "I13:30", "O22:00")).containsExactly(510, 255);
    }

    @Test
    void lunchPunchesLateComersAndShortStaysDoNotMakeAnExtraShift() {
        var day = day(Kind.WORKING, false, shift("06:00", "14:00"), shift("14:00", "22:00"));
        assertThat(minutes(day, "I06:00", "O12:30", "I13:00", "O22:00")).containsExactly(480, 480);
        assertThat(minutes(day, "I06:00", "O14:20")).containsExactly(500, 0); // stayed twenty minutes, not for the extra shift
        assertThat(minutes(day, "I13:40", "O22:00")).containsExactly(0, 500); // came for the extra shift only
        assertThat(minutes(day, "I06:00", "O13:55", "I14:05", "O22:00")).containsExactly(475, 475);
        assertThat(minutes(day)).containsExactly(0, 0);
    }

    @Test
    void aForgottenPunchInOrOutNeverLosesTheOtherShift() {
        var day = day(Kind.WORKING, false, shift("06:00", "14:00"), shift("14:00", "22:00"));
        assertThat(minutes(day, "I06:00", "O14:00", "O22:00")).containsExactly(480, 480);
        assertThat(minutes(day, "I06:00", "I14:00", "O22:00")).containsExactly(480, 480);
        assertThat(minutes(day, "I06:00", "O14:00", "I14:02")).containsExactly(480, 0);
        assertThat(extra(day, "I06:00", "O14:00", "I14:02").state()).isEqualTo(DayCalculator.ExtraState.MISSING_PUNCH);
    }

    @Test
    void withFlexibleHoursTheOwnWorkIsBeforeOrAfterTheExtraShift() {
        var evening = day(Kind.WORKING, false, shift("07:00", "19:00", true), shift("18:00", "22:00"));
        assertThat(minutes(evening, "I09:00", "O22:00")).containsExactly(540, 240);
        assertThat(minutes(evening, "I09:00", "O17:00", "I17:55", "O22:00")).containsExactly(480, 245);
        assertThat(minutes(evening, "I17:55", "O22:00")).containsExactly(0, 245);
        var early = day(Kind.WORKING, false, shift("07:00", "19:00", true), shift("05:00", "09:00"));
        assertThat(minutes(early, "I05:00", "O17:00")).containsExactly(480, 240);
    }

    @Test
    void onAHalfDayTheExtraShiftMayBeInTheFreeHalf() {
        var day = day(Kind.WORKING, true, shift("09:00", "18:00"), shift("14:00", "22:00"));
        assertThat(minutes(day, "I09:00", "O22:00")).containsExactly(300, 480);
        assertThat(minutes(day, "I09:00", "O13:00", "I14:00", "O22:00")).containsExactly(240, 480);
        assertThat(minutes(day, "I13:55", "O22:00")).containsExactly(0, 485);
    }

    @Test
    void onADayOffShortTimeBesideTheExtraShiftIsPartOfIt() {
        var other = day(Kind.WEEKLY_OFF, false, shift("14:00", "22:00"), shift("06:00", "14:00"));
        assertThat(minutes(other, "I06:00", "O14:20")).containsExactly(0, 500);
        assertThat(minutes(other, "I06:00", "O18:00")).containsExactly(240, 480);
        var same = day(Kind.HOLIDAY, false, shift("06:00", "14:00"), shift("06:00", "14:00"));
        assertThat(minutes(same, "I05:50", "O15:00")).containsExactly(0, 550);
        var none = day(Kind.WEEKLY_OFF, false, null, shift("06:00", "14:00"));
        assertThat(minutes(none, "I05:50", "O15:00")).containsExactly(0, 550);
        assertThat(minutes(none, "I06:00", "O14:00", "I17:00", "O19:00")).containsExactly(120, 480);
    }

    @Test
    void comingEarlyIsWorkButNoOvertimeAndLessThanTheLeastCountsForNothing() {
        var off = day(Kind.WEEKLY_OFF, false, null, shift("14:00", "22:00"));
        var early = extra(off, "I13:00", "O22:00");
        assertThat(early.workedMinutes()).isEqualTo(540);
        assertThat(early.overtimeMinutes()).isEqualTo(480);
        var short_ = extra(off, "I14:00", "O14:20");
        assertThat(short_.workedMinutes()).isEqualTo(20);
        assertThat(short_.overtimeMinutes()).isZero();
        assertThat(short_.full() || short_.half()).isFalse();
        assertThat(extra(off, "I14:08", "O22:00").full()).isTrue(); // within the grace, as in any shift
        assertThat(extra(off, "I15:00", "O22:00").half()).isTrue();
    }

    @Test
    void aPauseOfTwoHoursEndsADuty() {
        var in = MON.atTime(6, 0);
        var first = new Duty.Presence(MON, in, in.plusHours(8));
        assertThat(Duty.longest(List.of(first, new Duty.Presence(MON, in.plusHours(9), in.plusHours(15)))).get(MON)).isEqualTo(900);
        assertThat(Duty.longest(List.of(first, new Duty.Presence(MON, in.plusHours(10), in.plusHours(16)))).get(MON)).isEqualTo(480);
        // Past midnight it stays with the day it began.
        var next = new Duty.Presence(MON.plusDays(1), in.plusHours(8), in.plusHours(30));
        assertThat(Duty.longest(List.of(first, next))).containsEntry(MON, 1800).doesNotContainKey(MON.plusDays(1));
    }

    /** Whatever the shifts and the punches: no minute counts twice, and someone who never left has every minute counted. */
    @Test
    void noMinuteIsCountedTwiceOrLost() {
        var random = new Random(20261225);
        for (var i = 0; i < 40_000; i++) {
            var kind = Kind.values()[random.nextInt(3)];
            var own = random.nextInt(8) == 0 ? null : any(random, random.nextInt(6) == 0);
            var extras = random.nextBoolean() ? new ShiftRules[] {any(random, false)} : new ShiftRules[] {any(random, false), any(random, false)};
            var day = day(kind, random.nextInt(5) == 0, own, extras);
            var at = MON.atTime(random.nextInt(20), random.nextInt(60));
            var entries = new ArrayList<Entry>();
            var present = 0;
            var stays = 1 + random.nextInt(3);
            for (var s = 0; s < stays; s++) {
                var out = at.plusMinutes(20 + random.nextInt(900));
                entries.add(new Entry(true, at));
                entries.add(new Entry(false, out));
                present += (int) Duration.between(at, out).toMinutes();
                at = out.plusMinutes(1 + random.nextInt(300));
            }
            var shares = Duty.share(day, entries, random.nextInt(60));
            var spans = shares.byShift().values().stream().filter(s -> !s.entries().isEmpty())
                    .map(s -> new LocalDateTime[] {s.firstIn(), s.lastOut()}).sorted(java.util.Comparator.comparing(s -> s[0])).toList();
            var total = 0;
            for (var k = 0; k < spans.size(); k++) {
                assertThat(spans.get(k)[1]).as("%s %s", day, entries).isAfter(spans.get(k)[0]);
                if (k > 0) {
                    assertThat(spans.get(k)[0]).as("%s %s", day, entries).isAfterOrEqualTo(spans.get(k - 1)[1]);
                }
                total += (int) Duration.between(spans.get(k)[0], spans.get(k)[1]).toMinutes();
            }
            assertThat(total).as("%s %s", day, entries).isGreaterThanOrEqualTo(present);
            if (stays == 1) {
                assertThat(total).as("%s %s", day, entries).isEqualTo(present);
            }
        }
    }

    private static ShiftRules any(Random random, boolean flexible) {
        var start = LocalTime.of(random.nextInt(24), 30 * random.nextInt(2));
        var end = flexible ? LocalTime.of(23, 59) : start.plusMinutes(60L + 30 * random.nextInt(22));
        return shift((flexible ? LocalTime.of(0, 0) : start).toString(), end.toString(), flexible);
    }
}

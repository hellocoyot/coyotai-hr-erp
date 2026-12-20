package ai.coyot.hr.organization.application;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.organization.domain.WeeklyOff;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Which days are weekly offs, from the dated versions of a branch's pattern. */
class WeeklyOffHistoryTest {

    static final UUID BRANCH = UUID.randomUUID();
    static final LocalDate ALWAYS = LocalDate.of(1970, 1, 1);

    private static WeeklyOff off(LocalDate from, int day, List<Integer> weeks, boolean half) {
        return new WeeklyOff(BRANCH, from, day, weeks, half);
    }

    @Test
    void theWeekOfTheMonthCountsSevenDayBlocks() {
        assertThat(WeeklyOffHistory.weekOfMonth(LocalDate.of(2026, 12, 1))).isEqualTo(1);
        assertThat(WeeklyOffHistory.weekOfMonth(LocalDate.of(2026, 12, 7))).isEqualTo(1);
        assertThat(WeeklyOffHistory.weekOfMonth(LocalDate.of(2026, 12, 8))).isEqualTo(2);
        assertThat(WeeklyOffHistory.weekOfMonth(LocalDate.of(2026, 12, 28))).isEqualTo(4);
        assertThat(WeeklyOffHistory.weekOfMonth(LocalDate.of(2026, 8, 29))).isEqualTo(5);
        assertThat(WeeklyOffHistory.weekOfMonth(LocalDate.of(2028, 2, 29))).isEqualTo(5);
    }

    @Test
    void secondAndFourthSaturdayInMonthsWithFourAndFiveSaturdays() {
        var history = WeeklyOffHistory.of(List.of(off(ALWAYS, 6, List.of(2, 4), false)));
        // August 2026: Saturdays are the 1st, 8th, 15th, 22nd and 29th.
        assertThat(offDays(history, LocalDate.of(2026, 8, 1), 31)).containsExactly(8, 22);
        // December 2026: the 5th, 12th, 19th and 26th.
        assertThat(offDays(history, LocalDate.of(2026, 12, 1), 31)).containsExactly(12, 26);
        // February 2026 (28 days, Saturdays 7, 14, 21, 28).
        assertThat(offDays(history, LocalDate.of(2026, 2, 1), 28)).containsExactly(14, 28);
    }

    @Test
    void everySundayAndFridayAndSaturdayPatterns() {
        var sunday = WeeklyOffHistory.of(List.of(off(ALWAYS, 7, List.of(1, 2, 3, 4, 5), false)));
        assertThat(offDays(sunday, LocalDate.of(2026, 12, 1), 31)).containsExactly(6, 13, 20, 27);
        var gulf = WeeklyOffHistory.of(List.of(off(ALWAYS, 5, List.of(1, 2, 3, 4, 5), false),
                off(ALWAYS, 6, List.of(1, 2, 3, 4, 5), false)));
        assertThat(offDays(gulf, LocalDate.of(2026, 12, 1), 31)).containsExactly(4, 5, 11, 12, 18, 19, 25, 26);
    }

    @Test
    void aNewVersionStartsOnItsDateAndEarlierDaysKeepTheOldPattern() {
        var history = WeeklyOffHistory.of(List.of(off(ALWAYS, 6, List.of(2, 4), false),
                off(LocalDate.of(2026, 12, 14), 7, List.of(1, 2, 3, 4, 5), false)));
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 12))).isPresent();    // the old pattern: 2nd Saturday
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 13))).isEmpty();      // a Sunday, before the new version
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 14 + 6))).isPresent(); // the new pattern: Sunday the 20th
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 26))).isEmpty();      // 4th Saturday: no longer off
        // Before the first version there are no weekly offs.
        var later = WeeklyOffHistory.of(List.of(off(LocalDate.of(2026, 6, 1), 7, List.of(1, 2, 3, 4, 5), false)));
        assertThat(later.ruleFor(LocalDate.of(2026, 5, 31))).isEmpty();
        assertThat(later.ruleFor(LocalDate.of(2026, 6, 7))).isPresent();
    }

    @Test
    void aVersionWithOnlyTheNoneMarkerMeansNoWeeklyOffsFromThatDate() {
        var history = WeeklyOffHistory.of(List.of(off(ALWAYS, 7, List.of(1, 2, 3, 4, 5), false),
                off(LocalDate.of(2027, 1, 1), 0, List.of(1), false)));
        assertThat(history.versions()).hasSize(2);
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 27))).isPresent();
        assertThat(history.ruleFor(LocalDate.of(2027, 1, 3))).isEmpty();
        assertThat(history.on(LocalDate.of(2027, 1, 3))).isEmpty();
    }

    @Test
    void aWholeDayRuleWinsOverAHalfDayRuleOnTheSameDay() {
        var history = WeeklyOffHistory.of(List.of(off(ALWAYS, 6, List.of(1, 2, 3, 4, 5), true),
                off(ALWAYS, 6, List.of(2, 4), false)));
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 12)).orElseThrow().halfDay()).isFalse();   // 2nd Saturday
        assertThat(history.ruleFor(LocalDate.of(2026, 12, 5)).orElseThrow().halfDay()).isTrue();     // 1st Saturday
    }

    private static List<Integer> offDays(WeeklyOffHistory history, LocalDate first, int days) {
        return first.datesUntil(first.plusDays(days)).filter(d -> history.ruleFor(d).isPresent())
                .map(LocalDate::getDayOfMonth).toList();
    }
}

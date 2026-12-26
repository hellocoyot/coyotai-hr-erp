package ai.coyot.hr.leave.domain;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.leave.domain.CompOff.Earned;
import ai.coyot.hr.leave.domain.LeaveDays.Move;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Known answers for days earned by work on a day off, each with its own last day. */
class CompOffTest {

    private static final LocalDate SUNDAY = LocalDate.of(2027, 1, 3);

    private static Earned earned(LocalDate worked, String days, int valid) {
        return new Earned(worked, new BigDecimal(days), worked.plusDays(valid), false);
    }

    private static Move use(LocalDate date, String days) {
        return new Move(date, new BigDecimal(days));
    }

    private static List<String> left(CompOff.Standing standing) {
        return standing.lots().stream().map(l -> l.left().toPlainString()).toList();
    }

    @Test
    void aDayCanBeUsedUpToAndIncludingItsLastDay() {
        var day = List.of(earned(SUNDAY, "1.0", 60));
        assertThat(day.getFirst().until()).isEqualTo("2027-03-04");
        var nothing = CompOff.work(day, List.of());
        assertThat(nothing.available(LocalDate.of(2027, 3, 4))).isEqualByComparingTo("1");
        assertThat(nothing.available(LocalDate.of(2027, 3, 5))).isEqualByComparingTo("0");
        assertThat(CompOff.work(day, List.of(use(LocalDate.of(2027, 3, 4), "1.0"))).worseThan(nothing)).isEmpty();
        assertThat(CompOff.work(day, List.of(use(LocalDate.of(2027, 3, 5), "1.0"))).worseThan(nothing)).contains(LocalDate.of(2027, 3, 5));
    }

    @Test
    void whatExpiresFirstIsUsedFirstAlsoWhenItWasEarnedLater() {
        var days = List.of(earned(SUNDAY, "1.0", 60), earned(SUNDAY.plusDays(7), "1.0", 30));
        assertThat(left(CompOff.work(days, List.of(use(LocalDate.of(2027, 1, 20), "1.0"))))).containsExactly("1.0", "0.0");
        assertThat(left(CompOff.work(days, List.of(use(LocalDate.of(2027, 1, 20), "0.5"), use(LocalDate.of(2027, 1, 21), "1.0")))))
                .containsExactly("0.5", "0.0");
    }

    @Test
    void aWholeDayMayComeFromTwoHalves() {
        var halves = List.of(earned(SUNDAY, "0.5", 60), earned(SUNDAY.plusDays(7), "0.5", 60));
        var used = CompOff.work(halves, List.of(use(LocalDate.of(2027, 1, 12), "1.0")));
        assertThat(used.owed()).isEqualByComparingTo("0");
        assertThat(left(used)).containsExactly("0.0", "0.0");
    }

    @Test
    void itCannotBeTakenBeforeItIsEarned() {
        var later = List.of(earned(SUNDAY.plusDays(7), "1.0", 60));
        assertThat(CompOff.work(later, List.of(use(SUNDAY.plusDays(2), "1.0"))).worseThan(CompOff.work(later, List.of())))
                .contains(SUNDAY.plusDays(2));
    }

    @Test
    void whatIsOwedIsFilledByTheNextDayEarnedAndIsNotSpentTwice() {
        var used = List.of(use(LocalDate.of(2027, 1, 5), "1.0"));
        var taken = CompOff.work(List.of(), used);
        assertThat(taken.available(LocalDate.of(2027, 1, 6))).isEqualByComparingTo("-1");
        var next = List.of(earned(LocalDate.of(2027, 1, 10), "1.0", 60));
        var filled = CompOff.work(next, used);
        assertThat(filled.available(LocalDate.of(2027, 1, 11))).isEqualByComparingTo("0");
        // The old gap is no reason to refuse something else, but the new day is gone.
        assertThat(CompOff.work(next, List.of(used.getFirst(), use(LocalDate.of(2027, 1, 12), "1.0"))).worseThan(filled))
                .contains(LocalDate.of(2027, 1, 12));
    }

    @Test
    void newLeaveMayNotTakeTheDayOfLeaveBookedForLater() {
        var days = List.of(earned(SUNDAY, "1.0", 60));
        var booked = use(LocalDate.of(2027, 2, 1), "1.0");
        assertThat(CompOff.work(days, List.of(booked, use(LocalDate.of(2027, 1, 12), "1.0"))).worseThan(CompOff.work(days, List.of(booked))))
                .contains(LocalDate.of(2027, 2, 1));
    }
}

package ai.coyot.hr.leave.domain;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.leave.domain.LeaveDays.Move;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Known answers for docs/specs/2.6-leave-in-daily-use.md: what a day takes, and whether the balance is enough. */
class LeaveDaysTest {

    static Move move(String date, String days) {
        return new Move(LocalDate.parse(date), new BigDecimal(days));
    }

    @Test
    void whatADayTakes() {
        assertThat(LeaveDays.taken(true, false, LeavePart.FULL, false)).isEqualByComparingTo("1");
        assertThat(LeaveDays.taken(true, false, LeavePart.FIRST, false)).isEqualByComparingTo("0.5");
        // A weekly off or holiday takes nothing, or a day when this kind of leave counts days off.
        assertThat(LeaveDays.taken(false, false, LeavePart.FULL, false)).isEqualByComparingTo("0");
        assertThat(LeaveDays.taken(false, false, LeavePart.FULL, true)).isEqualByComparingTo("1");
        assertThat(LeaveDays.taken(false, false, LeavePart.SECOND, true)).isEqualByComparingTo("0.5");
        // A Saturday that is half off: only the half that is worked, or the whole day when days off count.
        assertThat(LeaveDays.taken(true, true, LeavePart.FULL, false)).isEqualByComparingTo("0.5");
        assertThat(LeaveDays.taken(true, true, LeavePart.FULL, true)).isEqualByComparingTo("1");
    }

    @Test
    void leaveBookedForLaterKeepsItsDays() {
        var credits = List.of(move("2027-01-01", "2"), move("2027-02-01", "2"));
        var uses = List.of(move("2027-02-10", "1"), move("2027-02-11", "1"), move("2027-02-12", "1"));
        // 2 now; in February 4 less 3, so only 1 may go now.
        assertThat(LeaveDays.left(credits, uses, LocalDate.of(2027, 1, 15))).isEqualByComparingTo("1");
        assertThat(LeaveDays.left(credits, List.of(), LocalDate.of(2027, 1, 15))).isEqualByComparingTo("2");
    }

    @Test
    void carriedDaysCanBeUsedUntilTheyExpire() {
        // 5 carried until 31 March, 1 a month; 1 is booked for April. The loss of the 5 is in the credits.
        var credits = List.of(move("2027-01-01", "5"), move("2027-01-01", "1"), move("2027-02-01", "1"), move("2027-03-01", "1"),
                move("2027-04-01", "1"), move("2027-04-01", "-5"));
        var uses = List.of(move("2027-04-10", "1"));
        var expiring = new LeaveDays.Expiring(new BigDecimal("5"), LocalDate.of(2027, 3, 31));
        assertThat(LeaveDays.left(credits, uses, LocalDate.of(2027, 1, 15), expiring)).isEqualByComparingTo("6");
        assertThat(LeaveDays.left(credits, uses, LocalDate.of(2027, 3, 31), expiring)).isEqualByComparingTo("8");
        assertThat(LeaveDays.left(credits, uses, LocalDate.of(2027, 4, 1), expiring)).isEqualByComparingTo("3");
        // All 4 later credits are booked for April: only the carried days are free now.
        var april = List.of(move("2027-04-10", "4"));
        assertThat(LeaveDays.left(credits, april, LocalDate.of(2027, 1, 15), expiring)).isEqualByComparingTo("5");
        assertThat(LeaveDays.left(credits, april, LocalDate.of(2027, 1, 15), null)).isEqualByComparingTo("0");
    }

    @Test
    void theFirstDayThatIsNotCovered() {
        var credits = List.of(move("2027-01-01", "1"), move("2027-02-01", "1"));
        var uses = List.of(move("2027-01-30", "1"), move("2027-01-31", "1"), move("2027-02-01", "1"));
        var from = LocalDate.of(2027, 1, 1);
        assertThat(LeaveDays.firstShort(credits, uses, BigDecimal.ZERO, from)).contains(LocalDate.of(2027, 1, 31));
        assertThat(LeaveDays.firstShort(credits, uses, BigDecimal.ONE, from)).isEmpty();
        assertThat(LeaveDays.firstShort(credits, uses.subList(0, 1), BigDecimal.ZERO, from)).isEmpty();
    }
}

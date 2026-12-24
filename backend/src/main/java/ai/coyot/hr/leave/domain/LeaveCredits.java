package ai.coyot.hr.leave.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Works out which days are credited, and when, for one person and one kind of leave in one leave year.
 *
 * <p>Every month of the year is worth a twelfth of the yearly days. A credit is given on the first day of its month,
 * quarter or year (or on the joining date) and pays for the months up to the end of that period, with the rule in
 * force on that day; a rule that changes later is used from the next credit. The running total is rounded to the
 * nearest half day, never the single credits, so a full year is always exactly the yearly days.
 */
public final class LeaveCredits {

    public record Period(LocalDate start, LocalDate end) {
    }

    public record Credit(LocalDate date, BigDecimal days) {
    }

    private LeaveCredits() {
    }

    /**
     * @param year starts on the 1st of a month and ends on a month's last day; usually 12 months, shorter when a legal
     *             company moves to another leave year
     * @param ruleOn the rule the person has on a day; empty when they have none (no policy, not employed)
     */
    public static List<Credit> schedule(Period year, LocalDate joined, JoinerRule joinerRule,
            Function<LocalDate, Optional<LeaveRule>> ruleOn) {
        var months = new ArrayList<YearMonth>();
        for (var m = YearMonth.from(year.start()); !m.atDay(1).isAfter(year.end()); m = m.plusMonths(1)) {
            months.add(m);
        }
        // Everything is added up in days of the joining month (its length = a whole month) and divided only once.
        var whole = joined.lengthOfMonth();
        var out = new ArrayList<Credit>();
        var sum = BigDecimal.ZERO;   // yearly days x month share, not yet divided
        var given = BigDecimal.ZERO;
        for (var i = 0; i < months.size(); i++) {
            var month = months.get(i);
            if (joined.isAfter(month.atEndOfMonth())) {
                continue;
            }
            var joinsNow = YearMonth.from(joined).equals(month);
            var date = joinsNow ? joined : month.atDay(1);
            var rule = ruleOn.apply(date).orElse(null);
            if (rule == null || rule.days() == null) {
                continue;
            }
            var last = switch (rule.credit()) {
                case MONTHLY -> i;
                case QUARTERLY -> Math.min(i / 3 * 3 + 2, months.size() - 1);
                case YEARLY -> months.size() - 1;
                case PER_CASE, WORKED -> -1;
            };
            if (last < 0) {
                continue;
            }
            var share = (long) (last - i) * whole + (joinsNow ? joinerRule.daysOfMonth(joined) : whole);
            sum = sum.add(rule.days().multiply(BigDecimal.valueOf(share)));
            var total = nearestHalf(sum, 12L * whole);
            if (total.compareTo(given) > 0) {
                out.add(new Credit(date, total.subtract(given)));
                given = total;
            }
            i = last; // the months up to here are paid for
        }
        return out;
    }

    /** {@code amount / parts} to the nearest half; exactly between two halves goes up. */
    private static BigDecimal nearestHalf(BigDecimal amount, long parts) {
        return amount.multiply(BigDecimal.TWO).divide(BigDecimal.valueOf(parts), 0, RoundingMode.HALF_UP)
                .divide(BigDecimal.TWO, 1, RoundingMode.UNNECESSARY);
    }
}

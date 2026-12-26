package ai.coyot.hr.leave.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The arithmetic of taking leave, with no database: how much a day takes, and whether the balance is enough. See
 * docs/specs/2.6-leave-in-daily-use.md.
 */
public final class LeaveDays {

    public static final BigDecimal WHOLE = new BigDecimal("1.0");
    public static final BigDecimal HALF = new BigDecimal("0.5");
    public static final BigDecimal NONE = new BigDecimal("0.0");

    /** Days that come into a balance, or go out of it, on a date. */
    public record Move(LocalDate date, BigDecimal days) {
    }

    /** Days carried from the year before that are lost if they are not used by a day; {@code days} are still unused. */
    public record Expiring(BigDecimal days, LocalDate until) {
    }

    private LeaveDays() {
    }

    /**
     * What one date takes. A weekly off or holiday takes nothing, unless this kind of leave counts days off. A working
     * day whose other half is a weekly off takes half a day.
     */
    public static BigDecimal taken(boolean working, boolean halfDayOff, LeavePart part, boolean offsCount) {
        if (!working && !offsCount) {
            return NONE;
        }
        return part != LeavePart.FULL || working && halfDayOff && !offsCount ? HALF : WHOLE;
    }

    /**
     * What can still be used on {@code day}: the credits up to then, less everything used up to then. Leave already
     * booked for later keeps its days, so the answer is the smallest amount left on that day or on any later day of
     * use.
     */
    public static BigDecimal left(Collection<Move> credits, Collection<Move> uses, LocalDate day) {
        var dates = new ArrayList<LocalDate>(List.of(day));
        uses.stream().map(Move::date).filter(d -> d.isAfter(day)).distinct().forEach(dates::add);
        return dates.stream().map(d -> until(credits, d).subtract(until(uses, d))).min(BigDecimal::compareTo).orElseThrow();
    }

    /**
     * {@link #left(Collection, Collection, LocalDate)} when {@code credits} also contains the loss of carried days that
     * expire. Such days can still be used up to their last day, although leave booked for later does not have them.
     */
    public static BigDecimal left(Collection<Move> credits, Collection<Move> uses, LocalDate day, Expiring expiring) {
        if (expiring == null || expiring.days().signum() == 0 || day.isAfter(expiring.until())) {
            return left(credits, uses, day);
        }
        var dates = new ArrayList<LocalDate>(List.of(day));
        uses.stream().map(Move::date).filter(d -> d.isAfter(day)).distinct().forEach(dates::add);
        return dates.stream().map(d -> {
            var then = until(credits, d).subtract(until(uses, d));
            return d.isAfter(expiring.until()) && then.signum() >= 0 ? then.add(expiring.days()) : then;
        }).min(BigDecimal::compareTo).orElseThrow();
    }

    /** The first day of use, from {@code from} on, on which the balance goes further below zero than allowed. */
    public static Optional<LocalDate> firstShort(Collection<Move> credits, Collection<Move> uses, BigDecimal belowZero,
            LocalDate from) {
        return uses.stream().map(Move::date).filter(d -> !d.isBefore(from)).distinct().sorted()
                .filter(d -> until(credits, d).add(belowZero).compareTo(until(uses, d)) < 0).findFirst();
    }

    public static BigDecimal sum(Collection<Move> moves) {
        return moves.stream().map(Move::days).reduce(NONE, BigDecimal::add);
    }

    private static BigDecimal until(Collection<Move> moves, LocalDate day) {
        return sum(moves.stream().filter(m -> !m.date().isAfter(day)).toList());
    }
}

package ai.coyot.hr.leave.domain;

import ai.coyot.hr.leave.domain.LeaveDays.Move;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The arithmetic of compensatory off, with no database. Every day earned has its own last day; a day off uses the
 * earned day that expires first. See docs/specs/2.6-part-3-comp-off-optional-holidays-calendar.md.
 */
public final class CompOff {

    /** Days earned by work on {@code worked}, usable up to and including {@code until}. */
    public record Earned(LocalDate worked, BigDecimal days, LocalDate until, boolean byHr) {
    }

    /** What became of days earned. {@code left}: not used; they are lost once {@code until} is over. */
    public record Lot(Earned earned, BigDecimal used, BigDecimal left) {

        public boolean over(LocalDate today) {
            return earned.until().isBefore(today);
        }
    }

    /**
     * @param lots oldest work first
     * @param owed days used that nothing covers yet, for example because the work was cancelled afterwards; the next
     *             days earned fill them
     * @param missing the days that were not covered on their date, also those filled later
     */
    public record Standing(List<Lot> lots, BigDecimal owed, TreeMap<LocalDate, BigDecimal> missing) {

        /** What can still be used from {@code today} on; below zero when more was used than earned. */
        public BigDecimal available(LocalDate today) {
            return usable(today).stream().map(Lot::left).reduce(LeaveDays.NONE, BigDecimal::add).subtract(owed);
        }

        /** The earned days with something left, the first to expire on top. */
        public List<Lot> usable(LocalDate today) {
            return lots.stream().filter(l -> l.left().signum() > 0 && !l.over(today))
                    .sorted(Comparator.comparing((Lot l) -> l.earned().until())).toList();
        }

        /** The first date on which less is covered than in {@code before}; empty when nothing got worse. */
        public Optional<LocalDate> worseThan(Standing before) {
            var dates = new TreeSet<>(missing.keySet());
            dates.addAll(before.missing().keySet());
            var more = BigDecimal.ZERO;
            for (var date : dates) {
                more = more.add(missing.getOrDefault(date, BigDecimal.ZERO)).subtract(before.missing().getOrDefault(date, BigDecimal.ZERO));
                if (more.signum() > 0) {
                    return Optional.of(date);
                }
            }
            return Optional.empty();
        }
    }

    private CompOff() {
    }

    /** Goes through the dates in order: days earned first fill what is owed, days used take what expires first. */
    public static Standing work(Collection<Earned> earned, Collection<Move> uses) {
        var all = earned.stream().sorted(Comparator.comparing(Earned::worked).thenComparing(Earned::until)).toList();
        var left = new BigDecimal[all.size()];
        var dates = new TreeSet<LocalDate>();
        all.forEach(e -> dates.add(e.worked()));
        uses.forEach(u -> dates.add(u.date()));
        var owed = LeaveDays.NONE;
        var missing = new TreeMap<LocalDate, BigDecimal>();
        for (var date : dates) {
            for (var i = 0; i < left.length; i++) {
                if (all.get(i).worked().equals(date)) {
                    var fills = owed.min(all.get(i).days());
                    owed = owed.subtract(fills);
                    left[i] = all.get(i).days().subtract(fills);
                }
            }
            var needed = LeaveDays.sum(uses.stream().filter(u -> u.date().equals(date)).toList());
            while (needed.signum() > 0) {
                var next = -1;
                for (var i = 0; i < left.length; i++) {
                    if (left[i] != null && left[i].signum() > 0 && !all.get(i).until().isBefore(date)
                            && (next < 0 || all.get(i).until().isBefore(all.get(next).until()))) {
                        next = i;
                    }
                }
                if (next < 0) {
                    owed = owed.add(needed);
                    missing.put(date, needed);
                    break;
                }
                var taken = needed.min(left[next]);
                left[next] = left[next].subtract(taken);
                needed = needed.subtract(taken);
            }
        }
        var lots = new ArrayList<Lot>();
        for (var i = 0; i < left.length; i++) {
            lots.add(new Lot(all.get(i), all.get(i).days().subtract(left[i]), left[i]));
        }
        return new Standing(lots, owed, missing);
    }
}

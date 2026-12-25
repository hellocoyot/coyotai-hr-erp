package ai.coyot.hr.attendance.application;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Function;

/**
 * Which business day a punch counts for (owner's decision, 2026-12-25). It is the day the punch happened on the branch's
 * clock, except:
 * <ul>
 * <li>A punch-out closes the shift the person is still in. After a shift that runs past midnight: up to
 * {@link #AFTER_NIGHT_SHIFT} after its end, also when another shift follows. After any other day: until
 * {@link #AFTER_OTHER_SHIFTS} the next morning, or until the next shift starts when that is sooner.</li>
 * <li>A punch-in up to {@link #BEFORE_SHIFT} before the next shift starts is for that shift, also just before midnight.
 * Any other punch-in in the hours after a night shift still counts for the night.</li>
 * </ul>
 * A weekly off counts as a night only when the person punched in for it. Later than these limits a punch counts for its
 * own date, so the open day shows a missing punch and HR checks it.
 *
 * <p>Days before {@link #FROM} keep the rule they had, also when calculated again.
 */
final class PunchDays {

    /** The first day of this rule. Earlier days keep the old one: only a night shift reached into the next date. */
    static final LocalDate FROM = LocalDate.of(2026, 12, 25);

    /** How long after a night shift ends a punch still counts for the night shift's day. */
    static final Duration AFTER_NIGHT_SHIFT = Duration.ofHours(4);

    /** Until when, the next morning, a punch-out still closes a day whose shift does not run past midnight. */
    static final LocalTime AFTER_OTHER_SHIFTS = LocalTime.of(5, 0);

    /** How long before a shift starts a punch-in is already for that shift. */
    static final Duration BEFORE_SHIFT = Duration.ofHours(2);

    /** On a weekly off, how long before the night shift's start a punch-in is still for that night. */
    static final Duration BEFORE_NIGHT_SHIFT = Duration.ofHours(4);

    /** For someone who is not in (or never punched in): how long after a night shift a punch-out is still the night's when another shift has begun. */
    private static final Duration UNKNOWN_AFTER_NIGHT = Duration.ofHours(1);

    /** A punch on the branch's clock, and the day it counts for. */
    record Stamp(boolean in, LocalDateTime at, LocalDate day) {
    }

    private PunchDays() {
    }

    /**
     * @param in a punch-in, or else a punch-out
     * @param at the punch on the branch's clock
     * @param calendar the person's days
     * @param before the person's earlier punches with the days they count for, oldest first (the last two days are enough)
     */
    static LocalDate dayOf(boolean in, LocalDateTime at, Function<LocalDate, WorkCalendar.WorkDay> calendar,
            List<Stamp> before) {
        var old = at.toLocalDate().isAfter(FROM) ? null : oldDayOf(at, calendar, before);
        if (old != null && (old.isBefore(FROM) || at.toLocalDate().isBefore(FROM))) {
            return old;
        }
        var day = in ? dayOfIn(at, calendar, before) : dayOfOut(at, calendar, before);
        return day.isBefore(FROM) ? old : day;
    }

    /** The rule of the days before {@link #FROM}: the same for a punch-in and a punch-out. */
    private static LocalDate oldDayOf(LocalDateTime at, Function<LocalDate, WorkCalendar.WorkDay> calendar, List<Stamp> before) {
        var date = at.toLocalDate();
        var yesterday = calendar.apply(date.minusDays(1));
        return isNight(yesterday, before) && !at.isAfter(oldLastOfNight(yesterday, calendar.apply(date))) ? yesterday.date() : date;
    }

    /** Four hours after the night's end, or half way to the next shift when that starts sooner. */
    private static LocalDateTime oldLastOfNight(WorkCalendar.WorkDay day, WorkCalendar.WorkDay next) {
        var end = day.date().plusDays(1).atTime(day.shift().endTime());
        var limit = end.plus(AFTER_NIGHT_SHIFT);
        var start = start(next);
        if (start != null && !start.isAfter(end)) {
            return end;
        }
        return start != null && start.isBefore(limit) ? end.plus(Duration.between(end, start).dividedBy(2)) : limit;
    }

    private static LocalDate dayOfIn(LocalDateTime at, Function<LocalDate, WorkCalendar.WorkDay> calendar, List<Stamp> before) {
        var date = at.toLocalDate();
        var yesterday = calendar.apply(date.minusDays(1));
        var today = calendar.apply(date);
        if (isNight(yesterday, before) && !at.isAfter(lastInOfNight(yesterday, today))) {
            return date.minusDays(1);
        }
        // Only a shift that starts within two hours after midnight can be meant before midnight.
        if (!at.isBefore(date.plusDays(1).atStartOfDay().minus(BEFORE_SHIFT))) {
            var start = start(calendar.apply(date.plusDays(1)));
            if (start != null && !at.isBefore(start.minus(BEFORE_SHIFT)) && doneWith(today, at, before)) {
                return date.plusDays(1);
            }
        }
        return date;
    }

    private static LocalDate dayOfOut(LocalDateTime at, Function<LocalDate, WorkCalendar.WorkDay> calendar, List<Stamp> before) {
        var date = at.toLocalDate();
        if (!before.isEmpty() && !before.getLast().day().isBefore(date)) {
            return before.getLast().day(); // in, or already out, for this day (or for the shift that starts at midnight)
        }
        var yesterday = calendar.apply(date.minusDays(1));
        if (yesterday.locationId() == null) {
            return date; // not employed yet
        }
        var today = calendar.apply(date);
        var known = before.stream().anyMatch(p -> p.day().equals(yesterday.date()));
        if (!known && (yesterday.kind() == WorkCalendar.Kind.WEEKLY_OFF
                || yesterday.kind() == WorkCalendar.Kind.HOLIDAY && nightShift(yesterday) == null)) {
            return date; // nothing says the person worked on the day off
        }
        var last = lastOut(yesterday, today, before);
        var start = start(today);
        var stillIn = known && before.getLast().in();
        if (!stillIn && start != null && nightShift(yesterday) != null) {
            var night = date.atTime(nightShift(yesterday).endTime()).plus(UNKNOWN_AFTER_NIGHT);
            var line = start.isAfter(night) ? start : night;
            last = line.isBefore(last) ? line : last;
        }
        return at.isAfter(last) ? date : date.minusDays(1);
    }

    /** The last moment a punch-out still closes {@code day} for someone who is still in. */
    static LocalDateTime lastOut(WorkCalendar.WorkDay day, WorkCalendar.WorkDay next, List<Stamp> punches) {
        var morning = day.date().plusDays(1);
        if (isNight(day, punches)) {
            return morning.atTime(day.shift().endTime()).plus(AFTER_NIGHT_SHIFT);
        }
        if (day.date().isBefore(FROM)) {
            return morning.atStartOfDay().minusNanos(1);
        }
        var limit = morning.atTime(AFTER_OTHER_SHIFTS);
        var start = next.kind() == WorkCalendar.Kind.WORKING ? start(next) : null;
        return start != null && start.isBefore(limit) ? start : limit;
    }

    /** The last moment after a night shift that a punch-in is still for the night, not for the next shift. */
    private static LocalDateTime lastInOfNight(WorkCalendar.WorkDay day, WorkCalendar.WorkDay next) {
        var limit = day.date().plusDays(1).atTime(day.shift().endTime()).plus(AFTER_NIGHT_SHIFT);
        var start = start(next);
        var early = start == null ? limit : start.minus(BEFORE_SHIFT).minusNanos(1);
        return early.isBefore(limit) ? early : limit;
    }

    /** Whether nothing more of today's shift is to come: a day off, the shift is over, or the person has punched out. */
    private static boolean doneWith(WorkCalendar.WorkDay today, LocalDateTime at, List<Stamp> before) {
        var shift = today.shift();
        if (today.kind() != WorkCalendar.Kind.WORKING || shift == null || shift.flexible()) {
            return true;
        }
        var end = (shift.crossesMidnight() ? today.date().plusDays(1) : today.date()).atTime(shift.endTime());
        return !at.isBefore(end) || !before.isEmpty() && before.getLast().day().equals(today.date()) && !before.getLast().in();
    }

    /** Whether the day is a night: a shift past midnight, on a weekly off only for someone who came in for it. */
    private static boolean isNight(WorkCalendar.WorkDay day, List<Stamp> punches) {
        var night = nightShift(day);
        return night != null && (day.kind() != WorkCalendar.Kind.WEEKLY_OFF || punches.stream()
                .anyMatch(p -> p.in() && p.day().equals(day.date()) && cameInForTheNight(day.date(), night, p.at())));
    }

    /**
     * The day's shift when it runs past midnight, so a time on the next date can still count for this day; else
     * {@code null}. On a weekly off it only does so for someone who {@link #cameInForTheNight came in for the night}.
     */
    static WorkCalendar.ShiftRules nightShift(WorkCalendar.WorkDay day) {
        var shift = day.shift();
        return shift == null || shift.flexible() || !shift.crossesMidnight() ? null : shift;
    }

    /** Whether a punch-in on this day is for its night shift: at most {@link #BEFORE_NIGHT_SHIFT} before the start, or later. */
    static boolean cameInForTheNight(LocalDate date, WorkCalendar.ShiftRules night, LocalDateTime punchIn) {
        return !punchIn.isBefore(date.atTime(night.startTime()).minus(BEFORE_NIGHT_SHIFT));
    }

    // ----- a time typed for a day -----

    /**
     * For a time typed for a day: up to this clock time it means the next morning, after it the day itself. Never
     * reaches the shift's own start. {@code null} when a time after midnight cannot be this day's.
     *
     * @param next the next calendar day
     */
    static LocalTime nextMorningUntil(boolean in, WorkCalendar.WorkDay day, WorkCalendar.WorkDay next) {
        var morning = day.date().plusDays(1);
        var night = nightShift(day);
        var old = day.date().isBefore(FROM);
        if (night == null && (in || old)) {
            return null;
        }
        var last = old ? oldLastOfNight(day, next) : in ? lastInOfNight(day, next)
                : night != null ? morning.atTime(night.endTime()).plus(AFTER_NIGHT_SHIFT) : lastOut(day, next, List.of());
        if (day.shift() != null && !day.shift().flexible()) {
            var beforeStart = morning.atTime(day.shift().startTime()).minusMinutes(1);
            last = last.isBefore(beforeStart) ? last : beforeStart;
        }
        return last.toLocalDate().isBefore(morning) ? null : last.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    }

    /** From this clock time on, a punch-in typed for a day whose shift starts just after midnight is the evening before; else {@code null}. */
    static LocalTime eveningBeforeFrom(WorkCalendar.WorkDay day) {
        var start = start(day);
        return start == null || !day.date().isAfter(FROM) || !start.minus(BEFORE_SHIFT).toLocalDate().isBefore(day.date()) ? null
                : start.minus(BEFORE_SHIFT).toLocalTime();
    }

    /** When the day's shift starts; {@code null} without fixed hours. */
    private static LocalDateTime start(WorkCalendar.WorkDay day) {
        var shift = day.shift();
        return shift == null || shift.flexible() ? null : day.date().atTime(shift.startTime());
    }
}

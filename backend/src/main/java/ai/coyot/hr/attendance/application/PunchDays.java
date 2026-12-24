package ai.coyot.hr.attendance.application;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;

/**
 * Which business day a punch counts for. It is the day the punch happened on the branch's clock, except in the hours
 * after a night shift that crossed midnight: that shift belongs to the day it started, so a punch before its end plus
 * {@link #AFTER_NIGHT_SHIFT} still counts for the day before. When the day's own shift starts before that, the line is
 * drawn half way between the night shift's end and the day's shift start. A weekly off counts as such a night only when
 * the person punched in for it; otherwise a punch the next morning belongs to the next day.
 */
final class PunchDays {

    /** How long after a night shift ends a punch still counts for the night shift's day. */
    static final Duration AFTER_NIGHT_SHIFT = Duration.ofHours(4);

    /** On a weekly off, how long before the night shift's start a punch-in is still for that night. */
    static final Duration BEFORE_NIGHT_SHIFT = Duration.ofHours(4);

    private PunchDays() {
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

    /**
     * @param local the punch on the branch's clock
     * @param previous the shift of the day before, if it crosses midnight (otherwise {@code null})
     * @param today the shift of the punch's own calendar day (fixed hours), or {@code null}
     */
    static LocalDate businessDate(LocalDateTime local, WorkCalendar.ShiftRules previous, WorkCalendar.ShiftRules today) {
        var date = local.toLocalDate();
        if (previous == null || !previous.crossesMidnight() || previous.flexible()) {
            return date;
        }
        return local.isAfter(lastOfNight(date, previous, today)) ? date : date.minusDays(1);
    }

    /**
     * For a time typed for a night shift's day: up to this clock time it means the next morning, after it the day itself.
     * Never reaches the shift's own start.
     *
     * @param date the day the night shift starts
     * @param nextDay the shift of the next calendar day, or {@code null}
     */
    static LocalTime nextMorningUntil(LocalDate date, WorkCalendar.ShiftRules night, WorkCalendar.ShiftRules nextDay) {
        var last = lastOfNight(date.plusDays(1), night, nextDay);
        var beforeStart = date.plusDays(1).atTime(night.startTime()).minusMinutes(1);
        return (last.isBefore(beforeStart) ? last : beforeStart).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    }

    /** The last moment on {@code date} that still counts for the night shift that started the day before. */
    private static LocalDateTime lastOfNight(LocalDate date, WorkCalendar.ShiftRules previous, WorkCalendar.ShiftRules today) {
        var end = date.atTime(previous.endTime());
        var limit = end.plus(AFTER_NIGHT_SHIFT);
        if (today != null && !today.flexible()) {
            var start = date.atTime(today.startTime());
            if (!start.isAfter(end)) {
                limit = end;
            } else if (start.isBefore(limit)) {
                limit = end.plus(Duration.between(end, start).dividedBy(2));
            }
        }
        return limit;
    }
}

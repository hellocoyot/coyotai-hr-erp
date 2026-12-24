package ai.coyot.hr.attendance.application;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Which business day a punch counts for. It is the day the punch happened on the branch's clock, except in the hours
 * after a night shift that crossed midnight: that shift belongs to the day it started, so a punch before its end plus
 * {@link #AFTER_NIGHT_SHIFT} still counts for the day before. When the day's own shift starts before that, the line is
 * drawn half way between the night shift's end and the day's shift start.
 */
final class PunchDays {

    /** How long after a night shift ends a punch still counts for the night shift's day. */
    static final Duration AFTER_NIGHT_SHIFT = Duration.ofHours(4);

    private PunchDays() {
    }

    /** The day's shift when it runs past midnight, so a time on the next date can still count for this day; else {@code null}. */
    static WorkCalendar.ShiftRules nightShift(WorkCalendar.WorkDay day) {
        var shift = day.shift();
        return day.kind() == WorkCalendar.Kind.WEEKLY_OFF || shift == null || shift.flexible() || !shift.crossesMidnight()
                ? null : shift;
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
        return local.isAfter(limit) ? date : date.minusDays(1);
    }
}

package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.time.ZoneId;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tells the leave module on which weekly offs and holidays a person worked, for compensatory off. Only what counts: approved work, or work that needs no approval. */
@Service
@Transactional(readOnly = true)
public class DaysOffWorked {

    /** A weekly off or holiday with work on it, and the hours that make a full and a half day in that day's shift. */
    public record Worked(LocalDate date, int workedMinutes, int fullDayMinutes, int halfDayMinutes) {
    }

    private final AttendanceDayRepository days;
    private final WorkCalendar calendar;
    private final AttendanceRules rules;
    private final OrganizationLookup organization;
    private final Clock clock;

    DaysOffWorked(AttendanceDayRepository days, WorkCalendar calendar, AttendanceRules rules,
            OrganizationLookup organization, Clock clock) {
        this.organization = organization;
        this.clock = clock;
        this.rules = rules;
        this.days = days;
        this.calendar = calendar;
    }

    /** Oldest first. A day without a shift is left out: nothing says what a full day is. No permission check. */
    public List<Worked> between(UUID employeeId, LocalDate from, LocalDate to) {
        var ruleOf = rules.byDay();
        var found = days.findByEmployeeIdAndWorkedOnOffDayTrueAndWorkDateBetweenOrderByWorkDateAsc(employeeId, from, to).stream()
                .filter(d -> d.getDayOffStatus() == AttendanceDay.OvertimeStatus.APPROVED
                        // Not sent for approval: it needs none, or the day is not over yet.
                        || (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.NONE
                                && !ruleOf.apply(d.getWorkDate()).dayOffNeedsApproval())).toList();
        var shifts = calendarOf(employeeId, found.stream().map(AttendanceDay::getWorkDate).toList());
        var out = new ArrayList<Worked>();
        for (var d : found) {
            var day = shifts.get(d.getWorkDate());
            var shift = day.shift();
            // Until the day is over the person may still go on working.
            if (shift != null && (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.APPROVED || over(day))) {
                out.add(new Worked(d.getWorkDate(), d.getWorkedMinutes(), shift.fullDayMinutes(), shift.halfDayMinutes()));
            }
        }
        return out;
    }

    /** The calendar of these days (oldest first), read in as few stretches as the calendar allows. */
    private Map<LocalDate, WorkCalendar.WorkDay> calendarOf(UUID employeeId, List<LocalDate> dates) {
        var out = new HashMap<LocalDate, WorkCalendar.WorkDay>();
        for (var i = 0; i < dates.size(); ) {
            var end = dates.get(i).plusDays(WorkCalendar.MOST_DAYS);
            var last = i;
            while (last + 1 < dates.size() && !dates.get(last + 1).isAfter(end)) {
                last++;
            }
            calendar.days(employeeId, dates.get(i), dates.get(last)).forEach(d -> out.put(d.date(), d));
            i = last + 1;
        }
        return out;
    }

    /** Whether somebody still has to decide about work on this day off. No permission check. */
    public boolean waits(UUID employeeId, LocalDate date) {
        return days.findByEmployeeIdAndWorkDate(employeeId, date)
                .filter(d -> d.getDayOffStatus() == AttendanceDay.OvertimeStatus.PENDING).isPresent();
    }

    private boolean over(WorkCalendar.WorkDay day) {
        return day.locationId() != null && organization.timeZoneOf(day.locationId())
                .map(zone -> DailyAttendance.closed(day, ZoneId.of(zone), clock.instant())).orElse(false);
    }
}

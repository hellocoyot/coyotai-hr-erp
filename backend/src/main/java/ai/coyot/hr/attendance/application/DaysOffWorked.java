package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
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
    private final ExtraShiftRepository extraWork;
    private final WorkCalendar calendar;
    private final AttendanceRules rules;
    private final OrganizationLookup organization;
    private final Clock clock;

    DaysOffWorked(AttendanceDayRepository days, ExtraShiftRepository extraWork, WorkCalendar calendar, AttendanceRules rules,
            OrganizationLookup organization, Clock clock) {
        this.organization = organization;
        this.clock = clock;
        this.rules = rules;
        this.days = days;
        this.extraWork = extraWork;
        this.calendar = calendar;
    }

    /** Oldest first. A day without a shift is left out: nothing says what a full day is. No permission check. */
    public List<Worked> between(UUID employeeId, LocalDate from, LocalDate to) {
        var ruleOf = rules.byDay();
        var found = days.findByEmployeeIdAndWorkedOnOffDayTrueAndWorkDateBetweenOrderByWorkDateAsc(employeeId, from, to).stream()
                .filter(d -> d.getDayOffStatus() == AttendanceDay.OvertimeStatus.APPROVED
                        // Not sent for approval: it needs none, or the day is not over yet. Later work must have been asked for.
                        || (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.NONE
                                && d.getWorkDate().isBefore(DayCalculator.PLANNED_WORK_FROM)
                                && !ruleOf.apply(d.getWorkDate()).dayOffNeedsApproval())).toList();
        var asked = extraWork.agreed(employeeId, from, to).stream().filter(e -> e.getKind() == ExtraShift.Kind.DAY_OFF
                && e.getApprovalStatus() == AttendanceDay.OvertimeStatus.APPROVED && e.getBenefit().compOff()).toList();
        var shifts = calendarOf(employeeId, java.util.stream.Stream.concat(found.stream().map(AttendanceDay::getWorkDate),
                asked.stream().map(ExtraShift::getWorkDate)).distinct().sorted().toList());
        var minutes = new java.util.TreeMap<LocalDate, Integer>();
        for (var d : found) {
            var day = shifts.get(d.getWorkDate());
            // Until the day is over the person may still go on working.
            if (day.shift() != null && (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.APPROVED || over(day))) {
                minutes.merge(d.getWorkDate(), d.getWorkedMinutes(), Integer::sum);
            }
        }
        for (var e : asked) {
            var shift = shifts.get(e.getWorkDate()).shift();
            if (shift != null) {
                // Coming a little late within the grace does not cost the full day, as on a working day.
                var least = e.getPart() == ExtraShift.Part.FULL ? shift.fullDayMinutes()
                        : e.getPart() == ExtraShift.Part.HALF ? shift.halfDayMinutes() : 0;
                minutes.merge(e.getWorkDate(), Math.max(least, e.getCountedMinutes()), Integer::sum);
            }
        }
        var out = new ArrayList<Worked>();
        minutes.forEach((date, worked) -> {
            var shift = shifts.get(date).shift();
            out.add(new Worked(date, worked, shift.fullDayMinutes(), shift.halfDayMinutes()));
        });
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
                .filter(d -> d.getDayOffStatus() == AttendanceDay.OvertimeStatus.PENDING).isPresent()
                || extraWork.agreed(employeeId, date, date).stream().anyMatch(e -> e.getKind() == ExtraShift.Kind.DAY_OFF
                        && e.getBenefit().compOff() && e.getApprovalStatus() == AttendanceDay.OvertimeStatus.PENDING);
    }

    private boolean over(WorkCalendar.WorkDay day) {
        return day.locationId() != null && organization.timeZoneOf(day.locationId())
                .map(zone -> DailyAttendance.closed(day, ZoneId.of(zone), clock.instant())).orElse(false);
    }
}

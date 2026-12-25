package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import java.time.LocalDate;
import java.util.List;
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

    DaysOffWorked(AttendanceDayRepository days, WorkCalendar calendar, AttendanceRules rules) {
        this.rules = rules;
        this.days = days;
        this.calendar = calendar;
    }

    /** Oldest first. A day without a shift is left out: nothing says what a full day is. No permission check. */
    public List<Worked> between(UUID employeeId, LocalDate from, LocalDate to) {
        var ruleOf = rules.byDay();
        return days.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(employeeId, from, to).stream()
                .filter(AttendanceDay::isWorkedOnOffDay)
                .filter(d -> d.getDayOffStatus() == AttendanceDay.OvertimeStatus.APPROVED
                        // Not sent for approval: it needs none, or the day is not over yet.
                        || (d.getDayOffStatus() == AttendanceDay.OvertimeStatus.NONE
                                && !ruleOf.apply(d.getWorkDate()).dayOffNeedsApproval()))
                .flatMap(d -> {
                    var shift = calendar.day(employeeId, d.getWorkDate()).shift();
                    return shift == null ? java.util.stream.Stream.<Worked>empty()
                            : java.util.stream.Stream.of(new Worked(d.getWorkDate(), d.getWorkedMinutes(),
                                    shift.fullDayMinutes(), shift.halfDayMinutes()));
                }).toList();
    }
}

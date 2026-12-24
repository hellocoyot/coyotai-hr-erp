package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.organization.application.OrganizationException;
import ai.coyot.hr.organization.application.WeeklyOffsChanged;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * A holiday or weekly-off change reaches the days already calculated. It runs inside the change's own transaction, so a
 * change that would alter a locked day is refused as a whole.
 */
@Component
class CalendarChanges {

    private final AttendanceDayRepository days;
    private final AttendanceLocks locks;
    private final DailyAttendance daily;

    CalendarChanges(AttendanceDayRepository days, AttendanceLocks locks, DailyAttendance daily) {
        this.days = days;
        this.locks = locks;
        this.daily = daily;
    }

    @EventListener
    void holidays(HolidaysChanged change) {
        var rows = change.dates().stream().flatMap(date -> days.findByWorkDate(date).stream())
                .filter(d -> change.branchIds().contains(d.getLocationId())).toList();
        if (rows.stream().anyMatch(this::locked)) {
            throw new AttendanceException("month.locked");
        }
        rows.forEach(d -> daily.recalculate(d.getEmployeeId(), d.getWorkDate(), d.getWorkDate()));
    }

    @EventListener
    void weeklyOffs(WeeklyOffsChanged change) {
        var rows = days.findByLocationIdAndWorkDateGreaterThanEqual(change.locationId(), change.from());
        if (rows.stream().anyMatch(this::locked)) {
            throw new OrganizationException("weeklyoff.month-locked");
        }
        rows.stream().map(AttendanceDay::getEmployeeId).distinct()
                .forEach(id -> daily.recalculateFrom(id, change.from()));
    }

    private boolean locked(AttendanceDay day) {
        return locks.isLockedFor(day.getEmployeeId(), day.getWorkDate());
    }
}

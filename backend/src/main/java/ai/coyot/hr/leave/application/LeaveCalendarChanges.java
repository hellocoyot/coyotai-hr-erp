package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.HolidaysChanged;
import ai.coyot.hr.attendance.application.PersonCalendarChanged;
import ai.coyot.hr.employee.application.JobChanged;
import ai.coyot.hr.organization.application.WeeklyOffsChanged;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** A change of holidays, weekly offs or a job reaches the leave already asked for, inside the same transaction. */
@Component
class LeaveCalendarChanges {

    private final LeaveRequests requests;

    LeaveCalendarChanges(LeaveRequests requests) {
        this.requests = requests;
    }

    @EventListener
    void holidays(HolidaysChanged change) {
        requests.recountOn(change.dates());
    }

    @EventListener
    void weeklyOffs(WeeklyOffsChanged change) {
        requests.recountFrom(change.from());
    }

    @EventListener
    void own(PersonCalendarChanged change) {
        requests.recount(change.employeeId(), change.from());
    }

    @EventListener
    void job(JobChanged change) {
        requests.recount(change.employeeId(), change.from());
    }
}

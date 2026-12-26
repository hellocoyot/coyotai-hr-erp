package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.DailyAttendance;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * One task at a time for one person, until the transaction ends: two requests sent together cannot both use the last
 * day. It is the same turn that attendance takes, so the two never wait for each other.
 */
@Component
class PersonTurn {

    private final DailyAttendance attendance;

    PersonTurn(DailyAttendance attendance) {
        this.attendance = attendance;
    }

    void take(UUID employeeId) {
        attendance.oneAtATime(employeeId);
    }
}

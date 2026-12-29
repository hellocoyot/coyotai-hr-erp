package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeeWeeklyOffs;
import ai.coyot.hr.attendance.infrastructure.EmployeeWeeklyOffsRepository;
import ai.coyot.hr.organization.application.WeeklyOffHistory;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/** Reads what is set for one person rather than for the branch: own weekly offs. */
@Component
class PersonalTime {

    private final EmployeeWeeklyOffsRepository weeklyOffs;

    PersonalTime(EmployeeWeeklyOffsRepository weeklyOffs) {
        this.weeklyOffs = weeklyOffs;
    }

    /** The person's own weekly offs on each day; null where the branch's count. */
    Function<LocalDate, List<WeeklyOffHistory.Rule>> weeklyOffs(UUID employeeId) {
        return offsOn(weeklyOffs.findByEmployeeIdOrderByValidFromAsc(employeeId));
    }

    private static Function<LocalDate, List<WeeklyOffHistory.Rule>> offsOn(List<EmployeeWeeklyOffs> oldestFirst) {
        return date -> {
            var row = oldestFirst.stream().filter(r -> !r.getValidFrom().isAfter(date)).reduce((a, b) -> b);
            return row.isEmpty() ? null : row.get().getRules();
        };
    }
}

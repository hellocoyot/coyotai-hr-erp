package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeeWeeklyOffs;
import ai.coyot.hr.attendance.infrastructure.EmployeeWeeklyOffsRepository;
import ai.coyot.hr.organization.application.WeeklyOffHistory;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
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

    /** The same for several people: null where the branch's weekly offs count. */
    BiFunction<UUID, LocalDate, List<WeeklyOffHistory.Rule>> weeklyOffs(Collection<UUID> employeeIds) {
        var byPerson = weeklyOffs.findByEmployeeIdInOrderByValidFromAsc(employeeIds).stream()
                .collect(Collectors.groupingBy(EmployeeWeeklyOffs::getEmployeeId));
        return (id, date) -> offsOn(byPerson.getOrDefault(id, List.of())).apply(date);
    }

    private static Function<LocalDate, List<WeeklyOffHistory.Rule>> offsOn(List<EmployeeWeeklyOffs> oldestFirst) {
        return date -> {
            var row = oldestFirst.stream().filter(r -> !r.getValidFrom().isAfter(date)).reduce((a, b) -> b);
            return row.isEmpty() ? null : row.get().getRules();
        };
    }
}

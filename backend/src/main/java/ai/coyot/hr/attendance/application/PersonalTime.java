package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeePunching;
import ai.coyot.hr.attendance.domain.EmployeeWeeklyOffs;
import ai.coyot.hr.attendance.infrastructure.EmployeePunchingRepository;
import ai.coyot.hr.attendance.infrastructure.EmployeeWeeklyOffsRepository;
import ai.coyot.hr.organization.application.WeeklyOffHistory;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/** Reads what is set for one person rather than for the branch: own weekly offs, and whether they need to punch. */
@Component
class PersonalTime {

    private final EmployeeWeeklyOffsRepository weeklyOffs;
    private final EmployeePunchingRepository punching;

    PersonalTime(EmployeeWeeklyOffsRepository weeklyOffs, EmployeePunchingRepository punching) {
        this.weeklyOffs = weeklyOffs;
        this.punching = punching;
    }

    /** The person's own weekly offs on each day; null where the branch's count. */
    Function<LocalDate, List<WeeklyOffHistory.Rule>> weeklyOffs(UUID employeeId) {
        return offsOn(weeklyOffs.findByEmployeeIdOrderByValidFromAsc(employeeId));
    }

    /** True on the days the person needs to punch. */
    Predicate<LocalDate> punchNeeded(UUID employeeId) {
        return neededOn(punching.findByEmployeeIdOrderByValidFromAsc(employeeId));
    }

    /** The people among these who have at least one line about punching; everyone else needs to punch. */
    Map<UUID, Predicate<LocalDate>> punchNeeded(Collection<UUID> employeeIds) {
        var rows = new HashMap<UUID, List<EmployeePunching>>();
        punching.findByEmployeeIdInOrderByValidFromAsc(employeeIds)
                .forEach(r -> rows.computeIfAbsent(r.getEmployeeId(), k -> new java.util.ArrayList<>()).add(r));
        var out = new HashMap<UUID, Predicate<LocalDate>>();
        rows.forEach((id, mine) -> out.put(id, neededOn(mine)));
        return out;
    }

    private static Function<LocalDate, List<WeeklyOffHistory.Rule>> offsOn(List<EmployeeWeeklyOffs> oldestFirst) {
        return date -> {
            var row = oldestFirst.stream().filter(r -> !r.getValidFrom().isAfter(date)).reduce((a, b) -> b);
            return row.isEmpty() ? null : row.get().getRules();
        };
    }

    private static Predicate<LocalDate> neededOn(List<EmployeePunching> oldestFirst) {
        return date -> oldestFirst.stream().filter(r -> !r.getValidFrom().isAfter(date)).reduce((a, b) -> b)
                .map(EmployeePunching::isPunchNeeded).orElse(true);
    }
}

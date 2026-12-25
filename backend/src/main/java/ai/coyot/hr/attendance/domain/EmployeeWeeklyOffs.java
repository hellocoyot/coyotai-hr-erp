package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import ai.coyot.hr.organization.application.WeeklyOffHistory.Rule;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** A person's own weekly offs from a date; no pattern means the branch's weekly offs from that date. */
@Audited("Employee weekly offs")
@Entity
@Table(name = "employee_weekly_offs")
public class EmployeeWeeklyOffs extends TimeRecord {

    private UUID employeeId;
    private String pattern;
    private LocalDate validFrom;

    protected EmployeeWeeklyOffs() {
    }

    public EmployeeWeeklyOffs(UUID employeeId, LocalDate validFrom) {
        this.employeeId = employeeId;
        this.validFrom = validFrom;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getValidFrom() { return validFrom; }

    /** Null: the branch's weekly offs. An empty list: no weekly offs. */
    public List<Rule> getRules() {
        if (pattern == null) {
            return null;
        }
        return pattern.isEmpty() ? List.of() : Arrays.stream(pattern.split(";")).map(text -> {
            var part = text.split(":");
            return new Rule(Integer.parseInt(part[0]), Arrays.stream(part[1].split(",")).map(Integer::valueOf).toList(),
                    "H".equals(part[2]));
        }).toList();
    }

    public void setRules(List<Rule> rules) {
        pattern = rules == null ? null : rules.stream().sorted(Comparator.comparingInt(Rule::dayOfWeek))
                .map(r -> r.dayOfWeek() + ":" + r.weeks().stream().distinct().sorted().map(String::valueOf)
                        .collect(Collectors.joining(",")) + ":" + (r.halfDay() ? "H" : "F"))
                .collect(Collectors.joining(";"));
    }
}

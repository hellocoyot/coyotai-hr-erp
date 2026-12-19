package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.tenancy.application.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * People counted per department or per branch. The counts follow the HR dashboard's rules: a person counts under the
 * department and branch of the job that applies today, Total is Active plus On notice, and people who have left
 * are shown in their own column and kept out of Total. People with no job yet are under no line. Each person sees
 * only the employees their own role reaches. The last line is the total.
 */
abstract class HeadcountReport implements ReportDefinition {

    private final EmployeeService employees;
    private final EmployeeJobRepository jobRows;
    private final EmployeeAccess access;
    private final TransactionTemplate transaction;
    final OrganizationLookup organization;
    private final String code;
    private final String label;
    private final String dimensionLabel;
    private final Function<EmployeeJob, UUID> group;
    private final Function<Collection<UUID>, Map<UUID, String>> names;

    HeadcountReport(EmployeeService employees, EmployeeJobRepository jobRows, OrganizationLookup organization,
            EmployeeAccess access, TransactionTemplate transaction, String code, String label, String dimensionLabel,
            Function<EmployeeJob, UUID> group, Function<Collection<UUID>, Map<UUID, String>> names) {
        this.employees = employees;
        this.jobRows = jobRows;
        this.organization = organization;
        this.access = access;
        this.transaction = transaction;
        this.code = code;
        this.label = label;
        this.dimensionLabel = dimensionLabel;
        this.group = group;
        this.names = names;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public Permission permission() {
        return Permission.EMPLOYEE_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("name", dimensionLabel, Type.TEXT, true),
                new Column("total", "Total employees", Type.NUMBER, true),
                new Column("active", "Active", Type.NUMBER, true),
                new Column("onNotice", "On notice", Type.NUMBER, true),
                new Column("exited", "Exited (not in total)", Type.NUMBER, true),
                new Column("share", "Share of total (%)", Type.NUMBER, true));
    }

    /** One line per group, by name. */
    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var department = filters.get("department");
        var branch = filters.get("branch");
        var legalEntity = filters.get("legalEntity");
        var people = employees.forExport(null, null, null, null, Integer.MAX_VALUE);
        var today = access.today();
        return transaction.execute(tx -> {
            var jobs = new HashMap<UUID, EmployeeJob>();
            var ids = people.stream().map(Employee::getId).toList();
            for (var at = 0; at < ids.size(); at += 1000) {
                jobRows.applying(ids.subList(at, Math.min(ids.size(), at + 1000)), today)
                        .forEach(j -> jobs.put(j.getEmployeeId(), j));
            }
            var counts = new HashMap<UUID, long[]>();   // active, on notice, exited
            for (var job : jobs.values()) {
                if (group.apply(job) == null || !same(department, job.getDepartmentId())
                        || !same(branch, job.getLocationId()) || !same(legalEntity, job.getLegalEntityId())) {
                    continue;
                }
                var line = counts.computeIfAbsent(group.apply(job), k -> new long[3]);
                line[switch (job.getEmploymentStatus()) {
                    case ACTIVE -> 0;
                    case ON_NOTICE -> 1;
                    case EXITED -> 2;
                }]++;
            }
            var label = names.apply(new ArrayList<>(counts.keySet()));
            var grand = counts.values().stream().mapToLong(c -> c[0] + c[1]).sum();
            var out = new ArrayList<Map<String, Object>>();
            counts.entrySet().stream()
                    .sorted(Comparator.comparing((Map.Entry<UUID, long[]> e) -> label.getOrDefault(e.getKey(), "").toLowerCase())
                            .thenComparing(Map.Entry::getKey))
                    .forEach(e -> out.add(line(label.getOrDefault(e.getKey(), ""), e.getValue()[0], e.getValue()[1],
                            e.getValue()[2], grand)));
            return out;
        });
    }

    @Override
    public Map<String, Object> totalRow(List<Map<String, Object>> rows) {
        long active = 0;
        long onNotice = 0;
        long exited = 0;
        for (var row : rows) {
            active += (Long) row.get("active");
            onNotice += (Long) row.get("onNotice");
            exited += (Long) row.get("exited");
        }
        return line("Total", active, onNotice, exited, active + onNotice);
    }

    private static Map<String, Object> line(String name, long active, long onNotice, long exited, long grand) {
        var row = new LinkedHashMap<String, Object>();
        row.put("name", name);
        row.put("total", active + onNotice);
        row.put("active", active);
        row.put("onNotice", onNotice);
        row.put("exited", exited);
        row.put("share", grand == 0 ? null : BigDecimal.valueOf(active + onNotice).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(grand), 1, RoundingMode.HALF_UP));
        return row;
    }

    private static boolean same(String chosen, UUID actual) {
        return chosen == null || (actual != null && actual.toString().equals(chosen));
    }

    Filter legalEntityFilter() {
        return new Filter("legalEntity", "Legal company", FilterType.SELECT,
                EmployeeReport.options(organization.legalEntitiesByName()));
    }
}

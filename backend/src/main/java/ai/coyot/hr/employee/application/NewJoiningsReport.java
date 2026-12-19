package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Who joined in a range of dates. With no dates chosen it shows the last 30 days. Newest joiners first. Each person
 * sees only the employees their own role reaches. No pay, ID numbers or bank details.
 */
@Component
class NewJoiningsReport implements ReportDefinition {

    /** Shown when no date is chosen. */
    static final int DEFAULT_DAYS = 30;

    private final EmployeeService employees;
    private final EmployeeJobRepository jobRows;
    private final EmployeeRepository employeeRows;
    private final OrganizationLookup organization;
    private final EmployeeAccess access;
    private final TransactionTemplate transaction;

    NewJoiningsReport(EmployeeService employees, EmployeeJobRepository jobRows, EmployeeRepository employeeRows,
            OrganizationLookup organization, EmployeeAccess access, TransactionTemplate transaction) {
        this.employees = employees;
        this.jobRows = jobRows;
        this.employeeRows = employeeRows;
        this.organization = organization;
        this.access = access;
        this.transaction = transaction;
    }

    @Override
    public String code() {
        return "new-joinings";
    }

    @Override
    public String label() {
        return "New joinings";
    }

    @Override
    public Permission permission() {
        return Permission.EMPLOYEE_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("name", "Employee", Type.TEXT, true),
                new Column("dateOfJoining", "Date of joining", Type.DATE, true),
                new Column("jobTitle", "Job title", Type.TEXT, true),
                new Column("department", "Department", Type.TEXT, true),
                new Column("branch", "Branch", Type.TEXT, true),
                new Column("employmentType", "Employment type", Type.TEXT, true),
                new Column("status", "Employment status", Type.TEXT, true),
                new Column("manager", "Reporting manager (employee number)", Type.TEXT, false),
                new Column("probationEnds", "Probation ends", Type.DATE, false));
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("from", "Joined from (blank: 30 days ago)", FilterType.DATE, List.of()),
                new Filter("to", "Joined up to (blank: today)", FilterType.DATE, List.of()),
                new Filter("department", "Department", FilterType.SELECT, EmployeeReport.options(organization.departmentsByName())),
                new Filter("branch", "Branch", FilterType.SELECT, EmployeeReport.options(organization.branchesByName())),
                new Filter("status", "Employment status", FilterType.SELECT, List.of(
                        new Option("ACTIVE", "Active"), new Option("ON_NOTICE", "On notice"), new Option("EXITED", "Exited"))));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var today = access.today();
        LocalDate from = filters.containsKey("from") ? LocalDate.parse(filters.get("from")) : null;
        LocalDate to = filters.containsKey("to") ? LocalDate.parse(filters.get("to")) : null;
        if (from == null && to == null) {
            from = today.minusDays(DEFAULT_DAYS);
            to = today;
        }
        var start = from;
        var end = to;
        var people = employees.forExport(null, id(filters.get("department")), id(filters.get("branch")),
                filters.containsKey("status") ? EmployeeJob.Status.valueOf(filters.get("status")) : null,
                Integer.MAX_VALUE).stream()
                .filter(e -> e.getDateOfJoining() != null && (start == null || !e.getDateOfJoining().isBefore(start))
                        && (end == null || !e.getDateOfJoining().isAfter(end)))
                .sorted(Comparator.comparing(Employee::getDateOfJoining).reversed()
                        .thenComparing(e -> e.getName().toLowerCase()).thenComparing(Employee::getId))
                .limit(Reports.MAX_ROWS + 1L).toList();
        return transaction.execute(tx -> {
            var jobs = new HashMap<UUID, EmployeeJob>();
            var ids = people.stream().map(Employee::getId).toList();
            for (var at = 0; at < ids.size(); at += 1000) {
                jobRows.applying(ids.subList(at, Math.min(ids.size(), at + 1000)), today)
                        .forEach(j -> jobs.put(j.getEmployeeId(), j));
            }
            var titles = organization.designationNames(jobs.values().stream().map(EmployeeJob::getDesignationId).toList());
            var departments = organization.departmentNames(jobs.values().stream().map(EmployeeJob::getDepartmentId).toList());
            var branches = organization.branchNames(jobs.values().stream().map(EmployeeJob::getLocationId).toList());
            var types = organization.employmentTypeNames(jobs.values().stream().map(EmployeeJob::getEmploymentTypeId).toList());
            var managerIds = jobs.values().stream().map(EmployeeJob::getReportingManagerId).filter(m -> m != null)
                    .distinct().toList();
            var managerNumbers = new HashMap<UUID, String>();
            employeeRows.findAllById(managerIds).forEach(m -> managerNumbers.put(m.getId(), m.getEmployeeNumber()));
            var out = new ArrayList<Map<String, Object>>();
            for (var e : people) {
                var job = jobs.get(e.getId());
                var row = new LinkedHashMap<String, Object>();
                row.put("employeeNumber", e.getEmployeeNumber());
                row.put("name", e.getName());
                row.put("dateOfJoining", e.getDateOfJoining());
                if (job != null) {
                    row.put("jobTitle", titles.get(job.getDesignationId()));
                    row.put("department", departments.get(job.getDepartmentId()));
                    row.put("branch", branches.get(job.getLocationId()));
                    row.put("employmentType", types.get(job.getEmploymentTypeId()));
                    row.put("status", EmployeeReport.words(job.getEmploymentStatus()));
                    row.put("manager", job.getReportingManagerId() == null ? null : managerNumbers.get(job.getReportingManagerId()));
                    row.put("probationEnds", JobDates.probationEnd(e, job));
                }
                out.add(row);
            }
            return out;
        });
    }

    private static UUID id(String text) {
        return text == null ? null : UUID.fromString(text);
    }
}

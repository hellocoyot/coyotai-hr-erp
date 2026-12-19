package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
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
 * The employee list as an Excel or CSV file. It has the same columns as the import file (plus the employee number
 * and status), so a downloaded file can be corrected and imported again. ID numbers, bank accounts and pay are never
 * in it. Each person sees only the employees their own role reaches.
 */
@Component
class EmployeeReport implements ReportDefinition {

    private final EmployeeService employees;
    private final EmployeeJobRepository jobRows;
    private final EmployeeRepository employeeRows;
    private final OrganizationLookup organization;
    private final EmployeeAccess access;
    private final TransactionTemplate transaction;

    EmployeeReport(EmployeeService employees, EmployeeJobRepository jobRows, EmployeeRepository employeeRows,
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
        return "employees";
    }

    @Override
    public String label() {
        return "Employees";
    }

    @Override
    public Permission permission() {
        return Permission.EMPLOYEE_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("firstName", EmployeeImport.FIRST, Type.TEXT, true),
                new Column("middleName", EmployeeImport.MIDDLE, Type.TEXT, true),
                new Column("lastName", EmployeeImport.LAST, Type.TEXT, true),
                new Column("workEmail", EmployeeImport.WORK_EMAIL, Type.TEXT, true),
                new Column("personalEmail", EmployeeImport.PERSONAL_EMAIL, Type.TEXT, true),
                new Column("dateOfBirth", EmployeeImport.BIRTH, Type.DATE, true),
                new Column("gender", EmployeeImport.GENDER, Type.TEXT, true),
                new Column("phone", EmployeeImport.PHONE, Type.TEXT, true),
                new Column("address", EmployeeImport.ADDRESS, Type.TEXT, true),
                new Column("bloodGroup", EmployeeImport.BLOOD, Type.TEXT, true),
                new Column("emergencyName", EmployeeImport.EMERGENCY_NAME, Type.TEXT, true),
                new Column("emergencyPhone", EmployeeImport.EMERGENCY_PHONE, Type.TEXT, true),
                new Column("dateOfJoining", EmployeeImport.JOINING, Type.DATE, true),
                new Column("jobTitle", EmployeeImport.TITLE, Type.TEXT, true),
                new Column("department", EmployeeImport.DEPARTMENT, Type.TEXT, true),
                new Column("branch", EmployeeImport.BRANCH, Type.TEXT, true),
                new Column("employmentType", EmployeeImport.TYPE, Type.TEXT, true),
                new Column("status", EmployeeImport.STATUS, Type.TEXT, true),
                new Column("category", EmployeeImport.CATEGORY, Type.TEXT, true),
                new Column("grade", EmployeeImport.GRADE, Type.TEXT, true),
                new Column("manager", EmployeeImport.MANAGER, Type.TEXT, true),
                new Column("probationMonths", EmployeeImport.PROBATION, Type.NUMBER, true),
                new Column("confirmationDate", EmployeeImport.CONFIRMATION, Type.DATE, true));
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("search", "Name, number or work email contains", FilterType.TEXT, List.of()),
                new Filter("department", "Department", FilterType.SELECT, options(organization.departmentsByName())),
                new Filter("branch", "Branch", FilterType.SELECT, options(organization.branchesByName())),
                new Filter("status", "Employment status", FilterType.SELECT, List.of(
                        new Option("ACTIVE", "Active"), new Option("ON_NOTICE", "On notice"), new Option("EXITED", "Exited"))));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var people = employees.forExport(filters.get("search"), id(filters.get("department")), id(filters.get("branch")),
                filters.containsKey("status") ? EmployeeJob.Status.valueOf(filters.get("status")) : null,
                Reports.MAX_ROWS + 1);
        return transaction.execute(tx -> {
            var ids = people.stream().map(Employee::getId).toList();
            var today = access.today();
            var jobs = new HashMap<UUID, EmployeeJob>();
            for (var from = 0; from < ids.size(); from += 1000) {
                jobRows.applying(ids.subList(from, Math.min(ids.size(), from + 1000)), today)
                        .forEach(j -> jobs.put(j.getEmployeeId(), j));
            }
            var titles = organization.designationNames(jobs.values().stream().map(EmployeeJob::getDesignationId).toList());
            var departments = organization.departmentNames(jobs.values().stream().map(EmployeeJob::getDepartmentId).toList());
            var branches = organization.branchNames(jobs.values().stream().map(EmployeeJob::getLocationId).toList());
            var types = organization.employmentTypeNames(jobs.values().stream().map(EmployeeJob::getEmploymentTypeId).toList());
            var grades = organization.gradeNames(jobs.values().stream().map(EmployeeJob::getGradeId).toList());
            var categories = organization.categoryNames(jobs.values().stream().map(EmployeeJob::getCategoryId).toList());
            var managerIds = jobs.values().stream().map(EmployeeJob::getReportingManagerId).filter(m -> m != null)
                    .distinct().toList();
            var managerNumbers = new HashMap<UUID, String>();
            employeeRows.findAllById(managerIds).forEach(m -> managerNumbers.put(m.getId(), m.getEmployeeNumber()));

            var out = new ArrayList<Map<String, Object>>();
            for (var e : people) {
                var job = jobs.get(e.getId());
                var row = new LinkedHashMap<String, Object>();
                row.put("employeeNumber", e.getEmployeeNumber());
                row.put("firstName", e.getFirstName());
                row.put("middleName", e.getMiddleName());
                row.put("lastName", e.getLastName());
                row.put("workEmail", e.getWorkEmail());
                row.put("personalEmail", e.getPersonalEmail());
                row.put("dateOfBirth", e.getDateOfBirth());
                row.put("gender", words(e.getGender()));
                row.put("phone", e.getContactNumber());
                row.put("address", e.getResidentialAddress());
                row.put("bloodGroup", e.getBloodGroup());
                row.put("emergencyName", e.getEmergencyContactName());
                row.put("emergencyPhone", e.getEmergencyContactPhone());
                row.put("dateOfJoining", e.getDateOfJoining());
                if (job != null) {
                    row.put("jobTitle", titles.get(job.getDesignationId()));
                    row.put("department", departments.get(job.getDepartmentId()));
                    row.put("branch", branches.get(job.getLocationId()));
                    row.put("employmentType", types.get(job.getEmploymentTypeId()));
                    row.put("status", words(job.getEmploymentStatus()));
                    row.put("category", job.getCategoryId() == null ? null : categories.get(job.getCategoryId()));
                    row.put("grade", job.getGradeId() == null ? null : grades.get(job.getGradeId()));
                    row.put("manager", job.getReportingManagerId() == null ? null : managerNumbers.get(job.getReportingManagerId()));
                    row.put("probationMonths", job.getProbationMonths());
                    row.put("confirmationDate", job.getConfirmationDate());
                }
                out.add(row);
            }
            return out;
        });
    }

    private static List<Option> options(Map<String, OrganizationLookup.Entry> entries) {
        return entries.values().stream().sorted(Comparator.comparing(entry -> entry.name().toLowerCase()))
                .map(entry -> new Option(entry.id().toString(), entry.name())).toList();
    }

    private static UUID id(String text) {
        return text == null ? null : UUID.fromString(text);
    }

    /** MALE → "Male", ON_NOTICE → "On notice", PREFER_NOT_TO_SAY → "Prefer not to say". */
    private static String words(Enum<?> value) {
        if (value == null) {
            return null;
        }
        var text = value.name().toLowerCase().replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}

package ai.coyot.hr.employee.application;

import ai.coyot.hr.dataio.ImportException;
import ai.coyot.hr.dataio.ImportKind;
import ai.coyot.hr.employee.domain.Employee.Gender;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.EmployeeJob.Status;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Adds people from an Excel file: one row per person, with the personal details and the first job. The rows follow
 * the same rules as the Add employee form and the Job tab (they use the same services), so an imported person is
 * exactly like one added by hand. ID numbers, bank accounts and pay are not part of the file.
 */
@Component
class EmployeeImport implements ImportKind {

    static final String FIRST = "First name";
    static final String MIDDLE = "Middle name";
    static final String LAST = "Last name";
    static final String WORK_EMAIL = "Work email";
    static final String PERSONAL_EMAIL = "Personal email";
    static final String BIRTH = "Date of birth";
    static final String GENDER = "Gender";
    static final String PHONE = "Phone";
    static final String ADDRESS = "Address";
    static final String BLOOD = "Blood group";
    static final String EMERGENCY_NAME = "Emergency contact name";
    static final String EMERGENCY_PHONE = "Emergency contact phone";
    static final String JOINING = "Date of joining";
    static final String TITLE = "Job title";
    static final String DEPARTMENT = "Department";
    static final String BRANCH = "Branch";
    static final String TYPE = "Employment type";
    static final String STATUS = "Employment status";
    static final String CATEGORY = "Category";
    static final String GRADE = "Grade";
    static final String MANAGER = "Reporting manager";
    static final String PROBATION = "Probation months";
    static final String CONFIRMATION = "Confirmation date";

    private static final List<Column> COLUMNS = List.of(
            new Column(FIRST, true, 100, "First name."),
            new Column(MIDDLE, false, 100, "Optional."),
            new Column(LAST, true, 100, "Last name."),
            new Column(WORK_EMAIL, true, 254, "Used to sign in later. Must not belong to another employee."),
            new Column(PERSONAL_EMAIL, false, 254, "Optional."),
            new Column(BIRTH, true, 40, "As a date cell, or typed as 1990-04-12 (year-month-day)."),
            new Column(GENDER, true, 30, "Male, Female, Other or Prefer not to say."),
            new Column(PHONE, true, 40, "Digits, spaces, + ( ) and -."),
            new Column(ADDRESS, false, 500, "Optional. Home address."),
            new Column(BLOOD, false, 10, "Optional: A+, A-, B+, B-, AB+, AB-, O+ or O-."),
            new Column(EMERGENCY_NAME, false, 200, "Optional."),
            new Column(EMERGENCY_PHONE, false, 40, "Optional."),
            new Column(JOINING, true, 40, "As a date cell, or typed as 2024-06-03. May be years ago."),
            new Column(TITLE, true, 200, "Must already exist under Setup → Job titles."),
            new Column(DEPARTMENT, true, 200, "Must already exist under Setup → Departments."),
            new Column(BRANCH, true, 200, "Must already exist under Setup → Branches."),
            new Column(TYPE, true, 200, "Must already exist, for example Permanent."),
            new Column(STATUS, false, 30, "Active, On notice or Exited. Left empty means Active."),
            new Column(CATEGORY, false, 200, "Optional. Must already exist."),
            new Column(GRADE, false, 200, "Optional. Must already exist."),
            new Column(MANAGER, false, 50, "Optional. The manager's employee number, who must already be in the system."),
            new Column(PROBATION, false, 10, "Optional. Whole months, 0 to 60."),
            new Column(CONFIRMATION, false, 40, "Optional. If empty and probation is given, joining date plus the probation."));

    private final EmployeeService employees;
    private final JobService jobs;
    private final EmployeeRepository employeeRows;
    private final EmployeeJobRepository jobRows;
    private final OrganizationLookup organization;
    private final CustomFieldService customFields;
    private final CompanyService companies;
    private final EmployeeAccess access;
    private final TransactionTemplate transaction;

    EmployeeImport(EmployeeService employees, JobService jobs, EmployeeRepository employeeRows,
            EmployeeJobRepository jobRows, OrganizationLookup organization, CustomFieldService customFields,
            CompanyService companies, EmployeeAccess access, TransactionTemplate transaction) {
        this.employees = employees;
        this.jobs = jobs;
        this.employeeRows = employeeRows;
        this.jobRows = jobRows;
        this.organization = organization;
        this.customFields = customFields;
        this.companies = companies;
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
        return Permission.EMPLOYEE_CREATE;
    }

    @Override
    public List<Column> columns() {
        return COLUMNS;
    }

    @Override
    public Map<String, String> example() {
        var example = new LinkedHashMap<String, String>();
        example.put(FIRST, "Asha");
        example.put(LAST, "Nair");
        example.put(WORK_EMAIL, "asha.nair@example.test");
        example.put(BIRTH, "1990-04-12");
        example.put(GENDER, "Female");
        example.put(PHONE, "+91 98765 43210");
        example.put(JOINING, "2024-06-03");
        example.put(TITLE, "Staff Nurse");
        example.put(DEPARTMENT, "Nursing");
        example.put(BRANCH, "Main Hospital");
        example.put(TYPE, "Permanent");
        example.put(STATUS, "Active");
        example.put(MANAGER, "EMP-0001");
        example.put(PROBATION, "6");
        return example;
    }

    @Override
    public void check(List<Row> rows, Issues issues) {
        var found = new ArrayList<Issue>();
        var plans = plan(rows, found);
        found.forEach(i -> issues.error(i.row(), i.column(), i.code()));
        if (!found.isEmpty() || rows.isEmpty()) {
            return;
        }
        // The plan's employee limit, for the whole file at once.
        var limit = companies.employeeLimit();
        if (limit.isPresent()) {
            var room = limit.get() - transaction.execute(tx -> employeeRows.countCounted(access.today()));
            if (plans.size() > room) {
                issues.error(rows.get(0).number(), null, "limit-reached");
            }
        }
    }

    @Override
    public Result apply(List<Row> rows, List<Issue> notes) {
        var found = new ArrayList<Issue>();
        var plans = plan(rows, found);
        if (!found.isEmpty()) {
            throw new ImportException("import.changed");
        }
        try {
            for (var one : plans) {
                var created = employees.create(one.details(), false);
                jobs.change(created.id(), one.job());
            }
        } catch (EmployeeException e) {
            // The data changed since the file was checked; nothing is kept.
            throw new ImportException("import.changed", e.code());
        }
        return new Result(plans.size(), 0);
    }

    // ----- the rules -----

    private record Plan(EmployeeService.Details details, JobService.Input job) {
    }

    /** Works out every row (those with problems are added to {@code found}) and returns the rows that are fine. */
    private List<Plan> plan(List<Row> rows, List<Issue> found) {
        // Reading a company's data needs a transaction (that is where the company is set for the database).
        return transaction.execute(tx -> planInside(rows, found));
    }

    private List<Plan> planInside(List<Row> rows, List<Issue> found) {
        if (rows.isEmpty()) {
            return List.of();
        }
        var first = rows.get(0).number();
        var scope = TenantContext.current();
        // A person with no job yet can only be reached, and given a first job, by a company-wide right.
        if (!scope.permissions().contains(Permission.EMPLOYEE_CREATE) || !scope.permissions().contains(Permission.EMPLOYEE_EDIT)
                || scope.limit(Permission.EMPLOYEE_EDIT).isPresent()) {
            found.add(new Issue(first, null, "company-wide-only", false));
            return List.of();
        }
        if (customFields.hasRequiredField()) {
            found.add(new Issue(first, null, "custom-field-required", false));
            return List.of();
        }
        var titles = organization.designationsByName();
        var departments = organization.departmentsByName();
        var branches = organization.branchesByName();
        var types = organization.employmentTypesByName();
        var categories = organization.categoriesByName();
        var grades = organization.gradesByName();
        var today = access.today();
        var emails = new HashMap<String, Integer>();
        var managers = new HashMap<String, UUID>();
        var plans = new ArrayList<Plan>();

        for (var row : rows) {
            var before = found.size();
            var email = blank(row.get(WORK_EMAIL)) ? null : row.get(WORK_EMAIL).strip().toLowerCase(Locale.ROOT);

            var gender = gender(row.get(GENDER));
            if (gender == null) {
                found.add(new Issue(row.number(), GENDER, "choice", false));
            }
            var birth = date(row, BIRTH, found);
            var details = new EmployeeService.Details(row.get(FIRST), row.get(MIDDLE), row.get(LAST), birth, gender,
                    row.get(PHONE), row.get(PERSONAL_EMAIL), row.get(WORK_EMAIL), row.get(BLOOD), null, null,
                    row.get(ADDRESS), null, row.get(EMERGENCY_NAME), null, row.get(EMERGENCY_PHONE), Map.of());
            if (birth != null && gender != null) {
                try {
                    employees.validate(details);
                } catch (EmployeeException e) {
                    found.add(new Issue(row.number(), columnOf(e.code()), e.code(), false));
                }
            }
            if (email != null) {
                var earlier = emails.putIfAbsent(email, row.number());
                if (earlier != null) {
                    found.add(new Issue(row.number(), WORK_EMAIL, "duplicate-in-file", false));
                } else if (employeeRows.existsByWorkEmailIgnoreCase(email)) {
                    found.add(new Issue(row.number(), WORK_EMAIL, "email-taken", false));
                }
            }

            var joining = date(row, JOINING, found);
            var confirmation = blank(row.get(CONFIRMATION)) ? null : date(row, CONFIRMATION, found);
            Integer probation = null;
            if (!blank(row.get(PROBATION))) {
                probation = whole(row.get(PROBATION));
                if (probation == null || probation < 0 || probation > 60) {
                    found.add(new Issue(row.number(), PROBATION, "probation", false));
                    probation = null;
                }
            }
            if (joining != null) {
                if (joining.isBefore(JobService.EARLIEST) || joining.isAfter(today.plusYears(JobService.MAX_YEARS_AHEAD))) {
                    found.add(new Issue(row.number(), JOINING, "date-range", false));
                } else if (birth != null && joining.isBefore(birth)) {
                    found.add(new Issue(row.number(), JOINING, "joining-before-birth", false));
                } else if (confirmation != null && confirmation.isBefore(joining)) {
                    found.add(new Issue(row.number(), CONFIRMATION, "confirmation", false));
                }
            }

            var title = entry(titles, row, TITLE, true, found);
            var department = entry(departments, row, DEPARTMENT, true, found);
            var branch = entry(branches, row, BRANCH, true, found);
            var type = entry(types, row, TYPE, true, found);
            var category = entry(categories, row, CATEGORY, false, found);
            var grade = entry(grades, row, GRADE, false, found);
            var status = Status.ACTIVE;
            if (!blank(row.get(STATUS))) {
                var named = status(row.get(STATUS));
                if (named == null) {
                    found.add(new Issue(row.number(), STATUS, "choice", false));
                } else {
                    status = named;
                }
            }
            UUID manager = null;
            if (!blank(row.get(MANAGER))) {
                var number = row.get(MANAGER).strip();
                manager = managers.computeIfAbsent(number.toLowerCase(Locale.ROOT),
                        k -> employeeRows.findByEmployeeNumberIgnoreCase(number).map(e -> e.getId()).orElse(null));
                if (manager == null) {
                    found.add(new Issue(row.number(), MANAGER, "manager-not-found", false));
                } else if (hasLeft(manager, today)) {
                    found.add(new Issue(row.number(), MANAGER, "manager-exited", false));
                    manager = null;
                }
            }

            if (found.size() == before) {
                plans.add(new Plan(details, new JobService.Input(joining, joining, title, department, branch, type,
                        status, category, grade, manager, probation, confirmation, null, null, null)));
            }
        }
        return plans;
    }

    private boolean hasLeft(UUID employeeId, LocalDate today) {
        return jobRows.applying(List.of(employeeId), today).stream()
                .anyMatch(r -> r.getEmploymentStatus() == EmployeeJob.Status.EXITED);
    }

    /** The id of the list entry the cell names; a problem is added when it is missing, unknown or switched off. */
    private static UUID entry(Map<String, OrganizationLookup.Entry> known, Row row, String column, boolean required,
            List<Issue> found) {
        var typed = row.get(column);
        if (blank(typed)) {
            if (required) {
                found.add(new Issue(row.number(), column, "required", false));
            }
            return null;
        }
        var match = known.get(typed.strip().toLowerCase(Locale.ROOT));
        if (match == null) {
            found.add(new Issue(row.number(), column, "not-found", false));
            return null;
        }
        if (!match.active()) {
            found.add(new Issue(row.number(), column, "switched-off", false));
            return null;
        }
        return match.id();
    }

    private static LocalDate date(Row row, String column, List<Issue> found) {
        try {
            return LocalDate.parse(row.get(column).strip());
        } catch (DateTimeException e) {
            found.add(new Issue(row.number(), column, "date", false));
            return null;
        }
    }

    private static Integer whole(String text) {
        try {
            return Integer.valueOf(text.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Gender gender(String text) {
        return switch (normal(text)) {
            case "male" -> Gender.MALE;
            case "female" -> Gender.FEMALE;
            case "other" -> Gender.OTHER;
            case "prefer not to say" -> Gender.PREFER_NOT_TO_SAY;
            default -> null;
        };
    }

    private static Status status(String text) {
        return switch (normal(text)) {
            case "active" -> Status.ACTIVE;
            case "on notice" -> Status.ON_NOTICE;
            case "exited" -> Status.EXITED;
            default -> null;
        };
    }

    private static String normal(String text) {
        return text == null ? "" : text.strip().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    /** The column a personal-details rule belongs to. */
    private static String columnOf(String code) {
        return switch (code) {
            case "employee.name" -> FIRST;
            case "employee.birth-date" -> BIRTH;
            case "employee.gender" -> GENDER;
            case "employee.contact-number" -> PHONE;
            case "employee.email" -> WORK_EMAIL;
            case "employee.emergency-phone" -> EMERGENCY_PHONE;
            case "employee.blood-group" -> BLOOD;
            case "employee.address" -> ADDRESS;
            default -> null;
        };
    }
}

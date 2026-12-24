package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.PersonDocument;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.PersonDocumentRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * People who are missing a mandatory document, or have documents waiting to be checked. One line per person; people
 * who have left are left out. Each viewer sees only the people (and the confidential types) their roles reach.
 */
@Component
class PendingDocumentsReport implements ReportDefinition {

    private final EmployeeService employees;
    private final EmployeeJobRepository jobRows;
    private final PersonDocumentRepository documentRows;
    private final DocumentTypeService types;
    private final OrganizationLookup organization;
    private final EmployeeAccess access;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PendingDocumentsReport(EmployeeService employees, EmployeeJobRepository jobRows,
            PersonDocumentRepository documentRows, DocumentTypeService types, OrganizationLookup organization,
            EmployeeAccess access, TransactionTemplate transaction, Clock clock) {
        this.employees = employees;
        this.jobRows = jobRows;
        this.documentRows = documentRows;
        this.types = types;
        this.organization = organization;
        this.access = access;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "pending-documents";
    }

    @Override
    public String label() {
        return "Pending documents";
    }

    @Override
    public String module() {
        return "documents";
    }

    @Override
    public Permission permission() {
        return Permission.EMPLOYEE_DOCUMENTS_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("name", "Employee", Type.TEXT, true),
                new Column("department", "Department", Type.TEXT, true),
                new Column("branch", "Branch", Type.TEXT, true),
                new Column("missing", "Missing documents", Type.TEXT, true),
                new Column("waiting", "Waiting for verification", Type.NUMBER, true),
                new Column("waitingSince", "Waiting since", Type.DATE, true));
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("search", "Name, number or work email contains", FilterType.TEXT, List.of()),
                new Filter("department", "Department", FilterType.SELECT, EmployeeReport.options(organization.departmentsByName())),
                new Filter("branch", "Branch", FilterType.SELECT, EmployeeReport.options(organization.branchesByName())));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var people = employees.reachable(Permission.EMPLOYEE_DOCUMENTS_VIEW, filters.get("search"),
                id(filters.get("department")), id(filters.get("branch")), null, Reports.MAX_ROWS + 1);
        return transaction.execute(tx -> {
            var today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
            var allTypes = types.all();
            var mandatory = types.mandatory();
            var out = new ArrayList<Map<String, Object>>();
            for (var from = 0; from < people.size(); from += 500) {
                var batch = people.subList(from, Math.min(people.size(), from + 500));
                var ids = batch.stream().map(Employee::getId).toList();
                var jobs = jobRows.applying(ids, today).stream()
                        .collect(Collectors.toMap(EmployeeJob::getEmployeeId, j -> j, (a, b) -> a, HashMap::new));
                var documents = documentRows.findByEmployeeIdIn(ids).stream()
                        .collect(Collectors.groupingBy(PersonDocument::getEmployeeId));
                var departments = organization.departmentNames(jobs.values().stream().map(EmployeeJob::getDepartmentId).toList());
                var branches = organization.branchNames(jobs.values().stream().map(EmployeeJob::getLocationId).toList());
                for (var employee : batch) {
                    var job = jobs.get(employee.getId());
                    if (job == null || job.getEmploymentStatus() == EmployeeJob.Status.EXITED) {
                        continue;
                    }
                    var confidential = access.reaches(Permission.EMPLOYEE_DOCUMENTS_CONFIDENTIAL, employee);
                    var theirs = documents.getOrDefault(employee.getId(), List.of());
                    var missing = DocumentRules.missing(job.getEmploymentTypeId(), theirs, allTypes, mandatory, today)
                            .stream().filter(t -> confidential || !t.isConfidential()).map(t -> t.getName()).toList();
                    var waiting = theirs.stream().filter(d -> d.isActive() && d.getStatus() == PersonDocument.Status.PENDING)
                            .filter(d -> confidential || !allTypes.get(d.getDocumentTypeId()).isConfidential()).toList();
                    if (missing.isEmpty() && waiting.isEmpty()) {
                        continue;
                    }
                    var row = new LinkedHashMap<String, Object>();
                    row.put("employeeNumber", employee.getEmployeeNumber());
                    row.put("name", employee.getName());
                    row.put("department", departments.get(job.getDepartmentId()));
                    row.put("branch", branches.get(job.getLocationId()));
                    row.put("missing", String.join(", ", missing));
                    row.put("waiting", waiting.size());
                    row.put("waitingSince", waiting.stream().map(d -> d.getFileUploadedAt().atZone(ZoneOffset.UTC).toLocalDate())
                            .min(Comparator.naturalOrder()).orElse(null));
                    out.add(row);
                }
            }
            return out;
        });
    }

    private static UUID id(String text) {
        return text == null ? null : UUID.fromString(text);
    }
}

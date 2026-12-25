package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.EmployeeJob.Status;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A person's job: designation, department, branch, manager, type, status and so on. Every job detail is kept with
 * the date it took effect. A change adds a row (and closes the one before it); rows are never deleted, and a row is
 * only corrected when a change carries exactly its start date.
 */
@Service
public class JobService {

    static final LocalDate EARLIEST = LocalDate.of(1950, 1, 1);
    static final int MAX_YEARS_AHEAD = 5;

    /** A list entry with its name, or a person with their name and number. */
    @Schema(name = "JobRef")
    public record Ref(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
    }

    /** What HR sends: the details and the day they start to apply. */
    public record Input(LocalDate effectiveFrom, LocalDate dateOfJoining, UUID designationId, UUID departmentId,
            UUID locationId, UUID employmentTypeId, Status employmentStatus, UUID categoryId, UUID gradeId,
            UUID reportingManagerId, Integer probationMonths, LocalDate confirmationDate, LocalDate contractEndDate,
            Integer noticePeriodDays, String reason) {
    }

    @Schema(name = "JobView")
    public record JobView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Ref designation,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Ref department,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Ref branch,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Ref legalEntity,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Ref employmentType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Status employmentStatus,
            Ref category,
            Ref grade,
            Ref reportingManager,
            Integer probationMonths,
            LocalDate confirmationDate,
            LocalDate contractEndDate,
            Integer noticePeriodDays) {
    }

    @Schema(name = "JobDetails")
    public record Details(
            LocalDate dateOfJoining,
            /** The job in force today; empty when the person has no job yet or it starts in the future. */
            JobView current,
            /** The next change that has not started yet. */
            JobView upcoming,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canEdit) {
    }

    /** The short job line for lists. */
    public record Brief(String designation, String department, String branch, Status status) {
    }

    private final EmployeeJobRepository jobs;
    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final OrganizationLookup organization;
    private final CompanyService companies;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    JobService(EmployeeJobRepository jobs, EmployeeRepository employees, EmployeeAccess access,
            OrganizationLookup organization, CompanyService companies, ApplicationEventPublisher events,
            TransactionTemplate transaction, Clock clock) {
        this.events = events;
        this.jobs = jobs;
        this.employees = employees;
        this.access = access;
        this.organization = organization;
        this.companies = companies;
        this.transaction = transaction;
        this.clock = clock;
    }

    public Details get(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = access.viewable(employeeId);
            var rights = access.rights(employee);
            var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
            var today = LocalDate.now(clock);
            var current = rows.stream().filter(r -> r.appliesOn(today)).findFirst();
            var upcoming = rows.stream().filter(r -> r.getValidFrom().isAfter(today)).findFirst();
            var shown = new ArrayList<EmployeeJob>();
            current.ifPresent(shown::add);
            upcoming.ifPresent(shown::add);
            var views = views(shown);
            return new Details(employee.getDateOfJoining(), current.map(views::get).orElse(null),
                    upcoming.map(views::get).orElse(null), rights.edit());
        });
    }

    /** Adds a change that takes effect on {@code input.effectiveFrom()}. */
    public void change(UUID employeeId, Input input) {
        var scope = TenantContext.require(Permission.EMPLOYEE_EDIT);
        try {
            transaction.executeWithoutResult(tx -> save(scope.userId(), employeeId, input));
        } catch (DataIntegrityViolationException e) {
            // Two people saved a change for the same person at the same moment.
            throw new EmployeeException("record.changed");
        }
    }

    /** Today's job line for each of these people (people without a job are left out). */
    public Map<UUID, Brief> briefs(Collection<UUID> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        var rows = jobs.applying(employeeIds, LocalDate.now(clock));
        var designations = organization.designationNames(rows.stream().map(EmployeeJob::getDesignationId).toList());
        var departments = organization.departmentNames(rows.stream().map(EmployeeJob::getDepartmentId).toList());
        var branches = organization.branchNames(rows.stream().map(EmployeeJob::getLocationId).toList());
        var out = new HashMap<UUID, Brief>();
        for (var row : rows) {
            out.put(row.getEmployeeId(), new Brief(designations.get(row.getDesignationId()),
                    departments.get(row.getDepartmentId()), branches.get(row.getLocationId()),
                    row.getEmploymentStatus()));
        }
        return out;
    }

    /** The people whose job today names {@code managerId} as their reporting manager (not those who have left). */
    public List<UUID> directReports(UUID managerId) {
        return jobs.reportsOf(managerId, LocalDate.now(clock)).stream().map(EmployeeJob::getEmployeeId).toList();
    }

    // --- saving ---

    private void save(UUID by, UUID employeeId, Input in) {
        var employee = access.editable(employeeId);
        requireFields(in);
        var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
        var today = LocalDate.now(clock);
        checkDates(employee, rows, in, today);

        var sameDay = rows.stream().filter(r -> r.getValidFrom().equals(in.effectiveFrom())).findFirst();
        var before = rows.stream().filter(r -> r.getValidFrom().isBefore(in.effectiveFrom()))
                .reduce((first, second) -> second);
        var next = rows.stream().filter(r -> r.getValidFrom().isAfter(in.effectiveFrom())).findFirst();
        var base = sameDay.or(() -> before);

        var branch = organization.branch(in.locationId()).orElseThrow(() -> new EmployeeException("job.reference"));
        require(organization.designationActive(in.designationId()), base.map(EmployeeJob::getDesignationId), in.designationId());
        require(organization.departmentActive(in.departmentId()), base.map(EmployeeJob::getDepartmentId), in.departmentId());
        require(organization.employmentTypeActive(in.employmentTypeId()), base.map(EmployeeJob::getEmploymentTypeId), in.employmentTypeId());
        if (!branch.active() && !base.map(r -> r.getLocationId().equals(in.locationId())).orElse(false)) {
            throw new EmployeeException("job.reference");
        }
        if (in.gradeId() != null) {
            require(organization.gradeActive(in.gradeId()), base.map(EmployeeJob::getGradeId), in.gradeId());
        }
        if (in.categoryId() != null) {
            require(organization.categoryActive(in.categoryId()), base.map(EmployeeJob::getCategoryId), in.categoryId());
        }
        if (in.reportingManagerId() != null) {
            checkManager(employeeId, in.reportingManagerId(), in.effectiveFrom(), today);
        }
        var confirmation = in.confirmationDate() != null ? in.confirmationDate()
                : in.probationMonths() != null ? in.dateOfJoining().plusMonths(in.probationMonths()) : null;

        // Coming back from Exited uses up a place under the plan's employee limit again.
        var current = rows.stream().filter(r -> r.appliesOn(today)).findFirst();
        if (in.employmentStatus() != Status.EXITED && current.map(r -> r.getEmploymentStatus() == Status.EXITED).orElse(false)) {
            var limit = companies.employeeLimit();
            if (limit.isPresent() && employees.countCounted(today) >= limit.get()) {
                throw new EmployeeException("employee.limit-reached");
            }
        }

        var row = sameDay.orElseGet(() -> new EmployeeJob(employeeId, in.effectiveFrom()));
        if (sameDay.isEmpty()) {
            // Close the row before, then open the new one up to the row after (or leave it open-ended).
            before.ifPresent(previous -> {
                previous.setValidTo(in.effectiveFrom().minusDays(1));
                previous.touch(by, clock.instant());
                jobs.saveAndFlush(previous); // the old open row must be closed before the new one is added
            });
            row.setValidTo(next.map(n -> n.getValidFrom().minusDays(1)).orElse(null));
        }
        row.setDesignationId(in.designationId());
        row.setDepartmentId(in.departmentId());
        row.setLocationId(in.locationId());
        row.setLegalEntityId(branch.legalEntityId());
        row.setEmploymentTypeId(in.employmentTypeId());
        row.setEmploymentStatus(in.employmentStatus());
        row.setCategoryId(in.categoryId());
        row.setGradeId(in.gradeId());
        row.setReportingManagerId(in.reportingManagerId());
        row.setProbationMonths(in.probationMonths());
        row.setConfirmationDate(confirmation);
        row.setContractEndDate(in.contractEndDate());
        row.setNoticePeriodDays(in.noticePeriodDays());
        row.setReason(in.reason() == null || in.reason().isBlank() ? null : in.reason().strip());
        row.touch(by, clock.instant());
        jobs.saveAndFlush(row);
        events.publishEvent(new JobChanged(employeeId, in.effectiveFrom()));

        if (!in.dateOfJoining().equals(employee.getDateOfJoining())) {
            employee.setDateOfJoining(in.dateOfJoining());
            employee.touch(by, clock.instant());
            employees.saveAndFlush(employee);
        }
    }

    private static void requireFields(Input in) {
        if (in.effectiveFrom() == null || in.dateOfJoining() == null || in.designationId() == null
                || in.departmentId() == null || in.locationId() == null || in.employmentTypeId() == null
                || in.employmentStatus() == null) {
            throw new EmployeeException("job.required");
        }
    }

    private void checkDates(Employee employee, List<EmployeeJob> rows, Input in, LocalDate today) {
        var latest = today.plusYears(MAX_YEARS_AHEAD);
        for (var date : new LocalDate[] {in.dateOfJoining(), in.effectiveFrom()}) {
            if (date.isBefore(EARLIEST) || date.isAfter(latest)) {
                throw new EmployeeException("job.date-range");
            }
        }
        if (in.dateOfJoining().isBefore(employee.getDateOfBirth())) {
            throw new EmployeeException("job.joining-before-birth");
        }
        if (in.effectiveFrom().isBefore(in.dateOfJoining())) {
            throw new EmployeeException("job.effective-before-joining");
        }
        // The joining date cannot be later than the day the first job row starts.
        if (!rows.isEmpty() && in.dateOfJoining().isAfter(rows.get(0).getValidFrom())) {
            throw new EmployeeException("job.joining-after-job");
        }
        if (in.probationMonths() != null && (in.probationMonths() < 0 || in.probationMonths() > 60)) {
            throw new EmployeeException("job.probation");
        }
        if (in.confirmationDate() != null && in.confirmationDate().isBefore(in.dateOfJoining())) {
            throw new EmployeeException("job.confirmation");
        }
        if (in.contractEndDate() != null && in.contractEndDate().isBefore(in.dateOfJoining())) {
            throw new EmployeeException("job.contract-end");
        }
        if (in.noticePeriodDays() != null && (in.noticePeriodDays() < 0 || in.noticePeriodDays() > 365)) {
            throw new EmployeeException("job.notice-period");
        }
    }

    /** A list entry must exist in this company and be switched on, unless the job already uses it. */
    private static void require(Optional<Boolean> active, Optional<UUID> alreadyUsed, UUID chosen) {
        if (active.isEmpty() || (!active.get() && !alreadyUsed.map(chosen::equals).orElse(false))) {
            throw new EmployeeException("job.reference");
        }
    }

    /** The manager is another person of this company who has not left, and nobody ends up managing themself. */
    private void checkManager(UUID employeeId, UUID managerId, LocalDate effective, LocalDate today) {
        if (managerId.equals(employeeId)) {
            throw new EmployeeException("job.manager-self");
        }
        if (employees.findById(managerId).isEmpty()) {
            throw new EmployeeException("job.manager");
        }
        var leftAlready = jobs.applying(List.of(managerId), today).stream()
                .anyMatch(r -> r.getEmploymentStatus() == Status.EXITED);
        if (leftAlready) {
            throw new EmployeeException("job.manager-exited");
        }
        var seen = new HashSet<UUID>();
        var above = managerId;
        while (above != null && seen.add(above)) {
            if (above.equals(employeeId)) {
                throw new EmployeeException("job.manager-loop");
            }
            above = jobs.applying(List.of(above), effective).stream().findFirst()
                    .map(EmployeeJob::getReportingManagerId).orElse(null);
        }
    }

    // --- showing ---

    private Map<EmployeeJob, JobView> views(List<EmployeeJob> rows) {
        var designations = organization.designationNames(rows.stream().map(EmployeeJob::getDesignationId).toList());
        var departments = organization.departmentNames(rows.stream().map(EmployeeJob::getDepartmentId).toList());
        var branches = organization.branchNames(rows.stream().map(EmployeeJob::getLocationId).toList());
        var entities = organization.legalEntityNames(rows.stream().map(EmployeeJob::getLegalEntityId).toList());
        var types = organization.employmentTypeNames(rows.stream().map(EmployeeJob::getEmploymentTypeId).toList());
        var grades = organization.gradeNames(rows.stream().map(EmployeeJob::getGradeId).toList());
        var categories = organization.categoryNames(rows.stream().map(EmployeeJob::getCategoryId).toList());
        var managerIds = rows.stream().map(EmployeeJob::getReportingManagerId).filter(id -> id != null).distinct().toList();
        var managers = employees.findAllById(managerIds).stream()
                .collect(Collectors.toMap(Employee::getId, Function.identity()));
        var out = new HashMap<EmployeeJob, JobView>();
        for (var r : rows) {
            var manager = r.getReportingManagerId() == null ? null : managers.get(r.getReportingManagerId());
            out.put(r, new JobView(r.getValidFrom(), r.getValidTo(),
                    ref(r.getDesignationId(), designations), ref(r.getDepartmentId(), departments),
                    ref(r.getLocationId(), branches), ref(r.getLegalEntityId(), entities),
                    ref(r.getEmploymentTypeId(), types), r.getEmploymentStatus(),
                    r.getCategoryId() == null ? null : ref(r.getCategoryId(), categories),
                    r.getGradeId() == null ? null : ref(r.getGradeId(), grades),
                    manager == null ? null : new Ref(manager.getId(), manager.getName() + " (" + manager.getEmployeeNumber() + ")"),
                    r.getProbationMonths(), r.getConfirmationDate(), r.getContractEndDate(), r.getNoticePeriodDays()));
        }
        return out;
    }

    private static Ref ref(UUID id, Map<UUID, String> names) {
        return new Ref(id, names.getOrDefault(id, ""));
    }
}

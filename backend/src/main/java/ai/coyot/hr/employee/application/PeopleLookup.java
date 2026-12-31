package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** What other modules (attendance, leave) may ask the employee module: where a person works, and who may reach whom. */
@Service
@Transactional(readOnly = true)
public class PeopleLookup {

    private final EmployeeRepository employees;
    private final EmployeeJobRepository jobs;
    private final EmployeeAccess access;
    private final EmployeeService service;
    private final JobService jobService;

    PeopleLookup(EmployeeRepository employees, EmployeeJobRepository jobs, EmployeeAccess access,
            EmployeeService service, JobService jobService) {
        this.employees = employees;
        this.jobs = jobs;
        this.access = access;
        this.service = service;
        this.jobService = jobService;
    }

    /** Where a person works on a day: the branch and department of their job, and whether they have left. */
    public record Placement(UUID branchId, UUID departmentId, boolean exited) {
    }

    /** A person's name and number, for lists. */
    public record Label(String name, String number) {
    }

    /** A person who is listed in a pick list. */
    public record Person(UUID id, String name, String number) {
    }

    /** The signed-in person's own employee record, when they have one. */
    public Optional<UUID> myEmployeeId() {
        var userId = TenantContext.current().userId();
        return userId == null ? Optional.empty() : employees.findByUserId(userId).map(Employee::getId);
    }

    /** Whether this employee is the signed-in person. */
    public boolean isMe(UUID employeeId) {
        return myEmployeeId().filter(employeeId::equals).isPresent();
    }

    /**
     * Refuses unless the signed-in person holds {@code permission} over this employee (a role limited to a branch or
     * department only reaches people whose job is there) and the employee is not themself (the own-record rule; a
     * Company admin is the exception). Another company's person is simply not found.
     */
    public void requireReach(Permission permission, UUID employeeId) {
        TenantContext.require(permission);
        var employee = employees.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        access.requireNotOwn(permission, employee);
        if (!access.reaches(permission, employee)) {
            throw new AccessDeniedException("Missing permission " + permission.code());
        }
    }

    /**
     * {@link #requireReach} for a change: the same checks, and when a Company admin changes their own record the audit
     * log says so. Runs in a write transaction because of that entry.
     */
    @Transactional
    public void requireReachForChange(Permission permission, UUID employeeId) {
        requireReach(permission, employeeId);
        employees.findById(employeeId).ifPresent(access::noteOwnChange);
    }

    /** Whether the signed-in person may see this employee's record (or is that employee). */
    public boolean mayView(UUID employeeId) {
        var employee = employees.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return access.isOwn(employee) || access.reaches(Permission.EMPLOYEE_VIEW, employee);
    }

    /** The sign-in (user) behind an employee, when they have one. */
    public Optional<UUID> userIdOf(UUID employeeId) {
        return employees.findById(employeeId).map(Employee::getUserId);
    }

    /** Whether an employee of the current company exists. */
    public boolean exists(UUID employeeId) {
        return employees.existsById(employeeId);
    }

    /** The branch the person works at on each day of {@code from} to {@code to} (days without a job are left out). */
    public Map<LocalDate, UUID> branchByDay(UUID employeeId, LocalDate from, LocalDate to) {
        var out = new TreeMap<LocalDate, UUID>();
        var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
        for (var day = from; !day.isAfter(to); day = day.plusDays(1)) {
            for (var row : rows) {
                if (row.appliesOn(day)) {
                    out.put(day, row.getLocationId());
                }
            }
        }
        return out;
    }

    /** Where the person worked on each of these days (days without a job are left out). */
    public Map<LocalDate, Placement> placementsOn(UUID employeeId, Collection<LocalDate> days) {
        var out = new TreeMap<LocalDate, Placement>();
        var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
        for (var day : days) {
            rows.stream().filter(j -> j.appliesOn(day)).reduce((a, b) -> b).ifPresent(j -> out.put(day, new Placement(j.getLocationId(),
                    j.getDepartmentId(), j.getEmploymentStatus() == ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED)));
        }
        return out;
    }

    /** The branch each person works at on {@code day} (people without a job are left out). */
    public Map<UUID, UUID> branchesOn(Collection<UUID> employeeIds, LocalDate day) {
        var out = new java.util.HashMap<UUID, UUID>();
        if (!employeeIds.isEmpty()) {
            jobs.applying(employeeIds, day).forEach(j -> out.put(j.getEmployeeId(), j.getLocationId()));
        }
        return out;
    }

    /** The job of a person on a day: where they work and whether they have left. Empty when they have no job then. */
    public Optional<Placement> placementOn(UUID employeeId, LocalDate day) {
        return jobs.applying(List.of(employeeId), day).stream().findFirst()
                .map(j -> new Placement(j.getLocationId(), j.getDepartmentId(),
                        j.getEmploymentStatus() == ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED));
    }

    /** The days of {@code from} to {@code to} on which the person has a job that is not an exit (employed that day). */
    public java.util.Set<LocalDate> employedDays(UUID employeeId, LocalDate from, LocalDate to) {
        var out = new java.util.HashSet<LocalDate>();
        var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
        for (var day = from; !day.isAfter(to); day = day.plusDays(1)) {
            for (var row : rows) {
                if (row.appliesOn(day)) {
                    if (row.getEmploymentStatus() == ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED) {
                        out.remove(day);
                    } else {
                        out.add(day);
                    }
                }
            }
        }
        return out;
    }

    /** The parts of a person's job that rules choose people by, for the days {@code from} to {@code to} (empty: open). */
    public record Terms(LocalDate from, LocalDate to, UUID legalEntityId, UUID branchId, UUID employmentTypeId,
            UUID categoryId, UUID gradeId, boolean exited) {

        public boolean appliesOn(LocalDate day) {
            return !from.isAfter(day) && (to == null || !to.isBefore(day));
        }
    }

    /**
     * What leave rules need to know about a person. {@code confirmed}: the confirmation date of the job on the day
     * asked about, or joining plus the probation months; empty when neither is known.
     */
    public record RuleFacts(String gender, LocalDate joined, LocalDate confirmed, List<Terms> jobs) {
    }

    /** No permission check: for services. Empty when the person is not in the current company. */
    public Optional<RuleFacts> ruleFacts(UUID employeeId, LocalDate day) {
        return employees.findById(employeeId).map(e -> {
            var rows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
            var now = rows.stream().filter(j -> j.appliesOn(day)).findFirst().orElse(null);
            return new RuleFacts(e.getGender() == null ? null : e.getGender().name(), e.getDateOfJoining(),
                    JobDates.probationEnd(e, now), rows.stream().map(PeopleLookup::terms).toList());
        });
    }

    /** The job terms of everyone who is employed on {@code day}. For counting; no permission check. */
    public Map<UUID, Terms> termsOn(LocalDate day) {
        var out = new java.util.HashMap<UUID, Terms>();
        var everyone = allEmployeeIds();
        if (!everyone.isEmpty()) {
            jobs.applying(everyone, day).stream().map(j -> Map.entry(j.getEmployeeId(), terms(j)))
                    .filter(e -> !e.getValue().exited()).forEach(e -> out.put(e.getKey(), e.getValue()));
        }
        return out;
    }

    /**
     * Everyone employed on {@code day} whose job names no reporting manager. Someone others report to is left out: the
     * head of a company has no manager. No permission check.
     */
    public List<UUID> withoutManager(LocalDate day) {
        var everyone = allEmployeeIds();
        if (everyone.isEmpty()) {
            return List.of();
        }
        var working = jobs.applying(everyone, day).stream()
                .filter(j -> j.getEmploymentStatus() != ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED).toList();
        var managers = working.stream().map(ai.coyot.hr.employee.domain.EmployeeJob::getReportingManagerId)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        return working.stream().filter(j -> j.getReportingManagerId() == null && !managers.contains(j.getEmployeeId()))
                .map(ai.coyot.hr.employee.domain.EmployeeJob::getEmployeeId).toList();
    }

    private static Terms terms(ai.coyot.hr.employee.domain.EmployeeJob j) {
        return new Terms(j.getValidFrom(), j.getValidTo(), j.getLegalEntityId(), j.getLocationId(),
                j.getEmploymentTypeId(), j.getCategoryId(), j.getGradeId(),
                j.getEmploymentStatus() == ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED);
    }

    /** Every employee of the current company. For jobs that work through everyone. */
    public List<UUID> allEmployeeIds() {
        return employees.findAll().stream().map(Employee::getId).toList();
    }

    /**
     * Everyone who works at this branch on {@code day} or later, also when they have moved or left since. For jobs that
     * work through the people of a branch; no permission check.
     */
    public List<UUID> atBranchSince(UUID locationId, LocalDate day) {
        return jobs.atBranchSince(locationId, day);
    }

    /** Name and employee number of each of these people (those of another company are left out). */
    public Map<UUID, Label> labels(Collection<UUID> employeeIds) {
        var out = new java.util.HashMap<UUID, Label>();
        if (!employeeIds.isEmpty()) {
            employees.findAllById(employeeIds).forEach(e -> out.put(e.getId(), new Label(e.getName(), e.getEmployeeNumber())));
        }
        return out;
    }

    /** The signed-in person's direct reports (their reporting line today); empty when they are nobody's manager. */
    public List<UUID> myDirectReports() {
        return myEmployeeId().map(jobService::directReports).orElse(List.of());
    }

    /** The person's reporting manager today, when the job names one. No permission check. */
    public Optional<UUID> managerOf(UUID employeeId) {
        return jobs.applying(List.of(employeeId), LocalDate.now(java.time.ZoneOffset.UTC)).stream().findFirst()
                .map(ai.coyot.hr.employee.domain.EmployeeJob::getReportingManagerId);
    }

    /** The employee with this number, in any capitals. No permission check. */
    public Optional<UUID> byNumber(String employeeNumber) {
        return employees.findByEmployeeNumberIgnoreCase(employeeNumber).map(Employee::getId);
    }

    /**
     * The people {@code permission} reaches for these filters (a role limited to a branch or department reaches only
     * those), by name, at most {@code most} of them. Needs the permission.
     */
    public List<Person> reachable(Permission permission, UUID department, UUID branch, int most) {
        return service.reachable(permission, null, department, branch, null, most).stream()
                .map(e -> new Person(e.getId(), e.getName(), e.getEmployeeNumber())).toList();
    }

    /** Whether the signed-in person holds {@code permission} over this employee, without failing. */
    public boolean reaches(Permission permission, UUID employeeId) {
        return employees.findById(employeeId).filter(e -> access.reaches(permission, e)).isPresent();
    }
}

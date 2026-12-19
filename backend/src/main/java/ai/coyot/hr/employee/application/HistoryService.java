package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.EmployeePay;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeePayRepository;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.privacy.FieldCipher;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The timeline of a person: worked out, every time, from the job and pay rows (never stored a second time), so it can
 * never disagree with the Job tab. A promotion, a transfer and a salary revision are lines of the timeline.
 */
@Service
public class HistoryService {

    public enum Kind { CREATED, JOINED, PROMOTION, TRANSFER, MANAGER, TYPE, STATUS, CONFIRMATION, PAY_SET, PAY_REVISED }

    @Schema(name = "HistoryLine")
    public record Line(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Kind kind,
            /** The day it took effect. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            /** The old value in words (empty for the first line of its kind, or when hidden). */
            String from,
            /** The new value in words (empty when hidden). */
            String to,
            String reason,
            /** Who entered it: empty for the person themself. */
            String enteredBy,
            Instant enteredAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean upcoming) {
    }

    @Schema(name = "History")
    public record View(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Line> lines) {
    }

    private final EmployeeJobRepository jobs;
    private final EmployeePayRepository pay;
    private final EmployeeAccess access;
    private final OrganizationLookup organization;
    private final UserDirectory users;
    private final FieldCipher cipher;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    HistoryService(EmployeeJobRepository jobs, EmployeePayRepository pay, EmployeeAccess access,
            OrganizationLookup organization, UserDirectory users, FieldCipher cipher, AuditLog audit,
            TransactionTemplate transaction, Clock clock) {
        this.jobs = jobs;
        this.pay = pay;
        this.access = access;
        this.organization = organization;
        this.users = users;
        this.cipher = cipher;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    public View get(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = access.historyViewable(employeeId);
            var rights = access.rights(employee);
            var jobRows = jobs.findByEmployeeIdOrderByValidFromAsc(employeeId);
            var payRows = pay.findByEmployeeIdOrderByValidFromAsc(employeeId);
            var names = new Names(jobRows);
            var today = LocalDate.now(clock);
            var drafts = new ArrayList<Draft>();

            drafts.add(new Draft(Kind.CREATED, employee.getCreatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate(),
                    null, null, null, employee.getCreatedBy(), employee.getCreatedAt()));
            for (var i = 0; i < jobRows.size(); i++) {
                var row = jobRows.get(i);
                if (i == 0) {
                    drafts.add(new Draft(Kind.JOINED, employee.getDateOfJoining() != null
                            ? employee.getDateOfJoining() : row.getValidFrom(), null, names.post(row), row.getReason(),
                            row.getCreatedBy(), row.getCreatedAt()));
                } else {
                    changes(drafts, jobRows.get(i - 1), row, names);
                }
            }
            var amounts = false;
            for (var i = 0; i < payRows.size(); i++) {
                var row = payRows.get(i);
                var to = rights.reveal() ? amount(row) : null;
                var from = i == 0 || !rights.reveal() ? null : amount(payRows.get(i - 1));
                amounts |= rights.reveal();
                drafts.add(new Draft(i == 0 ? Kind.PAY_SET : Kind.PAY_REVISED, row.getValidFrom(), from, to,
                        row.getReason(), row.getCreatedBy(), row.getCreatedAt()));
            }
            if (amounts && !rights.own()) {
                audit.recordAccess("Employee", employeeId, "pay history of " + employee.getName());
            }

            // Who entered it is for HR; the person themself sees the lines without names.
            var ids = new HashSet<UUID>();
            if (!rights.own()) {
                drafts.stream().map(Draft::by).filter(Objects::nonNull).forEach(ids::add);
            }
            var people = ids.isEmpty() ? Map.<UUID, UserDirectory.Person>of() : users.byId(ids);
            var lines = drafts.stream()
                    // The start of the record always closes the list, even when the other lines are backdated.
                    .sorted(Comparator.comparing((Draft d) -> d.kind() == Kind.CREATED)
                            .thenComparing(Comparator.comparing(Draft::date).reversed())
                            .thenComparing(Draft::at, Comparator.nullsLast(Comparator.reverseOrder())))
                    .map(d -> new Line(d.kind(), d.date(), d.from(), d.to(), d.reason(),
                            rights.own() || d.by() == null || !people.containsKey(d.by()) ? null
                                    : people.get(d.by()).fullName(),
                            rights.own() ? null : d.at(), d.date().isAfter(today)))
                    .toList();
            return new View(lines);
        });
    }

    private record Draft(Kind kind, LocalDate date, String from, String to, String reason, UUID by, Instant at) {
    }

    /** One line for each kind of change between two neighbouring job rows. */
    private static void changes(List<Draft> out, EmployeeJob before, EmployeeJob row, Names names) {
        var date = row.getValidFrom();
        var by = row.getCreatedBy();
        var at = row.getCreatedAt();
        var reason = row.getReason();
        if (!Objects.equals(before.getDesignationId(), row.getDesignationId())
                || !Objects.equals(before.getGradeId(), row.getGradeId())) {
            out.add(new Draft(Kind.PROMOTION, date, names.post(before), names.post(row), reason, by, at));
        }
        if (!Objects.equals(before.getLocationId(), row.getLocationId())
                || !Objects.equals(before.getDepartmentId(), row.getDepartmentId())
                || !Objects.equals(before.getLegalEntityId(), row.getLegalEntityId())) {
            out.add(new Draft(Kind.TRANSFER, date, names.place(before), names.place(row), reason, by, at));
        }
        if (!Objects.equals(before.getReportingManagerId(), row.getReportingManagerId())) {
            out.add(new Draft(Kind.MANAGER, date, names.manager(before), names.manager(row), reason, by, at));
        }
        if (!Objects.equals(before.getEmploymentTypeId(), row.getEmploymentTypeId())) {
            out.add(new Draft(Kind.TYPE, date, names.type(before), names.type(row), reason, by, at));
        }
        if (before.getEmploymentStatus() != row.getEmploymentStatus()) {
            out.add(new Draft(Kind.STATUS, date, before.getEmploymentStatus().name(),
                    row.getEmploymentStatus().name(), reason, by, at));
        }
        if (row.getConfirmationDate() != null && !row.getConfirmationDate().equals(before.getConfirmationDate())) {
            out.add(new Draft(Kind.CONFIRMATION, date, before.getConfirmationDate() == null ? null
                    : before.getConfirmationDate().toString(), row.getConfirmationDate().toString(), reason, by, at));
        }
    }

    private String amount(EmployeePay row) {
        var annual = new BigDecimal(cipher.decrypt(PayService.PURPOSE, row.getAnnualCtcEncrypted()));
        return row.getCurrency() + " " + annual.toPlainString();
    }

    /** Names for the ids used by a person's job rows. */
    private final class Names {
        private final Map<UUID, String> designations;
        private final Map<UUID, String> departments;
        private final Map<UUID, String> branches;
        private final Map<UUID, String> grades;
        private final Map<UUID, String> types;
        private final Map<UUID, String> managers;

        Names(List<EmployeeJob> rows) {
            designations = organization.designationNames(ids(rows, EmployeeJob::getDesignationId));
            departments = organization.departmentNames(ids(rows, EmployeeJob::getDepartmentId));
            branches = organization.branchNames(ids(rows, EmployeeJob::getLocationId));
            grades = organization.gradeNames(ids(rows, EmployeeJob::getGradeId));
            types = organization.employmentTypeNames(ids(rows, EmployeeJob::getEmploymentTypeId));
            managers = access.names(ids(rows, EmployeeJob::getReportingManagerId));
        }

        /** "Staff Nurse (Grade 2)". */
        String post(EmployeeJob row) {
            var title = designations.getOrDefault(row.getDesignationId(), "");
            return row.getGradeId() == null ? title : title + " (" + grades.getOrDefault(row.getGradeId(), "") + ")";
        }

        /** "Kochi Main Hospital, Nursing". */
        String place(EmployeeJob row) {
            return branches.getOrDefault(row.getLocationId(), "") + ", "
                    + departments.getOrDefault(row.getDepartmentId(), "");
        }

        String manager(EmployeeJob row) {
            return row.getReportingManagerId() == null ? null : managers.get(row.getReportingManagerId());
        }

        String type(EmployeeJob row) {
            return types.getOrDefault(row.getEmploymentTypeId(), "");
        }
    }

    private static List<UUID> ids(List<EmployeeJob> rows, java.util.function.Function<EmployeeJob, UUID> pick) {
        return rows.stream().map(pick).filter(Objects::nonNull).distinct().toList();
    }
}

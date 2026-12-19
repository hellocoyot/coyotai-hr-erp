package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.PersonRecord;
import ai.coyot.hr.employee.domain.PersonRecord.Kind;
import ai.coyot.hr.employee.domain.PersonRecord.Rating;
import ai.coyot.hr.employee.infrastructure.PersonRecordRepository;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.privacy.FieldCipher;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Disciplinary and performance entries (simple for now; the full modules come in Phase 6). Only people who may manage
 * records see them, the details are locked like other sensitive values, entries are withdrawn and never deleted, and
 * every look is written to the audit log.
 */
@Service
public class PersonRecordService {

    static final String PURPOSE = "employee_records.details";
    static final int DAYS_AHEAD = 7;

    public record Details(LocalDate date, String title, String details, String reviewPeriod, Rating rating) {
    }

    @Schema(name = "PersonRecordView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            String details,
            String reviewPeriod,
            Rating rating,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            String enteredBy,
            Instant withdrawnAt,
            String withdrawnBy,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version) {
    }

    private final PersonRecordRepository records;
    private final EmployeeAccess access;
    private final UserDirectory users;
    private final FieldCipher cipher;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PersonRecordService(PersonRecordRepository records, EmployeeAccess access, UserDirectory users,
            FieldCipher cipher, AuditLog audit, TransactionTemplate transaction, Clock clock) {
        this.records = records;
        this.access = access;
        this.users = users;
        this.cipher = cipher;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    public List<View> list(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = access.recordsManageable(employeeId);
            var rows = records.findByEmployeeIdOrderByRecordDateDescCreatedAtDesc(employeeId);
            if (!rows.isEmpty()) {
                audit.recordAccess("Employee", employeeId, "disciplinary and performance entries of " + employee.getName());
            }
            var ids = rows.stream().flatMap(r -> java.util.stream.Stream.of(r.getCreatedBy(), r.getWithdrawnBy()))
                    .filter(Objects::nonNull).collect(Collectors.toSet());
            var people = ids.isEmpty() ? Map.<UUID, UserDirectory.Person>of() : users.byId(ids);
            return rows.stream().map(r -> view(r, people)).toList();
        });
    }

    public UUID add(UUID employeeId, Kind kind, Details in) {
        var scope = TenantContext.require(Permission.EMPLOYEE_RECORDS_MANAGE);
        return transaction.execute(tx -> {
            access.recordsManageable(employeeId);
            check(kind, in);
            var row = new PersonRecord(employeeId, kind);
            fill(row, in);
            row.touch(scope.userId(), clock.instant());
            return records.saveAndFlush(row).getId();
        });
    }

    public void update(UUID employeeId, UUID id, long version, Details in) {
        var scope = TenantContext.require(Permission.EMPLOYEE_RECORDS_MANAGE);
        try {
            transaction.executeWithoutResult(tx -> {
                access.recordsManageable(employeeId);
                var row = find(employeeId, id);
                if (row.getVersion() != version) {
                    throw new EmployeeException("record.changed");
                }
                if (!row.isActive()) {
                    throw new EmployeeException("record.withdrawn");
                }
                check(row.getKind(), in);
                fill(row, in);
                row.touch(scope.userId(), clock.instant());
                records.saveAndFlush(row);
            });
        } catch (OptimisticLockingFailureException e) {
            throw new EmployeeException("record.changed");
        }
    }

    /** Switches the entry off. It stays in the list, greyed, with who withdrew it and when. */
    public void withdraw(UUID employeeId, UUID id) {
        var scope = TenantContext.require(Permission.EMPLOYEE_RECORDS_MANAGE);
        transaction.executeWithoutResult(tx -> {
            access.recordsManageable(employeeId);
            var row = find(employeeId, id);
            if (!row.isActive()) {
                return;
            }
            row.setActive(false);
            row.setWithdrawnAt(clock.instant());
            row.setWithdrawnBy(scope.userId());
            row.touch(scope.userId(), clock.instant());
            records.saveAndFlush(row);
        });
    }

    private PersonRecord find(UUID employeeId, UUID id) {
        return records.findById(id).filter(r -> r.getEmployeeId().equals(employeeId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void check(Kind kind, Details in) {
        if (in.date() == null || in.title() == null || in.title().isBlank()) {
            throw new EmployeeException("record.required");
        }
        if (in.date().isBefore(JobService.EARLIEST) || in.date().isAfter(LocalDate.now(clock).plusDays(DAYS_AHEAD))) {
            throw new EmployeeException("record.date");
        }
        if (kind == Kind.DISCIPLINARY && (in.rating() != null || in.reviewPeriod() != null)) {
            throw new EmployeeException("record.fields");
        }
    }

    private void fill(PersonRecord row, Details in) {
        row.setRecordDate(in.date());
        row.setTitle(in.title().strip());
        row.setDetailsEncrypted(in.details() == null || in.details().isBlank() ? null
                : cipher.encrypt(PURPOSE, in.details().strip()));
        row.setReviewPeriod(in.reviewPeriod() == null || in.reviewPeriod().isBlank() ? null : in.reviewPeriod().strip());
        row.setRating(in.rating());
    }

    private View view(PersonRecord r, Map<UUID, UserDirectory.Person> people) {
        return new View(r.getId(), r.getKind(), r.getRecordDate(), r.getTitle(),
                r.getDetailsEncrypted() == null ? null : cipher.decrypt(PURPOSE, r.getDetailsEncrypted()),
                r.getReviewPeriod(), r.getRating(), r.isActive(), name(people, r.getCreatedBy()), r.getWithdrawnAt(),
                name(people, r.getWithdrawnBy()), r.getVersion());
    }

    private static String name(Map<UUID, UserDirectory.Person> people, UUID id) {
        return id == null || !people.containsKey(id) ? null : people.get(id).fullName();
    }
}

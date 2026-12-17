package ai.coyot.hr.tenancy.application;

import ai.coyot.hr.tenancy.infrastructure.MembershipRepository;
import ai.coyot.hr.tenancy.infrastructure.TenantRepository;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Work across all companies. For the platform module only: every method needs a platform scope. */
@Service
public class CompanyAdministration {

    public record Summary(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID planId,
            Integer employeeLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long people,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version) {
    }

    public record Found(List<Summary> items, long total) {
    }

    public record Person(UUID membershipId, String email, String fullName, String status) {
    }

    public record Counts(long active, long suspended, long closed, long people) {
    }

    private final TenantRepository tenants;
    private final MembershipRepository memberships;
    private final TransactionTemplate transaction;
    private final Clock clock;

    CompanyAdministration(TenantRepository tenants, MembershipRepository memberships,
            TransactionTemplate transaction, Clock clock) {
        this.tenants = tenants;
        this.memberships = memberships;
        this.transaction = transaction;
        this.clock = clock;
    }

    private static void requirePlatform() {
        if (!TenantContext.current().platform()) {
            throw new AccessDeniedException("Platform scope required");
        }
    }

    private static Summary summary(TenantRepository.CompanyRow row) {
        return new Summary(row.getId(), row.getName(), row.getStatus(), row.getPlanId(), row.getEmployeeLimit(),
                row.getPeople(), row.getCreatedAt(), row.getVersion());
    }

    public Found search(String search, String status, int page, int size) {
        requirePlatform();
        return transaction.execute(tx -> {
            var found = tenants.search(search == null ? "" : search.strip(), status == null ? "" : status,
                    PageRequest.of(page, size));
            return new Found(found.stream().map(CompanyAdministration::summary).toList(), found.getTotalElements());
        });
    }

    public Optional<Summary> find(UUID id) {
        requirePlatform();
        return transaction.execute(tx -> Optional.ofNullable(tenants.findRow(id)).map(CompanyAdministration::summary));
    }

    public List<Person> people(UUID companyId) {
        requirePlatform();
        return transaction.execute(tx -> memberships.findPeopleOf(companyId).stream()
                .map(p -> new Person(p.getId(), p.getEmail(), p.getFullName(), p.getStatus())).toList());
    }

    public Counts counts() {
        requirePlatform();
        return transaction.execute(tx -> new Counts(tenants.countByStatus("ACTIVE"),
                tenants.countByStatus("SUSPENDED"), tenants.countByStatus("CLOSED"), tenants.countActiveMembers()));
    }

    public void update(UUID id, String name, UUID planId, Integer employeeLimit, long version, UUID by) {
        requirePlatform();
        try {
            transaction.executeWithoutResult(tx -> {
                var tenant = tenants.findById(id).orElseThrow(() -> new CompanyException("company.missing"));
                if (tenant.getStatus().equals("CLOSED")) {
                    throw new CompanyException("company.closed");
                }
                if (tenant.getVersion() != version) {
                    throw new CompanyException("record.changed");
                }
                if (tenants.countByName(name.strip(), id) > 0) {
                    throw new CompanyException("name.taken");
                }
                tenant.update(name.strip(), planId, employeeLimit, by, clock.instant());
                tenants.flush();
            });
        } catch (DataIntegrityViolationException error) {
            throw new CompanyException("name.taken");
        } catch (org.springframework.orm.ObjectOptimisticLockingFailureException error) {
            throw new CompanyException("record.changed");
        }
    }

    /** ACTIVE and SUSPENDED can be switched back and forth; CLOSED is final. */
    public void setStatus(UUID id, String status, UUID by) {
        requirePlatform();
        if (!List.of("ACTIVE", "SUSPENDED", "CLOSED").contains(status)) {
            throw new CompanyException("status.invalid");
        }
        transaction.executeWithoutResult(tx -> {
            var tenant = tenants.findById(id).orElseThrow(() -> new CompanyException("company.missing"));
            if (tenant.getStatus().equals("CLOSED") && !status.equals("CLOSED")) {
                throw new CompanyException("company.closed");
            }
            tenant.setStatus(status, by, clock.instant());
        });
    }
}

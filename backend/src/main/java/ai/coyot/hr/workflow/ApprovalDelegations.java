package ai.coyot.hr.workflow;

import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Stand-ins: a person names someone to decide what is waiting for them while they are away. */
@Service
public class ApprovalDelegations {

    @Schema(name = "StandIn")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID personId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String personName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate startsOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate endsOn) {
    }

    @Schema(name = "StandIns")
    public record Mine(
            /** People I named to decide for me. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> given,
            /** People who named me. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> received) {
    }

    private final ApprovalDelegationRepository delegations;
    private final CompanyService company;
    private final UserDirectory users;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ApprovalDelegations(ApprovalDelegationRepository delegations, CompanyService company, UserDirectory users,
            TransactionTemplate transaction, Clock clock) {
        this.delegations = delegations;
        this.company = company;
        this.users = users;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Business dates for stand-ins are counted in UTC until each branch has its own time zone in use. */
    LocalDate today() {
        return LocalDate.now(clock.withZone(ZoneOffset.UTC));
    }

    public UUID add(UUID to, LocalDate startsOn, LocalDate endsOn) {
        var me = signedIn();
        if (to == null || to.equals(me)) {
            throw new WorkflowException("standin.self");
        }
        if (startsOn == null || endsOn == null || endsOn.isBefore(startsOn) || endsOn.isBefore(today())) {
            throw new WorkflowException("standin.dates");
        }
        if (!company.activeUserIds().contains(to)) {
            throw new WorkflowException("standin.person");
        }
        return transaction.execute(tx -> delegations.saveAndFlush(
                new ApprovalDelegation(me, to, startsOn, endsOn, clock.instant())).getId());
    }

    public void remove(UUID id) {
        var me = signedIn();
        transaction.executeWithoutResult(tx -> {
            var row = delegations.findById(id).orElseThrow(() -> new WorkflowException("standin.missing"));
            if (!row.getFromUserId().equals(me)) {
                throw new WorkflowException("standin.missing");
            }
            row.revoke(me, clock.instant());
            delegations.saveAndFlush(row);
        });
    }

    public Mine mine() {
        var me = signedIn();
        return transaction.execute(tx -> {
            var given = delegations.findByFromUserIdAndRevokedAtIsNullAndEndsOnGreaterThanEqualOrderByStartsOn(
                    me, today());
            var received = delegations.findByToUserIdAndRevokedAtIsNullAndEndsOnGreaterThanEqualOrderByStartsOn(
                    me, today());
            var ids = new HashSet<UUID>();
            given.forEach(d -> ids.add(d.getToUserId()));
            received.forEach(d -> ids.add(d.getFromUserId()));
            var names = ids.isEmpty() ? java.util.Map.<UUID, UserDirectory.Person>of() : users.byId(ids);
            return new Mine(
                    given.stream().map(d -> view(d, d.getToUserId(), names)).toList(),
                    received.stream().map(d -> view(d, d.getFromUserId(), names)).toList());
        });
    }

    /** The people whose work this person may decide today (themselves are not included). */
    Set<UUID> actingFor(UUID me) {
        return new HashSet<>(delegations
                .findByToUserIdAndRevokedAtIsNullAndEndsOnGreaterThanEqualOrderByStartsOn(me, today()).stream()
                .filter(d -> !d.getStartsOn().isAfter(today())).map(ApprovalDelegation::getFromUserId).toList());
    }

    /** The people who may decide in this person's place today. */
    List<UUID> standInsFor(Collection<UUID> people) {
        var out = new ArrayList<UUID>();
        for (var person : people) {
            delegations.findByFromUserIdAndRevokedAtIsNullAndEndsOnGreaterThanEqualOrderByStartsOn(person, today())
                    .stream().filter(d -> !d.getStartsOn().isAfter(today())).forEach(d -> out.add(d.getToUserId()));
        }
        return out;
    }

    private View view(ApprovalDelegation d, UUID person, java.util.Map<UUID, UserDirectory.Person> names) {
        var known = names.get(person);
        return new View(d.getId(), person, known == null ? "" : known.fullName(), d.getStartsOn(), d.getEndsOn());
    }

    private static UUID signedIn() {
        var scope = TenantContext.current();
        if (scope.userId() == null || scope.tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("Not signed in to a company");
        }
        return scope.userId();
    }
}

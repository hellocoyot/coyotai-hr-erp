package ai.coyot.hr.tenancy.application;

import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.domain.Membership;
import ai.coyot.hr.tenancy.domain.Tenant;
import ai.coyot.hr.tenancy.infrastructure.MembershipRepository;
import ai.coyot.hr.tenancy.infrastructure.TenantRepository;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CompanyService {

    public record MyCompany(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
    }

    public record Member(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID userId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status) {
    }

    public record Members(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Member> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
    }

    /** The plan every company started on, before plans could be chosen. */
    public static final UUID PILOT_PLAN = UUID.fromString("00000000-0000-7000-8000-000000000001");

    private final TenantRepository tenants;
    private final MembershipRepository memberships;
    private final UserDirectory users;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    CompanyService(TenantRepository tenants, MembershipRepository memberships, UserDirectory users,
            TransactionTemplate transaction, Clock clock, ApplicationEventPublisher events) {
        this.tenants = tenants;
        this.memberships = memberships;
        this.users = users;
        this.transaction = transaction;
        this.clock = clock;
        this.events = events;
    }

    /** The companies this person can work in. */
    public List<MyCompany> companiesOf(UUID userId) {
        return TenantContext.runAs(new TenantContext.Scope(userId, null), () -> transaction.execute(tx ->
                tenants.findCompaniesOf(userId).stream()
                        .map(row -> new MyCompany(row.getId(), row.getName()))
                        .toList()));
    }

    /** For the platform module only: creates a company and returns its id. */
    public UUID createCompany(String name, UUID by) {
        return createCompany(name, PILOT_PLAN, null, by);
    }

    /** For the platform module only: creates a company on a plan and returns its id. */
    public UUID createCompany(String name, UUID planId, Integer employeeLimit, UUID by) {
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        // The platform flag lets the name check see every company.
        return TenantContext.runAs(new TenantContext.Scope(by, id, java.util.Set.of(), false, true),
                () -> transaction.execute(tx -> {
                    if (tenants.countByName(name.strip(), id) > 0) {
                        throw new CompanyException("name.taken");
                    }
                    try {
                        tenants.saveAndFlush(new Tenant(id, name.strip(), planId, employeeLimit, by, clock.instant()));
                    } catch (org.springframework.dao.DataIntegrityViolationException error) {
                        throw new CompanyException("name.taken");
                    }
                    events.publishEvent(new CompanyCreated(id));
                    return id;
                }));
    }

    /** For the platform module only: adds a person to any company. */
    public UUID addMember(UUID companyId, UUID userId, boolean companyAdmin, UUID by) {
        return TenantContext.runAs(new TenantContext.Scope(by, companyId), () -> transaction.execute(tx -> {
            if (!tenants.existsById(companyId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            // Someone removed earlier keeps the same membership and can be brought back.
            var membership = memberships.findByUserId(userId).orElse(null);
            if (membership == null) {
                membership = memberships.saveAndFlush(new Membership(userId, by, clock.instant()));
            } else if (membership.getStatus().equals("ACTIVE")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            } else {
                membership.reactivate(by, clock.instant());
            }
            var id = membership.getId();
            events.publishEvent(new MemberAdded(id, companyAdmin, by));
            return id;
        }));
    }

    /** Members of the active company. */
    public Members members(int page, int size) {
        TenantContext.require(Permission.MEMBERS_VIEW);
        return transaction.execute(tx -> {
            var found = memberships.findAllByOrderByCreatedAtAscIdAsc(PageRequest.of(page, size));
            var people = users.byId(found.stream().map(Membership::getUserId).toList());
            var items = found.stream().map(m -> {
                var person = people.get(m.getUserId());
                return new Member(m.getId(), person.email(), person.fullName(), m.getUserId(), m.getStatus());
            }).toList();
            return new Members(items, found.getTotalElements());
        });
    }

    /** Adds a person to the active company, inviting them if they are new. */
    public UUID invite(String email, String fullName) {
        var scope = TenantContext.require(Permission.MEMBERS_MANAGE);
        var userId = users.findOrInvite(email, fullName);
        return addMember(scope.tenantId(), userId, false, scope.userId());
    }

    /** A person invited by name and email: who they are, and whether they were already in this company. */
    public record Invited(UUID userId, UUID membershipId, boolean alreadyMember) {
    }

    /**
     * Like {@link #invite}, but an existing member is not an error, and the person's id is returned so another
     * module (employees) can link its record to the sign-in account.
     */
    public Invited inviteMember(String email, String fullName) {
        var scope = TenantContext.require(Permission.MEMBERS_MANAGE);
        var userId = users.findOrInvite(email, fullName);
        var existing = transaction.execute(tx -> memberships.findByUserId(userId)
                .filter(m -> m.getStatus().equals("ACTIVE")).map(Membership::getId).orElse(null));
        if (existing != null) {
            return new Invited(userId, existing, true);
        }
        return new Invited(userId, addMember(scope.tenantId(), userId, false, scope.userId()), false);
    }

    /** The employee limit of the active company, if its plan sets one. */
    public Optional<Integer> employeeLimit() {
        var company = TenantContext.current().tenantId();
        return transaction.execute(tx -> tenants.findById(company).map(Tenant::getEmployeeLimit));
    }

    public void deactivate(UUID membershipId) {
        var scope = TenantContext.require(Permission.MEMBERS_MANAGE);
        transaction.executeWithoutResult(tx -> {
            // Another company's id is simply not found.
            var membership = memberships.findById(membershipId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (membership.getUserId().equals(scope.userId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot remove yourself");
            }
            // Lets other modules refuse, for example removing an administrator.
            events.publishEvent(new MemberRemoval(membershipId));
            membership.deactivate(scope.userId(), clock.instant());
        });
    }

    /** The companies that are in use (not suspended or closed), for jobs that work through every company. */
    public List<UUID> activeCompanyIds() {
        return TenantContext.runAs(TenantContext.Scope.forPlatform(null),
                () -> transaction.execute(tx -> tenants.findActiveIds()));
    }

    /** How many people can sign in to the active company. */
    public long activeMemberCount() {
        if (TenantContext.current().tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("No active company");
        }
        return transaction.execute(tx -> memberships.countByStatus("ACTIVE"));
    }

    /** The people who can sign in to the active company (their user ids). */
    public List<UUID> activeUserIds() {
        if (TenantContext.current().tenantId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("No active company");
        }
        return transaction.execute(tx -> memberships.findAll().stream()
                .filter(m -> m.getStatus().equals("ACTIVE")).map(Membership::getUserId).toList());
    }

    /** True if the current company has this member. */
    public boolean isMember(UUID membershipId) {
        return transaction.execute(tx -> memberships.findById(membershipId).isPresent());
    }

    public Optional<UUID> membershipIdOf(UUID userId) {
        return transaction.execute(tx -> memberships.findByUserId(userId).map(Membership::getId));
    }

    /** The membership of this person in the active company, if they have not been removed. */
    public Optional<UUID> activeMembershipIdOf(UUID userId) {
        return transaction.execute(tx -> memberships.findByUserId(userId)
                .filter(m -> m.getStatus().equals("ACTIVE")).map(Membership::getId));
    }

    public List<UUID> activeAmong(List<UUID> membershipIds) {
        return transaction.execute(tx -> memberships.findAllById(membershipIds).stream()
                .filter(m -> m.getStatus().equals("ACTIVE")).map(Membership::getId).toList());
    }
}

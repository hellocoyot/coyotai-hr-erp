package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeavePolicy;
import ai.coyot.hr.leave.domain.LeavePolicyRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRuleRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.tenancy.application.CompanyCreated;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Setup → Leave types: the kinds of leave a company gives. Eight to start with, and the company's own. */
@Service
public class LeaveTypeService {

    static final int MOST_TYPES = 50;

    @Schema(name = "LeaveTypeView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String shortCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeaveType.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean paid,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            /** A policy has rules for it (now, earlier or later), so paid or unpaid can no longer change. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean inPolicies) {
    }

    private final LeaveTypeRepository types;
    private final LeavePolicyRuleRepository rules;
    private final LeavePolicyRepository policies;
    private final JdbcTemplate jdbc;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveTypeService(LeaveTypeRepository types, LeavePolicyRuleRepository rules, LeavePolicyRepository policies,
            JdbcTemplate jdbc, OrganizationLookup organization, TransactionTemplate transaction, Clock clock) {
        this.organization = organization;
        this.types = types;
        this.rules = rules;
        this.policies = policies;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Gives a new company its starting types, in the transaction that creates it. */
    @EventListener
    void addStarting(CompanyCreated event) {
        jdbc.update("""
                insert into leave_types (id, tenant_id, name, short_code, kind, paid, starting_code, sort_order, active,
                                         created_at, updated_at, version)
                select uuidv7(), ?, name, short_code, kind, paid, code, sort_order, active, now(), now(), 0
                from leave_starting_types
                """, event.companyId());
    }

    public List<View> list() {
        TenantContext.require(Permission.LEAVE_SETUP);
        return transaction.execute(tx -> {
            var used = rules.findAll().stream().map(LeavePolicyRule::getLeaveTypeId).collect(Collectors.toSet());
            return types.findAllByOrderBySortOrderAscNameAscIdAsc().stream().map(t -> new View(t.getId(),
                    t.getVersion(), t.getName(), t.getShortCode(), t.getKind(), t.isPaid(), t.isActive(),
                    used.contains(t.getId()))).toList();
        });
    }

    public UUID save(UUID id, Long version, String typedName, String typedCode, boolean paid) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        var name = typedName == null ? "" : typedName.strip();
        var code = typedCode == null ? "" : typedCode.strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new LeaveException("leave-type.name");
        }
        if (code.isEmpty() || code.length() > 10) {
            throw new LeaveException("leave-type.code");
        }
        try {
            return transaction.execute(tx -> {
                LeaveType type;
                if (id == null) {
                    if (types.count() >= MOST_TYPES) {
                        throw new LeaveException("leave-type.too-many");
                    }
                    type = new LeaveType();
                    type.setPaid(paid);
                } else {
                    type = find(id);
                    if (!type.getVersion().equals(version)) {
                        throw new LeaveException("record.changed");
                    }
                    if (type.isPaid() != paid) {
                        // It would rewrite how earlier leave is paid; a new type keeps the old one as it was.
                        if (type.getKind() != LeaveType.Kind.STANDARD || rules.existsByLeaveTypeId(id)) {
                            throw new LeaveException("leave-type.paid-fixed");
                        }
                        type.setPaid(paid);
                    }
                }
                type.setName(name);
                type.setShortCode(code);
                type.touch(scope.userId(), clock.instant());
                return types.saveAndFlush(type).getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new LeaveException("leave-type.name-taken");
        }
    }

    /** A type that a policy gives today or later is taken out of the policy first; loss of pay is always there. */
    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var type = find(id);
            if (!active) {
                if (type.getKind() == LeaveType.Kind.LOSS_OF_PAY) {
                    throw new LeaveException("leave-type.always-on");
                }
                var using = policiesGiving(id);
                if (!using.isEmpty()) {
                    throw new LeaveException("leave-type.in-policy", using);
                }
            }
            type.setActive(active);
            type.touch(scope.userId(), clock.instant());
        });
    }

    /** The names of the policies whose rules include this type today or from a later date. */
    private List<String> policiesGiving(UUID typeId) {
        var today = organization.today(clock.instant());
        var givesNowOrLater = new HashMap<UUID, Boolean>();
        for (var row : rules.findByLeaveTypeIdOrderByValidFromAsc(typeId)) { // oldest first
            var before = givesNowOrLater.getOrDefault(row.getPolicyId(), false);
            givesNowOrLater.put(row.getPolicyId(),
                    row.getValidFrom().isAfter(today) ? before || row.isIncluded() : row.isIncluded());
        }
        return policies.findAllById(givesNowOrLater.entrySet().stream().filter(java.util.Map.Entry::getValue)
                .map(java.util.Map.Entry::getKey).toList()).stream().map(LeavePolicy::getName).sorted().toList();
    }

    private LeaveType find(UUID id) {
        return types.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}

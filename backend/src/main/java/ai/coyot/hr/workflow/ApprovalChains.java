package ai.coyot.hr.workflow;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The kinds of request and the chain each company uses for them. */
@Service
public class ApprovalChains {

    static final Set<String> OPERATORS = Set.of("GT", "GTE", "LT", "LTE", "EQ", "NE");
    static final int MAX_STEPS = 10;

    @Schema(name = "ApprovalStepSetting")
    public record StepSetting(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StepKind kind,
            String builtin,
            UUID roleId,
            String roleName,
            UUID userId,
            String userName,
            String conditionField,
            String conditionOp,
            String conditionValue) {
    }

    @Schema(name = "ApprovalChainSetting")
    public record ChainSetting(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean customised,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> conditionFields,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<StepSetting> steps) {
    }

    private final Map<String, ApprovalType> types = new LinkedHashMap<>();
    private final ApprovalChainRepository chains;
    private final RoleLookup roles;
    private final CompanyService company;
    private final UserDirectory users;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ApprovalChains(List<ApprovalType> registered, ApprovalChainRepository chains, RoleLookup roles,
            CompanyService company, UserDirectory users, TransactionTemplate transaction, Clock clock) {
        registered.stream().sorted(Comparator.comparing(ApprovalType::code)).forEach(t -> types.put(t.code(), t));
        if (types.size() != registered.size()) {
            throw new IllegalStateException("Two approval types share a code");
        }
        this.chains = chains;
        this.roles = roles;
        this.company = company;
        this.users = users;
        this.transaction = transaction;
        this.clock = clock;
    }

    private ApprovalType typeOf(String code) {
        var type = types.get(code);
        if (type == null) {
            throw new WorkflowException("approval.type.unknown");
        }
        return type;
    }

    /** The kinds of request people may start themselves. */
    public List<ApprovalType> startableTypes() {
        return types.values().stream().filter(ApprovalType::startable).toList();
    }

    public ApprovalType type(String code) {
        return typeOf(code);
    }

    List<ApprovalType> types() {
        return List.copyOf(types.values());
    }

    /** The chain in force for the current company: its own, or the type's default. */
    List<StepDef> effective(String type) {
        var kind = type(type);
        return transaction.execute(tx -> chains.findByType(type).map(ApprovalChain::defs).orElse(kind.defaultSteps()));
    }

    // ----- settings screen (workflow.manage) -----

    public List<ChainSetting> settings() {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        return transaction.execute(tx -> {
            var custom = new java.util.HashMap<String, List<StepDef>>();
            chains.findAll().forEach(c -> custom.put(c.getType(), c.defs()));
            return types.values().stream().map(t -> setting(t, custom.get(t.code()))).toList();
        });
    }

    public void save(String type, List<StepDef> steps) {
        var scope = TenantContext.require(Permission.WORKFLOW_MANAGE);
        var kind = type(type);
        validate(kind, steps);
        transaction.executeWithoutResult(tx -> {
            var chain = chains.findByType(type).orElseGet(() -> new ApprovalChain(type));
            chain.write(steps, scope.userId(), clock.instant());
            chains.saveAndFlush(chain);
        });
    }

    /** Goes back to the type's default chain. Requests already under way keep the steps they started with. */
    public void reset(String type) {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        type(type);
        transaction.executeWithoutResult(tx -> chains.findByType(type).ifPresent(chains::delete));
    }

    private void validate(ApprovalType type, List<StepDef> steps) {
        if (steps == null || steps.isEmpty()) {
            throw new WorkflowException("chain.empty");
        }
        if (steps.size() > MAX_STEPS) {
            throw new WorkflowException("chain.too-long");
        }
        var choices = roles.choices();
        var people = company.activeUserIds();
        for (var step : steps) {
            if (step.kind() == null) {
                throw new WorkflowException("chain.step");
            }
            var needsRole = step.kind() == StepKind.ROLE;
            var hasBuiltin = step.builtin() != null;
            var hasRole = step.roleId() != null;
            if (needsRole) {
                if (hasBuiltin == hasRole || step.userId() != null) {
                    throw new WorkflowException("chain.role");
                }
                var known = choices.stream().anyMatch(c ->
                        hasBuiltin ? step.builtin().equals(c.builtin()) : step.roleId().equals(c.roleId()));
                if (!known) {
                    throw new WorkflowException("chain.role");
                }
            } else if (hasBuiltin || hasRole) {
                throw new WorkflowException("chain.step");
            }
            if (step.kind() == StepKind.PERSON) {
                if (step.userId() == null || !people.contains(step.userId())) {
                    throw new WorkflowException("chain.person");
                }
            } else if (step.userId() != null) {
                throw new WorkflowException("chain.step");
            }
            var any = step.conditionField() != null || step.conditionOp() != null || step.conditionValue() != null;
            if (any) {
                if (step.conditionField() == null || step.conditionOp() == null || step.conditionValue() == null
                        || !type.conditionFields().contains(step.conditionField())
                        || !OPERATORS.contains(step.conditionOp()) || step.conditionValue().length() > 100
                        || step.conditionValue().isBlank()) {
                    throw new WorkflowException("chain.condition");
                }
                if (!step.conditionOp().equals("EQ") && !step.conditionOp().equals("NE")
                        && number(step.conditionValue()) == null) {
                    throw new WorkflowException("chain.condition");
                }
            }
        }
    }

    private ChainSetting setting(ApprovalType type, List<StepDef> custom) {
        var defs = custom == null ? type.defaultSteps() : custom;
        var roleNames = new java.util.HashMap<UUID, String>();
        roles.choices().stream().filter(c -> c.roleId() != null).forEach(c -> roleNames.put(c.roleId(), c.name()));
        var userIds = defs.stream().map(StepDef::userId).filter(java.util.Objects::nonNull).toList();
        var names = userIds.isEmpty() ? Map.<UUID, UserDirectory.Person>of() : users.byId(userIds);
        var steps = defs.stream().map(d -> new StepSetting(d.kind(), d.builtin(), d.roleId(),
                d.roleId() == null ? null : roleNames.get(d.roleId()), d.userId(),
                d.userId() == null || names.get(d.userId()) == null ? null : names.get(d.userId()).fullName(),
                d.conditionField(), d.conditionOp(), d.conditionValue())).toList();
        return new ChainSetting(type.code(), type.label(), custom != null, type.conditionFields(), steps);
    }

    /** Does this step apply to a request with this payload? A missing or non-matching-type value counts as "yes". */
    static boolean applies(StepDef step, Map<String, String> payload) {
        if (step.conditionField() == null) {
            return true;
        }
        var actual = payload.get(step.conditionField());
        if (actual == null) {
            return true;
        }
        var op = step.conditionOp();
        if (op.equals("EQ")) {
            return actual.strip().equalsIgnoreCase(step.conditionValue().strip());
        }
        if (op.equals("NE")) {
            return !actual.strip().equalsIgnoreCase(step.conditionValue().strip());
        }
        var left = number(actual);
        var right = number(step.conditionValue());
        if (left == null || right == null) {
            return true;
        }
        var order = left.compareTo(right);
        return switch (op) {
            case "GT" -> order > 0;
            case "GTE" -> order >= 0;
            case "LT" -> order < 0;
            case "LTE" -> order <= 0;
            default -> true;
        };
    }

    private static BigDecimal number(String text) {
        try {
            return new BigDecimal(text.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

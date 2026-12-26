package ai.coyot.hr.workflow;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.organization.application.OrganizationLookup;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The kinds of request and the chain each company uses for them. */
@Service
public class ApprovalChains {

    static final Set<String> OPERATORS = Set.of("GT", "GTE", "LT", "LTE", "EQ", "NE");
    static final int MAX_STEPS = 10;
    static final int MAX_GROUPS = 50;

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
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<StepSetting> steps,
            /** The kinds the requests are split into, such as the kinds of leave; empty for most. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ApprovalKinds.Kind> kinds,
            /** Different steps for some requests; the first that fits is used, otherwise {@code steps}. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<GroupSetting> groups) {
    }

    @Schema(name = "ApprovalGroupSetting")
    public record GroupSetting(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> branchIds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> departmentIds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> kindIds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<StepSetting> steps) {
    }

    /** Who and what different steps are for. An empty list means all. */
    public record For(List<UUID> branches, List<UUID> departments, List<String> kinds) {
    }

    @Schema(name = "ApprovalPlace")
    public record PlaceChoice(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active) {
    }

    @Schema(name = "ApprovalPlaces")
    public record PlaceChoices(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PlaceChoice> branches,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PlaceChoice> departments) {
    }

    private final Map<String, ApprovalType> types = new LinkedHashMap<>();
    private final ApprovalChainRepository chains;
    private final RoleLookup roles;
    private final CompanyService company;
    private final UserDirectory users;
    private final OrganizationLookup organization;
    private final ObjectProvider<ApprovalKinds> kinds;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ApprovalChains(List<ApprovalType> registered, ApprovalChainRepository chains, RoleLookup roles,
            CompanyService company, UserDirectory users, OrganizationLookup organization,
            ObjectProvider<ApprovalKinds> kinds, JdbcTemplate jdbc, TransactionTemplate transaction, Clock clock) {
        this.organization = organization;
        this.kinds = kinds;
        this.jdbc = jdbc;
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

    /**
     * The steps for one request of the current company: the first of its different steps that fit where the requester
     * works and the kind of request, otherwise the company's standard steps, otherwise the type's default.
     */
    List<StepDef> effective(String type, Optional<RoleLookup.Place> place, String subjectRef) {
        var known = type(type);
        return transaction.execute(tx -> {
            var own = chains.findByTypeOrderByPositionAscIdAsc(type);
            var special = own.stream().filter(c -> c.getPosition() > 0).toList();
            if (!special.isEmpty()) {
                var kind = subjectRef == null ? null
                        : kindsOf(type).flatMap(k -> k.kindOf(type, subjectRef)).orElse(null);
                var found = special.stream().filter(c -> c.fits(place.map(RoleLookup.Place::branch).orElse(null),
                        place.map(RoleLookup.Place::department).orElse(null), kind)).findFirst();
                if (found.isPresent()) {
                    return found.get().defs();
                }
            }
            return own.stream().filter(c -> c.getPosition() == 0).findFirst().map(ApprovalChain::defs)
                    .orElse(known.defaultSteps());
        });
    }

    private Optional<ApprovalKinds> kindsOf(String type) {
        return kinds.stream().filter(k -> k.types().contains(type)).findFirst();
    }

    // ----- settings screen (workflow.manage) -----

    public List<ChainSetting> settings() {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        return transaction.execute(tx -> {
            var own = chains.findAll().stream().sorted(Comparator.comparing(ApprovalChain::getPosition)
                    .thenComparing(ApprovalChain::getId)).collect(Collectors.groupingBy(ApprovalChain::getType));
            return types.values().stream().map(t -> setting(t, own.getOrDefault(t.code(), List.of()))).toList();
        });
    }

    /** The branches and departments that different steps can be for. */
    public PlaceChoices places() {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        return new PlaceChoices(choices(organization.branchesByName()), choices(organization.departmentsByName()));
    }

    private static List<PlaceChoice> choices(Map<String, OrganizationLookup.Entry> found) {
        return found.values().stream().map(e -> new PlaceChoice(e.id(), e.name(), e.active()))
                .sorted(Comparator.comparing(PlaceChoice::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Adds different steps for some requests, after the ones that are there, or changes them ({@code id}). */
    public UUID saveGroup(String type, UUID id, For who, List<StepDef> steps) {
        var scope = TenantContext.require(Permission.WORKFLOW_MANAGE);
        var kind = type(type);
        validate(kind, steps);
        return transaction.execute(tx -> {
            oneAtATime(type);
            validate(kind, who);
            var groups = groups(type);
            if (id == null && groups.size() >= MAX_GROUPS) {
                throw new WorkflowException("chain.groups");
            }
            var chain = id == null ? new ApprovalChain(type, groups.isEmpty() ? 1 : groups.getLast().getPosition() + 1)
                    : group(groups, id);
            chain.setFor(who.branches(), who.departments(), who.kinds());
            chain.write(steps, scope.userId(), clock.instant());
            return chains.saveAndFlush(chain).getId();
        });
    }

    /** Requests already under way keep the steps they started with. */
    public void removeGroup(String type, UUID id) {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        type(type);
        transaction.executeWithoutResult(tx -> {
            oneAtATime(type);
            chains.delete(group(groups(type), id));
        });
    }

    /** Puts the different steps in this order; {@code ids} must name each of them once. */
    public void orderGroups(String type, List<UUID> ids) {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        type(type);
        transaction.executeWithoutResult(tx -> {
            oneAtATime(type);
            var groups = groups(type);
            if (ids.size() != groups.size() || !Set.copyOf(ids).equals(groups.stream().map(ApprovalChain::getId)
                    .collect(Collectors.toSet()))) {
                throw new WorkflowException("chain.changed");
            }
            groups.forEach(g -> g.setPosition(ids.indexOf(g.getId()) + 1));
            chains.saveAllAndFlush(groups);
        });
    }

    private List<ApprovalChain> groups(String type) {
        return chains.findByTypeOrderByPositionAscIdAsc(type).stream().filter(c -> c.getPosition() > 0).toList();
    }

    private static ApprovalChain group(List<ApprovalChain> groups, UUID id) {
        return groups.stream().filter(g -> g.getId().equals(id)).findFirst()
                .orElseThrow(() -> new WorkflowException("chain.changed"));
    }

    /** One change of the different steps at a time per company and kind of request, or two could take the same place. */
    private void oneAtATime(String type) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))",
                "approval-chains:" + TenantContext.current().tenantId() + ":" + type);
    }

    private void validate(ApprovalType type, For who) {
        if (who.branches().isEmpty() && who.departments().isEmpty() && who.kinds().isEmpty()) {
            throw new WorkflowException("chain.who");
        }
        var known = kindsOf(type.code()).map(k -> k.all().stream().map(ApprovalKinds.Kind::id).collect(Collectors.toSet()))
                .orElse(Set.of());
        if (!organization.hasAllBranches(Set.copyOf(who.branches()))
                || !organization.hasAllDepartments(Set.copyOf(who.departments())) || !known.containsAll(who.kinds())) {
            throw new WorkflowException("chain.who-unknown");
        }
    }

    public void save(String type, List<StepDef> steps) {
        var scope = TenantContext.require(Permission.WORKFLOW_MANAGE);
        var kind = type(type);
        validate(kind, steps);
        transaction.executeWithoutResult(tx -> {
            var chain = chains.findByTypeAndPosition(type, 0).orElseGet(() -> new ApprovalChain(type));
            chain.write(steps, scope.userId(), clock.instant());
            chains.saveAndFlush(chain);
        });
    }

    /** Goes back to the type's default chain. Requests already under way keep the steps they started with. */
    public void reset(String type) {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        type(type);
        transaction.executeWithoutResult(tx -> chains.findByTypeAndPosition(type, 0).ifPresent(chains::delete));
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

    /** @param own the company's chains of this type in order: its standard steps, if any, and its different steps */
    private ChainSetting setting(ApprovalType type, List<ApprovalChain> own) {
        var standard = own.stream().filter(c -> c.getPosition() == 0).findFirst();
        return new ChainSetting(type.code(), type.label(), standard.isPresent(), type.conditionFields(),
                steps(standard.map(ApprovalChain::defs).orElse(type.defaultSteps())),
                kindsOf(type.code()).map(ApprovalKinds::all).orElse(List.of()),
                own.stream().filter(c -> c.getPosition() > 0).map(c -> new GroupSetting(c.getId(), c.branches(),
                        c.departments(), c.kinds(), steps(c.defs()))).toList());
    }

    private List<StepSetting> steps(List<StepDef> defs) {
        var roleNames = new java.util.HashMap<UUID, String>();
        roles.choices().stream().filter(c -> c.roleId() != null).forEach(c -> roleNames.put(c.roleId(), c.name()));
        var userIds = defs.stream().map(StepDef::userId).filter(java.util.Objects::nonNull).toList();
        var names = userIds.isEmpty() ? Map.<UUID, UserDirectory.Person>of() : users.byId(userIds);
        return defs.stream().map(d -> new StepSetting(d.kind(), d.builtin(), d.roleId(),
                d.roleId() == null ? null : roleNames.get(d.roleId()), d.userId(),
                d.userId() == null || names.get(d.userId()) == null ? null : names.get(d.userId()).fullName(),
                d.conditionField(), d.conditionOp(), d.conditionValue())).toList();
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

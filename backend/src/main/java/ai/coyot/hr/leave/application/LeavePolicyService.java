package ai.coyot.hr.leave.application;

import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.leave.domain.LeavePolicy;
import ai.coyot.hr.leave.domain.LeavePolicyOrder;
import ai.coyot.hr.leave.domain.LeavePolicyPeople;
import ai.coyot.hr.leave.domain.LeavePolicyPeople.Audience;
import ai.coyot.hr.leave.domain.LeavePolicyRule;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeavePolicyOrderRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyPeopleRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRuleRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Setup → Leave policies. Who a policy is for, the order the policies are tried in, and the rules of each kind of
 * leave all count from a date, so earlier days keep what they had; a date in or before a locked month is refused.
 */
@Service
public class LeavePolicyService {

    static final int MOST_POLICIES = 100;
    private static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(2100, 12, 31);

    /** What a new policy starts from. */
    @Schema(name = "LeavePolicyStart")
    public enum Start { TEMPLATE, COPY, EMPTY }

    @Schema(name = "LeavePolicyAudience")
    public record People(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> branchIds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> employmentTypeIds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> categoryIds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> gradeIds) {

        Audience audience() {
            return new Audience(clean(branchIds), clean(employmentTypeIds), clean(categoryIds), clean(gradeIds));
        }

        private static List<UUID> clean(List<UUID> ids) {
            return ids == null ? List.of() : ids.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        }

        static People of(Audience a) {
            return new People(a.branches(), a.employmentTypes(), a.categories(), a.grades());
        }
    }

    /** A policy as it is today (or on its first day, when it starts later). */
    @Schema(name = "LeavePolicyView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID legalEntityId,
            /** From a country template and not confirmed yet. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean sample,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate startsOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) People people,
            /** A saved change of who it is for that does not count yet. */
            LocalDate nextPeopleChange,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> leaveTypes) {
    }

    @Schema(name = "LeavePolicyRuleView")
    public record RuleView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID leaveTypeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            /** A saved change of this rule that does not count yet. */
            LocalDate nextChange,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeaveRule rule) {
    }

    /** One value that changed. The field is translated by the screen; names are written out. */
    @Schema(name = "LeavePolicyChange")
    public record Change(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String field, String from, String to) {
    }

    @Schema(name = "LeaveHistoryKind")
    public enum HistoryKind { STARTED, PEOPLE, ORDER, RULE_ADDED, RULE_CHANGED, RULE_REMOVED }

    @Schema(name = "LeavePolicyHistoryLine")
    public record HistoryLine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) HistoryKind kind,
            String leaveType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Change> changes,
            String by,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at) {
    }

    @Schema(name = "LeavePolicyDetail")
    public record Detail(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) View policy,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RuleView> rules,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<HistoryLine> history) {
    }

    private final LeavePolicyRepository policies;
    private final LeavePolicyPeopleRepository people;
    private final LeavePolicyOrderRepository orders;
    private final LeavePolicyRuleRepository rules;
    private final LeaveTypeRepository types;
    private final PolicyBook book;
    private final LeaveTemplates templates;
    private final LeaveSettingsService settings;
    private final OrganizationLookup organization;
    private final UserDirectory users;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeavePolicyService(LeavePolicyRepository policies, LeavePolicyPeopleRepository people,
            LeavePolicyOrderRepository orders, LeavePolicyRuleRepository rules, LeaveTypeRepository types,
            PolicyBook book, LeaveTemplates templates, LeaveSettingsService settings, OrganizationLookup organization,
            UserDirectory users, TransactionTemplate transaction, Clock clock) {
        this.policies = policies;
        this.people = people;
        this.orders = orders;
        this.rules = rules;
        this.types = types;
        this.book = book;
        this.templates = templates;
        this.settings = settings;
        this.organization = organization;
        this.users = users;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- reading -----

    /** Every policy, by legal company, in the order they are tried today. */
    public List<View> list() {
        TenantContext.require(Permission.LEAVE_SETUP);
        return transaction.execute(tx -> {
            var pages = book.open();
            var names = typesInOrder();
            var today = organization.today(clock.instant());
            return pages.policies().stream().map(LeavePolicy::getLegalEntityId).distinct()
                    .flatMap(e -> pages.inOrder(e, today).stream()).map(p -> view(p, pages, names)).toList();
        });
    }

    public Detail detail(UUID id) {
        TenantContext.require(Permission.LEAVE_SETUP);
        return transaction.execute(tx -> {
            var policy = find(id);
            var pages = book.open();
            var names = typesInOrder();
            var day = shownDay(id, pages);
            var shown = new ArrayList<RuleView>();
            for (var type : names) {
                pages.ruleOn(id, type.getId(), day).ifPresent(r -> shown.add(new RuleView(type.getId(),
                        r.getValidFrom(), next(pages.ofType(id, type.getId()), LeavePolicyRule::getValidFrom, day),
                        r.rule())));
            }
            return new Detail(view(policy, pages, names), shown, history(policy, pages, names));
        });
    }

    // ----- changing -----

    /**
     * Makes a policy that counts from a day (today when empty), after the others in the order. Its rules come from the
     * country template, another policy as it is on that day, or nothing. Switched-off types are left out.
     */
    public UUID create(String typedName, UUID legalEntityId, Start start, UUID copyFrom, People who,
            LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        var name = name(typedName);
        var from = day(requestedFrom);
        return write(() -> {
            settings.requireEntity(legalEntityId);
            if (policies.count() >= MOST_POLICIES) {
                throw new LeaveException("leave-policy.too-many");
            }
            var audience = who == null ? Audience.EVERYONE : who.audience();
            requirePeople(legalEntityId, audience, Audience.EVERYONE);
            settings.requireOpen(legalEntityId, from);
            var usable = typesInOrder().stream().filter(LeaveType::isActive).toList();
            var sample = false;
            Function<LeaveType, Optional<LeaveRule>> source;
            if (start == Start.TEMPLATE) {
                var country = organization.countryOfLegalEntity(legalEntityId).orElseThrow();
                var template = templates.rules(country, from);
                if (template.isEmpty()) {
                    throw new LeaveException("leave-policy.no-template");
                }
                sample = true;
                source = t -> Optional.ofNullable(t.getStartingCode()).map(template::get);
            } else if (start == Start.COPY) {
                var original = policies.findById(copyFrom == null ? new UUID(0, 0) : copyFrom)
                        .orElseThrow(() -> new LeaveException("leave-policy.copy"));
                var pages = book.open();
                var starts = pages.people().apply(original.getId()).getFirst().getValidFrom();
                var day = from.isBefore(starts) ? starts : from;
                sample = original.isSample();
                source = t -> pages.ruleOn(original.getId(), t.getId(), day).map(LeavePolicyRule::rule);
            } else if (start == Start.EMPTY) {
                source = t -> Optional.empty();
            } else {
                throw new LeaveException("leave-policy.start");
            }
            var policy = new LeavePolicy(name, legalEntityId, sample);
            policy.touch(scope.userId(), clock.instant());
            var id = policies.saveAndFlush(policy).getId();
            var first = new LeavePolicyPeople(id, from);
            first.set(true, audience);
            first.touch(scope.userId(), clock.instant());
            people.save(first);
            for (var type : usable) {
                source.apply(type).ifPresent(rule -> {
                    var row = new LeavePolicyRule(id, type.getId(), from);
                    row.set(true, LeaveRuleChecks.check(type.getKind(), rule));
                    row.touch(scope.userId(), clock.instant());
                    rules.save(row);
                });
            }
            return id;
        }, "leave-policy.name-taken");
    }

    /** Changes the name (at once) and who it is for or whether it is on (from a day; today when empty). */
    public void change(UUID id, Long version, String typedName, boolean active, People who, LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        var name = name(typedName);
        write(() -> {
            var policy = open(id, version);
            var rows = people.findByPolicyIdOrderByValidFromAsc(id);
            var audience = who == null ? Audience.EVERYONE : who.audience();
            var from = changeDay(rows, requestedFrom);
            var inForce = PolicyBook.latest(rows, LeavePolicyPeople::getValidFrom, from).orElseThrow();
            if (inForce.isActive() != active || !inForce.audience().equals(audience)) {
                requirePeople(policy.getLegalEntityId(), audience, inForce.audience());
                settings.requireOpen(policy.getLegalEntityId(), from);
                var row = rows.stream().filter(r -> r.getValidFrom().equals(from)).findFirst()
                        .orElseGet(() -> new LeavePolicyPeople(id, from));
                row.set(active, audience);
                row.touch(scope.userId(), clock.instant());
                people.save(row);
            }
            policy.setName(name);
            policy.touch(scope.userId(), clock.instant());
            policies.saveAndFlush(policy);
            return null;
        }, "leave-policy.name-taken");
    }

    /** HR has checked the starting values: the policy stops being marked SAMPLE. */
    public void confirm(UUID id) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        transaction.executeWithoutResult(tx -> {
            var policy = find(id);
            policy.setSample(false);
            policy.touch(scope.userId(), clock.instant());
        });
    }

    /** Changes the order a legal company's policies are tried in, from a day (today when empty). */
    public void order(UUID legalEntityId, List<UUID> ids, LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        var from = day(requestedFrom);
        write(() -> {
            settings.requireEntity(legalEntityId);
            var pages = book.open();
            var now = pages.inOrder(legalEntityId, from).stream().map(LeavePolicy::getId).toList();
            if (ids == null || ids.size() != now.size() || !new HashSet<>(ids).equals(new HashSet<>(now))) {
                throw new LeaveException("record.changed"); // a policy was added since the list was opened
            }
            if (ids.equals(now)) {
                return null;
            }
            settings.requireOpen(legalEntityId, from);
            var row = orders.findByLegalEntityIdOrderByValidFromAsc(legalEntityId).stream()
                    .filter(r -> r.getValidFrom().equals(from)).findFirst()
                    .orElseGet(() -> new LeavePolicyOrder(legalEntityId, from));
            row.setPolicies(ids);
            row.touch(scope.userId(), clock.instant());
            orders.saveAndFlush(row);
            return null;
        }, "record.changed");
    }

    /**
     * Adds, changes or (not {@code included}) takes out one kind of leave, from a day (today when empty). Days already
     * credited stay; the new rule is used from the next credit.
     */
    public void saveRule(UUID id, UUID typeId, Long version, boolean included, LeaveRule typed,
            LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        write(() -> {
            var policy = open(id, version);
            var type = types.findById(typeId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var from = changeDay(people.findByPolicyIdOrderByValidFromAsc(id), requestedFrom);
            var inForce = PolicyBook.latest(rules.findByPolicyIdOrderByValidFromAsc(id).stream()
                    .filter(r -> r.getLeaveTypeId().equals(typeId)).toList(), LeavePolicyRule::getValidFrom, from);
            LeaveRule rule;
            if (included) {
                if (!type.isActive()) {
                    throw new LeaveException("leave-rule.type-off");
                }
                rule = LeaveRuleChecks.check(type.getKind(), typed);
            } else {
                rule = inForce.filter(LeavePolicyRule::isIncluded).map(LeavePolicyRule::rule)
                        .orElseThrow(() -> new LeaveException("leave-rule.not-there"));
            }
            if (inForce.filter(r -> r.isIncluded() == included && r.rule().equals(rule)).isPresent()) {
                return null;
            }
            settings.requireOpen(policy.getLegalEntityId(), from);
            var row = inForce.filter(r -> r.getValidFrom().equals(from))
                    .orElseGet(() -> new LeavePolicyRule(id, typeId, from));
            row.set(included, rule);
            row.touch(scope.userId(), clock.instant());
            rules.save(row);
            policy.touch(scope.userId(), clock.instant()); // moves the version, so two people cannot overwrite each other
            policies.saveAndFlush(policy);
            return null;
        }, "record.changed");
    }

    // ----- helpers -----

    private static String name(String typed) {
        var name = typed == null ? "" : typed.strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new LeaveException("leave-policy.name");
        }
        return name;
    }

    private LocalDate day(LocalDate requested) {
        var from = requested == null ? organization.today(clock.instant()) : requested;
        if (from.isBefore(EARLIEST) || from.isAfter(LATEST)) {
            throw new LeaveException("leave-policy.date");
        }
        return from;
    }

    private LeavePolicy find(UUID id) {
        return policies.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private LeavePolicy open(UUID id, Long version) {
        var policy = find(id);
        if (!policy.getVersion().equals(version)) {
            throw new LeaveException("record.changed");
        }
        return policy;
    }

    /** The day a change counts from: the one asked for, else today (or the first day of a policy that starts later). */
    private LocalDate changeDay(List<LeavePolicyPeople> rows, LocalDate requested) {
        var from = requested == null ? shownDay(rows) : day(requested);
        if (from.isBefore(rows.getFirst().getValidFrom())) {
            throw new LeaveException("leave-policy.before-start");
        }
        return from;
    }

    /** Every chosen item must be the company's, a branch must be this legal company's, and new ones switched on. */
    private void requirePeople(UUID legalEntityId, Audience chosen, Audience before) {
        for (var id : chosen.branches()) {
            var branch = organization.branch(id).filter(b -> b.legalEntityId().equals(legalEntityId));
            if (branch.isEmpty() || (!branch.get().active() && !before.branches().contains(id))) {
                throw new LeaveException("leave-policy.people");
            }
        }
        requireListed(chosen.employmentTypes(), before.employmentTypes(), organization::employmentTypeActive);
        requireListed(chosen.categories(), before.categories(), organization::categoryActive);
        requireListed(chosen.grades(), before.grades(), organization::gradeActive);
    }

    private static void requireListed(List<UUID> chosen, List<UUID> before, Function<UUID, Optional<Boolean>> active) {
        for (var id : chosen) {
            var on = active.apply(id);
            if (on.isEmpty() || (!on.get() && !before.contains(id))) {
                throw new LeaveException("leave-policy.people");
            }
        }
    }

    private List<LeaveType> typesInOrder() {
        return types.findAllByOrderBySortOrderAscNameAscIdAsc();
    }

    /** Today, or the policy's first day when it starts later. */
    private LocalDate shownDay(List<LeavePolicyPeople> rows) {
        var today = organization.today(clock.instant());
        var starts = rows.getFirst().getValidFrom();
        return starts.isAfter(today) ? starts : today;
    }

    private LocalDate shownDay(UUID policyId, PolicyBook.Pages pages) {
        return shownDay(pages.people().apply(policyId));
    }

    private static <T> LocalDate next(List<T> rows, Function<T, LocalDate> from, LocalDate day) {
        return rows.stream().map(from).filter(d -> d.isAfter(day)).findFirst().orElse(null);
    }

    private View view(LeavePolicy p, PolicyBook.Pages pages, List<LeaveType> names) {
        var rows = pages.people().apply(p.getId());
        var day = shownDay(rows);
        var now = pages.peopleOn(p.getId(), day).orElseThrow();
        return new View(p.getId(), p.getVersion(), p.getName(), p.getLegalEntityId(), p.isSample(), now.isActive(),
                rows.getFirst().getValidFrom(), People.of(now.audience()),
                next(rows, LeavePolicyPeople::getValidFrom, day),
                names.stream().filter(t -> pages.ruleOn(p.getId(), t.getId(), day).isPresent()).map(LeaveType::getName)
                        .toList());
    }

    private <T> T write(java.util.function.Supplier<T> work, String conflict) {
        try {
            return transaction.execute(tx -> work.get());
        } catch (DataIntegrityViolationException e) {
            throw new LeaveException(conflict);
        }
    }

    // ----- history: what changed, from when, by whom -----

    private List<HistoryLine> history(LeavePolicy policy, PolicyBook.Pages pages, List<LeaveType> names) {
        record Raw(LocalDate from, HistoryKind kind, String type, List<Change> changes, UUID by, Instant at) {
        }
        var out = new ArrayList<Raw>();
        LeavePolicyPeople before = null;
        for (var row : pages.people().apply(policy.getId())) {
            var changes = peopleChanges(before, row);
            if (before == null || !changes.isEmpty()) {
                out.add(new Raw(row.getValidFrom(), before == null ? HistoryKind.STARTED : HistoryKind.PEOPLE, null,
                        changes, row.getUpdatedBy(), row.getUpdatedAt()));
            }
            before = row;
        }
        for (var type : names) {
            LeavePolicyRule last = null;
            for (var row : pages.ofType(policy.getId(), type.getId())) {
                var had = last != null && last.isIncluded();
                var kind = !row.isIncluded() ? HistoryKind.RULE_REMOVED : had ? HistoryKind.RULE_CHANGED
                        : HistoryKind.RULE_ADDED;
                var changes = kind == HistoryKind.RULE_CHANGED ? ruleChanges(last.rule(), row.rule()) : List.<Change>of();
                if (kind == HistoryKind.RULE_ADDED || (kind == HistoryKind.RULE_REMOVED ? had : !changes.isEmpty())) {
                    out.add(new Raw(row.getValidFrom(), kind, type.getName(), changes, row.getUpdatedBy(),
                            row.getUpdatedAt()));
                }
                last = row;
            }
        }
        var orderRows = pages.orders().apply(policy.getLegalEntityId());
        for (var row : orderRows == null ? List.<LeavePolicyOrder>of() : orderRows) {
            var was = pages.inOrder(policy.getLegalEntityId(), row.getValidFrom().minusDays(1)).indexOf(policy) + 1;
            var is = pages.inOrder(policy.getLegalEntityId(), row.getValidFrom()).indexOf(policy) + 1;
            if (was != is) {
                out.add(new Raw(row.getValidFrom(), HistoryKind.ORDER, null,
                        List.of(new Change("order", String.valueOf(was), String.valueOf(is))), row.getUpdatedBy(),
                        row.getUpdatedAt()));
            }
        }
        var who = users.byId(out.stream().map(Raw::by).filter(java.util.Objects::nonNull).distinct().toList());
        return out.stream().sorted(Comparator.comparing(Raw::from).thenComparing(Raw::at).reversed())
                .map(r -> new HistoryLine(r.from(), r.kind(), r.type(), r.changes(),
                        r.by() == null || !who.containsKey(r.by()) ? null : who.get(r.by()).fullName(), r.at()))
                .toList();
    }

    private List<Change> peopleChanges(LeavePolicyPeople before, LeavePolicyPeople after) {
        var a = before == null ? Audience.EVERYONE : before.audience();
        var b = after.audience();
        var out = new ArrayList<Change>();
        if (before != null && before.isActive() != after.isActive()) {
            out.add(new Change("active", String.valueOf(before.isActive()), String.valueOf(after.isActive())));
        }
        changed(out, "branches", a.branches(), b.branches(), organization::branchNames);
        changed(out, "employmentTypes", a.employmentTypes(), b.employmentTypes(), organization::employmentTypeNames);
        changed(out, "categories", a.categories(), b.categories(), organization::categoryNames);
        changed(out, "grades", a.grades(), b.grades(), organization::gradeNames);
        return out;
    }

    private static void changed(List<Change> out, String field, List<UUID> a, List<UUID> b,
            Function<Collection<UUID>, Map<UUID, String>> names) {
        if (!a.equals(b)) {
            out.add(new Change(field, named(a, names), named(b, names)));
        }
    }

    private static String named(List<UUID> ids, Function<Collection<UUID>, Map<UUID, String>> names) {
        return ids.isEmpty() ? null : names.apply(ids).values().stream().sorted().collect(Collectors.joining(", "));
    }

    /** The fields of a rule that differ, in the order of the record. */
    private static List<Change> ruleChanges(LeaveRule a, LeaveRule b) {
        var out = new ArrayList<Change>();
        for (var field : LeaveRule.class.getRecordComponents()) {
            try {
                var from = field.getAccessor().invoke(a);
                var to = field.getAccessor().invoke(b);
                if (!java.util.Objects.equals(from, to)) {
                    out.add(new Change(field.getName(), text(from), text(to)));
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }

    private static String text(Object value) {
        return value == null ? null : value instanceof java.math.BigDecimal number
                ? number.stripTrailingZeros().toPlainString() : value.toString();
    }
}

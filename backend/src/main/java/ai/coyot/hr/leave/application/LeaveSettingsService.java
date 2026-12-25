package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.AttendanceLocks;
import ai.coyot.hr.leave.domain.JoinerRule;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeaveJoinerRule;
import ai.coyot.hr.leave.domain.LeaveYear;
import ai.coyot.hr.leave.infrastructure.LeaveJoinerRuleRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRepository;
import ai.coyot.hr.leave.infrastructure.LeaveYearRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * What each legal company chooses once for all its leave: the first month of the leave year, and how the joining month
 * earns leave. Both count from a date. Until the legal company has a policy nothing depends on them, so a choice made
 * before that counts from the beginning.
 */
@Service
public class LeaveSettingsService {

    @Schema(name = "LeaveSettingsView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID legalEntityId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String legalEntityName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int startMonth,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) JoinerRule joinerRule,
            /** The leave year running today. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate yearStart,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate yearEnd,
            /** The earliest day of this leave year a policy can count from: its first day, or after the last locked month. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate openFrom,
            /** The date and first month of a change that has been saved but does not count yet. */
            LocalDate nextStart,
            Integer nextStartMonth,
            LocalDate nextJoinerFrom,
            JoinerRule nextJoinerRule,
            /** Nothing uses the settings yet, so a choice counts from the beginning and needs no date. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean noPolicies,
            /** A country template exists for this legal company's country. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasTemplate) {
    }

    private final LeaveYearRepository years;
    private final LeaveJoinerRuleRepository joinerRules;
    private final LeavePolicyRepository policies;
    private final LeaveTemplates templates;
    private final OrganizationLookup organization;
    private final AttendanceLocks locks;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveSettingsService(LeaveYearRepository years, LeaveJoinerRuleRepository joinerRules,
            LeavePolicyRepository policies, LeaveTemplates templates, OrganizationLookup organization,
            AttendanceLocks locks, TransactionTemplate transaction, Clock clock) {
        this.years = years;
        this.joinerRules = joinerRules;
        this.policies = policies;
        this.templates = templates;
        this.organization = organization;
        this.locks = locks;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** One line for each legal company that is switched on. */
    public List<View> list() {
        TenantContext.require(Permission.LEAVE_SETUP);
        var today = organization.today(clock.instant());
        return transaction.execute(tx -> organization.legalEntitiesByName().values().stream()
                .filter(OrganizationLookup.Entry::active).sorted(Comparator.comparing(OrganizationLookup.Entry::name))
                .map(e -> {
                    var yearRows = years.findByLegalEntityIdOrderByValidFromAsc(e.id());
                    var joinerRows = joinerRules.findByLegalEntityIdOrderByValidFromAsc(e.id());
                    var year = LeaveYear.periodOf(yearRows, today);
                    var nextYear = yearRows.stream().filter(r -> r.getValidFrom().isAfter(today)).findFirst();
                    var nextRule = joinerRows.stream().filter(r -> r.getValidFrom().isAfter(today)).findFirst();
                    return new View(e.id(), e.name(), LeaveYear.monthOn(yearRows, today),
                            LeaveJoinerRule.ruleOn(joinerRows, today), year.start(), year.end(),
                            locks.openFrom(e.id(), year.start()),
                            nextYear.map(LeaveYear::getValidFrom).orElse(null),
                            nextYear.map(LeaveYear::getStartMonth).orElse(null),
                            nextRule.map(LeaveJoinerRule::getValidFrom).orElse(null),
                            nextRule.map(LeaveJoinerRule::getRule).orElse(null),
                            !policies.existsByLegalEntityId(e.id()),
                            organization.countryOfLegalEntity(e.id()).map(templates::exists).orElse(false));
                }).toList());
    }

    /**
     * Changes the first month of the leave year. A new leave year can only begin on the 1st of its month; with no date
     * it is the next one. The year running until then is shorter.
     */
    public void saveYear(UUID legalEntityId, int startMonth, LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        if (startMonth < 1 || startMonth > 12) {
            throw new LeaveException("leave-year.month");
        }
        write(() -> {
            requireEntity(legalEntityId);
            var rows = years.findByLegalEntityIdOrderByValidFromAsc(legalEntityId);
            LocalDate from;
            if (!policies.existsByLegalEntityId(legalEntityId)) {
                from = LeaveYear.BEGINNING;
            } else {
                from = requestedFrom != null ? requestedFrom : nextFirstOf(startMonth);
                if (from.getDayOfMonth() != 1 || from.getMonthValue() != startMonth || from.getYear() < 2000) {
                    throw new LeaveException("leave-year.date");
                }
                if (LeaveYear.monthOn(rows, from) == startMonth) {
                    return;
                }
                requireOpen(legalEntityId, from);
            }
            var row = rows.stream().filter(r -> r.getValidFrom().equals(from)).findFirst()
                    .orElseGet(() -> new LeaveYear(legalEntityId, from, startMonth));
            row.setStartMonth(startMonth);
            row.touch(scope.userId(), clock.instant());
            years.saveAndFlush(row);
        });
    }

    /** Changes the new joiner rule for people who join on or after a day (today when empty). */
    public void saveJoinerRule(UUID legalEntityId, JoinerRule rule, LocalDate requestedFrom) {
        var scope = TenantContext.require(Permission.LEAVE_SETUP);
        if (rule == null) {
            throw new LeaveException("leave-joiner.rule");
        }
        write(() -> {
            requireEntity(legalEntityId);
            var rows = joinerRules.findByLegalEntityIdOrderByValidFromAsc(legalEntityId);
            var unused = !policies.existsByLegalEntityId(legalEntityId);
            var from = unused ? LeaveYear.BEGINNING : requestedFrom != null ? requestedFrom : organization.today(clock.instant());
            if (LeaveJoinerRule.ruleOn(rows, from) == rule) {
                return;
            }
            if (!unused) {
                requireOpen(legalEntityId, from);
            }
            var row = rows.stream().filter(r -> r.getValidFrom().equals(from)).findFirst()
                    .orElseGet(() -> new LeaveJoinerRule(legalEntityId, from, rule));
            row.setRule(rule);
            row.touch(scope.userId(), clock.instant());
            joinerRules.saveAndFlush(row);
        });
    }

    // ----- for the leave services (no permission check; run inside a transaction) -----

    LeaveCredits.Period yearOf(UUID legalEntityId, LocalDate day) {
        return LeaveYear.periodOf(years.findByLegalEntityIdOrderByValidFromAsc(legalEntityId), day);
    }

    JoinerRule joinerRuleFor(UUID legalEntityId, LocalDate joined) {
        return LeaveJoinerRule.ruleOn(joinerRules.findByLegalEntityIdOrderByValidFromAsc(legalEntityId), joined);
    }

    /** Refuses a change that counts from a day in, or before, a locked month: locked months never change. */
    void requireOpen(UUID legalEntityId, LocalDate from) {
        if (locks.isLockedSince(legalEntityId, from)) {
            throw new LeaveException("month.locked");
        }
    }

    void requireEntity(UUID legalEntityId) {
        if (legalEntityId == null || !organization.hasAllLegalEntities(List.of(legalEntityId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private LocalDate nextFirstOf(int month) {
        var today = organization.today(clock.instant());
        var first = LocalDate.of(today.getYear(), month, 1);
        return first.isBefore(today) ? first.plusYears(1) : first;
    }

    private void write(Runnable work) {
        try {
            transaction.executeWithoutResult(tx -> work.run());
        } catch (DataIntegrityViolationException e) {
            throw new LeaveException("record.changed");
        }
    }
}

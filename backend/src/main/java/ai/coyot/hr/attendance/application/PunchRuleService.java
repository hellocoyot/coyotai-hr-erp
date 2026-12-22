package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.PunchExemption;
import ai.coyot.hr.attendance.domain.PunchRule;
import ai.coyot.hr.attendance.infrastructure.PunchExemptionRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRuleRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Setup → Punching rules: what each branch asks for when someone punches (GPS inside the branch radius, computer
 * punching and the office network list), and the people who are exempt from the GPS check (field staff). HR with
 * {@code attendance.setup} keeps them.
 */
@Service
public class PunchRuleService {

    /** What a branch asks for. Without a saved rule: no GPS check, computers allowed from anywhere. */
    public record Rule(boolean gpsRequired, boolean computerAllowed, String officeNetworks) {

        static final Rule NONE = new Rule(false, true, "");
    }

    @Schema(name = "PunchRuleView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID locationId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasPlace,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int radiusMetres,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean gpsRequired,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean computerAllowed,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String officeNetworks,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version) {
    }

    @Schema(name = "PunchExemptionView")
    public record Exempt(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String number) {
    }

    private final PunchRuleRepository rules;
    private final PunchExemptionRepository exemptions;
    private final OrganizationLookup organization;
    private final PeopleLookup people;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PunchRuleService(PunchRuleRepository rules, PunchExemptionRepository exemptions, OrganizationLookup organization,
            PeopleLookup people, TransactionTemplate transaction, Clock clock) {
        this.rules = rules;
        this.exemptions = exemptions;
        this.organization = organization;
        this.people = people;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- the rules of each branch -----

    /** Every branch with its punching rule (the default when none was saved). */
    public List<View> list() {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            var saved = new java.util.HashMap<UUID, PunchRule>();
            rules.findAll().forEach(r -> saved.put(r.getLocationId(), r));
            return organization.places().stream().map(b -> {
                var rule = saved.get(b.id());
                return new View(b.id(), b.name(), b.active(), b.hasPoint(), b.radiusMetres(),
                        rule != null && rule.isGpsRequired(), rule == null || rule.isComputerAllowed(),
                        rule == null ? "" : rule.getOfficeNetworks(), rule == null ? 0 : rule.getVersion());
            }).toList();
        });
    }

    public void save(UUID locationId, boolean gpsRequired, boolean computerAllowed, String officeNetworks) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        var networks = PunchNetworks.normalise(officeNetworks);
        try {
            transaction.executeWithoutResult(tx -> {
                var place = organization.place(locationId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                if (gpsRequired && !place.hasPoint()) {
                    throw new AttendanceException("punch.branch-no-place");
                }
                var row = rules.findByLocationId(locationId).orElseGet(() -> new PunchRule(locationId));
                row.setGpsRequired(gpsRequired);
                row.setComputerAllowed(computerAllowed);
                row.setOfficeNetworks(networks);
                row.touch(scope.userId(), clock.instant());
                rules.saveAndFlush(row);
            });
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("record.changed");
        }
    }

    /** The rule of a branch, for the punch itself. No permission check: for services. */
    Rule ruleOf(UUID locationId) {
        return rules.findByLocationId(locationId)
                .map(r -> new Rule(r.isGpsRequired(), r.isComputerAllowed(), r.getOfficeNetworks()))
                .orElse(Rule.NONE);
    }

    // ----- people exempt from the GPS check -----

    public List<Exempt> exempt() {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            var ids = exemptions.findAll().stream().map(PunchExemption::getEmployeeId).toList();
            var labels = people.labels(ids);
            return ids.stream().filter(labels::containsKey)
                    .map(id -> new Exempt(id, labels.get(id).name(), labels.get(id).number()))
                    .sorted(Comparator.comparing((Exempt e) -> e.name().toLowerCase()).thenComparing(Exempt::employeeId))
                    .toList();
        });
    }

    /** Ticks or unticks a person. Doing it twice is harmless. */
    public void setExempt(UUID employeeId, boolean exempt) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        try {
            transaction.executeWithoutResult(tx -> {
                if (!people.exists(employeeId)) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                }
                var existing = exemptions.findByEmployeeId(employeeId);
                if (!exempt) {
                    existing.ifPresent(exemptions::delete);
                } else if (existing.isEmpty()) {
                    var row = new PunchExemption(employeeId);
                    row.touch(scope.userId(), clock.instant());
                    exemptions.saveAndFlush(row);
                }
            });
        } catch (DataIntegrityViolationException e) {
            // Two people ticked the same person at once: it is already done.
        }
    }

    boolean isExempt(UUID employeeId) {
        return exemptions.findByEmployeeId(employeeId).isPresent();
    }
}

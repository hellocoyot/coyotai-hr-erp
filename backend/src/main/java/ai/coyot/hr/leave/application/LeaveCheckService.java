package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.DaysOffWorked;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeavePolicyRule;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lets HR see the rules working before anyone has a balance: which policy a person has, and the days it would give
 * them in the leave year running today. Nothing is saved.
 */
@Service
@Transactional(readOnly = true)
public class LeaveCheckService {

    @Schema(name = "LeaveCheckCredit")
    public record CreditView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days) {
    }

    /** One kind of leave. {@code days}: the whole leave year's days, the days of one case, or the days earned by work. */
    @Schema(name = "LeaveCheckLine")
    public record Line(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String leaveType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeaveRule.Credit credit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            /** Of {@code days}, those whose date has come. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal daysSoFar,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate usableFrom,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CreditView> credits) {
    }

    @Schema(name = "LeaveCheck")
    public record Check(
            /** Empty when the person fits no policy; then they have only loss of pay. */
            String policyName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate yearStart,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate yearEnd,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Line> lines) {
    }

    @Schema(name = "LeaveCoverage")
    public record Coverage(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int employees,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int withoutPolicy) {
    }

    private final PolicyBook book;
    private final LeaveTypeRepository types;
    private final LeaveSettingsService settings;
    private final PeopleLookup people;
    private final DaysOffWorked daysOff;
    private final OrganizationLookup organization;
    private final Clock clock;

    LeaveCheckService(PolicyBook book, LeaveTypeRepository types, LeaveSettingsService settings, PeopleLookup people,
            DaysOffWorked daysOff, OrganizationLookup organization, Clock clock) {
        this.organization = organization;
        this.book = book;
        this.types = types;
        this.settings = settings;
        this.people = people;
        this.daysOff = daysOff;
        this.clock = clock;
    }

    /** How many employed people there are today, and how many of them fit no policy. */
    public Coverage coverage() {
        TenantContext.require(Permission.LEAVE_SETUP);
        var today = organization.today(clock.instant());
        var pages = book.open();
        var everyone = people.termsOn(today).values();
        return new Coverage(everyone.size(),
                (int) everyone.stream().filter(job -> pages.policyOn(job, today).isEmpty()).count());
    }

    public Check check(UUID employeeId) {
        TenantContext.require(Permission.LEAVE_SETUP);
        var today = organization.today(clock.instant());
        var facts = people.ruleFacts(employeeId, today)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var job = facts.jobs().stream().filter(j -> j.appliesOn(today)).findFirst()
                .filter(j -> !j.exited() && facts.joined() != null)
                .orElseThrow(() -> new LeaveException("leave-check.no-job"));
        var pages = book.open();
        var year = settings.yearOf(job.legalEntityId(), today);
        var policy = pages.policyOn(job, today);
        var lines = new ArrayList<Line>();
        if (policy.isPresent()) {
            var joinerRule = settings.joinerRuleFor(job.legalEntityId(), facts.joined());
            for (var type : types.findAllByOrderBySortOrderAscNameAscIdAsc()) {
                var now = pages.ruleOn(policy.get().getId(), type.getId(), today).map(LeavePolicyRule::rule);
                if (now.isEmpty() || !now.get().isFor(facts.gender())) {
                    continue;
                }
                // The policy and its rules as they are on each day: people move, and rules change from a date.
                Function<LocalDate, Optional<LeaveRule>> ruleOn = day -> facts.jobs().stream()
                        .filter(j -> j.appliesOn(day)).findFirst().flatMap(j -> pages.policyOn(j, day))
                        .flatMap(p -> pages.ruleOn(p.getId(), type.getId(), day)).map(LeavePolicyRule::rule);
                var credits = type.getKind() == LeaveType.Kind.COMP_OFF ? earned(employeeId, year, today, ruleOn)
                        : LeaveCredits.schedule(year, facts.joined(), joinerRule, ruleOn);
                var rule = now.get();
                lines.add(new Line(type.getName(), rule.credit(),
                        rule.credit() == LeaveRule.Credit.PER_CASE ? rule.days() : sum(credits),
                        sum(credits.stream().filter(c -> !c.date().isAfter(today)).toList()),
                        rule.usableFrom(facts.joined(), facts.confirmed()),
                        credits.stream().map(c -> new CreditView(c.date(), c.days())).toList()));
            }
        }
        return new Check(policy.map(p -> p.getName()).orElse(null), year.start(), year.end(), lines);
    }

    /** Days earned by work on weekly offs and holidays since the leave year began, on days the policy gave comp off. */
    private List<LeaveCredits.Credit> earned(UUID employeeId, LeaveCredits.Period year, LocalDate today,
            Function<LocalDate, Optional<LeaveRule>> ruleOn) {
        return daysOff.between(employeeId, year.start(), today).stream()
                .filter(w -> ruleOn.apply(w.date()).isPresent())
                .map(w -> new LeaveCredits.Credit(w.date(),
                        LeaveRule.earnedForWork(w.workedMinutes(), w.fullDayMinutes(), w.halfDayMinutes())))
                .filter(c -> c.days().signum() > 0).toList();
    }

    private static BigDecimal sum(List<LeaveCredits.Credit> credits) {
        return credits.stream().map(LeaveCredits.Credit::days).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}

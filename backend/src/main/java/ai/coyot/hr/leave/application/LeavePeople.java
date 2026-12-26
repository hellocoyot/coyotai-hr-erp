package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeaveDays;
import ai.coyot.hr.leave.domain.LeavePolicyRule;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Everything the leave rules need to know about one person, read once. Run inside a transaction. */
@Component
class LeavePeople {

    private final PolicyBook book;
    private final LeaveTypeRepository types;
    private final LeaveSettingsService settings;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final Clock clock;

    LeavePeople(PolicyBook book, LeaveTypeRepository types, LeaveSettingsService settings, PeopleLookup people,
            OrganizationLookup organization, Clock clock) {
        this.book = book;
        this.types = types;
        this.settings = settings;
        this.people = people;
        this.organization = organization;
        this.clock = clock;
    }

    /** Empty when the person has no joining date or has never had a job. */
    Optional<Person> open(UUID employeeId) {
        return open(employeeId, book.open());
    }

    /** With the policies already read, for a job that works through everyone. */
    Optional<Person> open(UUID employeeId, PolicyBook.Pages pages) {
        var roughly = organization.today(clock.instant());
        return people.ruleFacts(employeeId, roughly).filter(f -> f.joined() != null && !f.jobs().isEmpty()).map(facts -> {
            var branch = facts.jobs().stream().filter(j -> j.appliesOn(roughly)).findFirst().map(PeopleLookup.Terms::branchId);
            var today = branch.map(b -> organization.todayAt(b, clock.instant())).orElse(roughly);
            return new Person(employeeId, today, facts, pages, types.findAllByOrderBySortOrderAscNameAscIdAsc());
        });
    }

    final class Person {

        private final UUID id;
        private final LocalDate today;
        private final PeopleLookup.RuleFacts facts;
        private final PolicyBook.Pages pages;
        private final List<LeaveType> all;
        private final Map<LocalDate, Optional<LeaveCredits.Period>> years = new HashMap<>();

        private Person(UUID id, LocalDate today, PeopleLookup.RuleFacts facts, PolicyBook.Pages pages, List<LeaveType> all) {
            this.id = id;
            this.today = today;
            this.facts = facts;
            this.pages = pages;
            this.all = all;
        }

        UUID id() {
            return id;
        }

        /** Today on the clock of the person's branch. */
        LocalDate today() {
            return today;
        }

        List<LeaveType> types() {
            return all;
        }

        /** The leave year of the person's legal company that a day falls in; empty on a day without a job. */
        Optional<LeaveCredits.Period> yearOn(LocalDate day) {
            return years.computeIfAbsent(day, d -> job(d).map(j -> settings.yearOf(j.legalEntityId(), d)));
        }

        /** The rule the person's policy has for a kind of leave on a day, when the person may have that kind. */
        Optional<LeaveRule> ruleOn(LeaveType type, LocalDate day) {
            return job(day).flatMap(j -> pages.policyOn(j, day)).flatMap(p -> pages.ruleOn(p.getId(), type.getId(), day))
                    .map(LeavePolicyRule::rule).filter(r -> r.isFor(facts.gender()));
        }

        LocalDate usableFrom(LeaveRule rule) {
            return rule.usableFrom(facts.joined(), facts.confirmed());
        }

        /** All the credits of a leave year, also those still to come, as the rules are now. */
        List<LeaveDays.Move> credits(LeaveType type, LeaveCredits.Period year) {
            var first = facts.jobs().stream().filter(j -> !j.from().isAfter(year.end())
                    && (j.to() == null || !j.to().isBefore(year.start()))).findFirst();
            if (type.getKind() != LeaveType.Kind.STANDARD || first.isEmpty()) {
                return List.of();
            }
            var joiner = settings.joinerRuleFor(first.get().legalEntityId(), facts.joined());
            // A day belongs to one leave year only, also for someone who moved to a legal company with another one.
            return LeaveCredits.schedule(year, facts.joined(), joiner,
                            day -> yearOn(day).filter(year::equals).isPresent() ? ruleOn(type, day) : Optional.empty())
                    .stream().map(c -> new LeaveDays.Move(c.date(), c.days())).toList();
        }

        private Optional<PeopleLookup.Terms> job(LocalDate day) {
            return facts.jobs().stream().filter(j -> j.appliesOn(day)).findFirst();
        }
    }
}

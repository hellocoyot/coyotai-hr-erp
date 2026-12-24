package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeavePolicy;
import ai.coyot.hr.leave.domain.LeavePolicyOrder;
import ai.coyot.hr.leave.domain.LeavePolicyPeople;
import ai.coyot.hr.leave.domain.LeavePolicyRule;
import ai.coyot.hr.leave.infrastructure.LeavePolicyOrderRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyPeopleRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRuleRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Answers "which leave policy does this person have on this day, and what are its rules then?". One person has one
 * policy on any day: the first in the legal company's order that is on and fits the person's job.
 */
@Component
class PolicyBook {

    private final LeavePolicyRepository policies;
    private final LeavePolicyPeopleRepository people;
    private final LeavePolicyOrderRepository orders;
    private final LeavePolicyRuleRepository rules;

    PolicyBook(LeavePolicyRepository policies, LeavePolicyPeopleRepository people, LeavePolicyOrderRepository orders,
            LeavePolicyRuleRepository rules) {
        this.policies = policies;
        this.people = people;
        this.orders = orders;
        this.rules = rules;
    }

    /** All the company's policies as they are now. Read once, then ask as often as needed. Run inside a transaction. */
    Pages open() {
        return new Pages(policies.findAllByOrderByCreatedAtAscIdAsc(),
                people.findAllByOrderByValidFromAsc().stream()
                        .collect(Collectors.groupingBy(LeavePolicyPeople::getPolicyId))::get,
                orders.findAllByOrderByValidFromAsc().stream()
                        .collect(Collectors.groupingBy(LeavePolicyOrder::getLegalEntityId))::get,
                rules.findAllByOrderByValidFromAsc().stream()
                        .collect(Collectors.groupingBy(LeavePolicyRule::getPolicyId))::get);
    }

    /** The lists are oldest first. */
    record Pages(List<LeavePolicy> policies, Function<UUID, List<LeavePolicyPeople>> people,
            Function<UUID, List<LeavePolicyOrder>> orders, Function<UUID, List<LeavePolicyRule>> rules) {

        /** The policies of a legal company in the order they are tried on a day. */
        List<LeavePolicy> inOrder(UUID legalEntityId, LocalDate day) {
            var order = latest(orders.apply(legalEntityId), LeavePolicyOrder::getValidFrom, day)
                    .map(LeavePolicyOrder::policies).orElse(List.of());
            var own = policies.stream().filter(p -> p.getLegalEntityId().equals(legalEntityId)).toList();
            var out = new ArrayList<LeavePolicy>();
            order.forEach(id -> own.stream().filter(p -> p.getId().equals(id)).findFirst().ifPresent(out::add));
            own.stream().filter(p -> !out.contains(p)).forEach(out::add); // made after the order was chosen
            return out;
        }

        /** Who the policy is for on a day; empty before it starts. */
        Optional<LeavePolicyPeople> peopleOn(UUID policyId, LocalDate day) {
            return latest(people.apply(policyId), LeavePolicyPeople::getValidFrom, day);
        }

        /** The policy of a person with this job on a day. */
        Optional<LeavePolicy> policyOn(PeopleLookup.Terms job, LocalDate day) {
            return job.exited() ? Optional.empty() : inOrder(job.legalEntityId(), day).stream()
                    .filter(p -> peopleOn(p.getId(), day).filter(LeavePolicyPeople::isActive)
                            .filter(a -> a.audience().includes(job.branchId(), job.employmentTypeId(), job.categoryId(),
                                    job.gradeId())).isPresent())
                    .findFirst();
        }

        /** The rule of one kind of leave on a day, when the policy gives it then. */
        Optional<LeavePolicyRule> ruleOn(UUID policyId, UUID typeId, LocalDate day) {
            return latest(ofType(policyId, typeId), LeavePolicyRule::getValidFrom, day)
                    .filter(LeavePolicyRule::isIncluded);
        }

        /** Every version of the rule of one kind of leave. */
        List<LeavePolicyRule> ofType(UUID policyId, UUID typeId) {
            return allRules(policyId).stream().filter(r -> r.getLeaveTypeId().equals(typeId)).toList();
        }

        List<LeavePolicyRule> allRules(UUID policyId) {
            var found = rules.apply(policyId);
            return found == null ? List.of() : found;
        }
    }

    /** The newest row that has started by {@code day}. {@code rows}: oldest first, or null for none. */
    static <T> Optional<T> latest(List<T> rows, Function<T, LocalDate> from, LocalDate day) {
        return rows == null ? Optional.empty()
                : rows.stream().filter(r -> !from.apply(r).isAfter(day)).reduce((a, b) -> b);
    }
}

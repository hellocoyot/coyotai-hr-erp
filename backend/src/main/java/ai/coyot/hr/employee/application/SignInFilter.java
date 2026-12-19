package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.identity.domain.UserStatus;
import ai.coyot.hr.tenancy.application.CompanyService;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** Works out each employee's {@link SignInState}, for the list rows and for the list filter. */
@Component
class SignInFilter {

    private final CompanyService companies;
    private final UserDirectory users;

    SignInFilter(CompanyService companies, UserDirectory users) {
        this.companies = companies;
        this.users = users;
    }

    static SignInState stateOf(UUID userId, Set<UUID> activeMembers, Map<UUID, UserStatus> statuses) {
        if (userId == null) {
            return SignInState.NONE;
        }
        if (!activeMembers.contains(userId)) {
            return SignInState.REMOVED;
        }
        return statuses.get(userId) == UserStatus.INVITED ? SignInState.INVITED : SignInState.ACTIVE;
    }

    /** The state of each of these people, by employee id. */
    Map<UUID, SignInState> states(Collection<Employee> people) {
        var linked = people.stream().map(Employee::getUserId).filter(java.util.Objects::nonNull).distinct().toList();
        var active = linked.isEmpty() ? Set.<UUID>of() : new HashSet<>(companies.activeUserIds());
        var statuses = linked.isEmpty() ? Map.<UUID, UserStatus>of() : users.statuses(linked);
        var out = new HashMap<UUID, SignInState>();
        people.forEach(e -> out.put(e.getId(), stateOf(e.getUserId(), active, statuses)));
        return out;
    }

    /** The people in this state. Worked out now, from who can sign in to the active company. */
    Specification<Employee> matching(SignInState wanted) {
        if (wanted == SignInState.NONE) {
            return (root, query, cb) -> cb.isNull(root.get("userId"));
        }
        var active = new HashSet<>(companies.activeUserIds());
        var statuses = active.isEmpty() ? Map.<UUID, UserStatus>of() : users.statuses(active);
        if (wanted == SignInState.REMOVED) {
            return (root, query, cb) -> active.isEmpty() ? cb.isNotNull(root.get("userId"))
                    : cb.and(cb.isNotNull(root.get("userId")), cb.not(root.get("userId").in(active)));
        }
        List<UUID> ids = active.stream()
                .filter(id -> (statuses.get(id) == UserStatus.INVITED) == (wanted == SignInState.INVITED))
                .collect(Collectors.toList());
        return (root, query, cb) -> ids.isEmpty() ? cb.disjunction() : root.get("userId").in(ids);
    }
}

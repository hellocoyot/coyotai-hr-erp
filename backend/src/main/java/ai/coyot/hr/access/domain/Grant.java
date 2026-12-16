package ai.coyot.hr.access.domain;

import ai.coyot.hr.tenancy.application.Permission;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** One role a person holds: what it allows, and whether it covers the whole company. */
public record Grant(Set<Permission> permissions, ScopeType scope) {

    /** Roles add up. A limited role never gives a company-wide action. */
    public static Set<Permission> combine(List<Grant> grants) {
        var result = EnumSet.noneOf(Permission.class);
        for (var grant : grants) {
            grant.permissions().stream()
                    .filter(p -> grant.scope() == ScopeType.COMPANY || !p.companyWide())
                    .forEach(result::add);
        }
        return result;
    }
}

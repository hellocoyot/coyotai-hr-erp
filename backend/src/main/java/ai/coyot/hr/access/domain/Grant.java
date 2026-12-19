package ai.coyot.hr.access.domain;

import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.Reach;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One role a person holds: what it allows, how far it reaches, and which branches/entities/departments if limited. */
public record Grant(Set<Permission> permissions, ScopeType scope, List<UUID> scopeIds) {

    public Grant(Set<Permission> permissions, ScopeType scope) {
        this(permissions, scope, List.of());
    }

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

    /**
     * For each permission that comes <em>only</em> from limited roles, the parts of the company it reaches (the
     * roles add up). A permission any company-wide role gives has no entry: it reaches everyone.
     */
    public static Map<Permission, Reach> limits(List<Grant> grants) {
        var wide = EnumSet.noneOf(Permission.class);
        for (var grant : grants) {
            if (grant.scope() == ScopeType.COMPANY) {
                wide.addAll(grant.permissions());
            }
        }
        var branches = new EnumMap<Permission, Set<UUID>>(Permission.class);
        var entities = new EnumMap<Permission, Set<UUID>>(Permission.class);
        var departments = new EnumMap<Permission, Set<UUID>>(Permission.class);
        for (var grant : grants) {
            if (grant.scope() == ScopeType.COMPANY) {
                continue;
            }
            for (var permission : grant.permissions()) {
                if (permission.companyWide() || wide.contains(permission)) {
                    continue;
                }
                var target = switch (grant.scope()) {
                    case BRANCHES -> branches;
                    case LEGAL_ENTITIES -> entities;
                    default -> departments;
                };
                target.computeIfAbsent(permission, k -> new HashSet<>()).addAll(grant.scopeIds());
                branches.computeIfAbsent(permission, k -> new HashSet<>());
                entities.computeIfAbsent(permission, k -> new HashSet<>());
                departments.computeIfAbsent(permission, k -> new HashSet<>());
            }
        }
        var result = new EnumMap<Permission, Reach>(Permission.class);
        branches.forEach((permission, ids) -> result.put(permission,
                new Reach(Set.copyOf(ids), Set.copyOf(entities.get(permission)), Set.copyOf(departments.get(permission)))));
        return result;
    }
}

package ai.coyot.hr.access.domain;

import static ai.coyot.hr.tenancy.application.Permission.MEMBERS_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.ORGANIZATION_VIEW;

import ai.coyot.hr.tenancy.application.Permission;
import java.util.Set;

/** Ready-made roles. Manager and Employee are automatic, so they are not listed here. */
public enum BuiltinRole {
    COMPANY_ADMIN(Set.of(Permission.values())),
    HR_MANAGER(Set.of(ORGANIZATION_VIEW, MEMBERS_VIEW)),
    HR_EXECUTIVE(Set.of(ORGANIZATION_VIEW)),
    PAYROLL_ADMIN(Set.of(ORGANIZATION_VIEW)),
    FINANCE(Set.of(ORGANIZATION_VIEW));

    private final Set<Permission> permissions;

    BuiltinRole(Set<Permission> permissions) {
        this.permissions = permissions;
    }

    public Set<Permission> permissions() {
        return permissions;
    }
}

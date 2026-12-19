package ai.coyot.hr.access.domain;

import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_CREATE;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_EDIT;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_HISTORY_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_RECORDS_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_VIEW_SENSITIVE;
import static ai.coyot.hr.tenancy.application.Permission.MEMBERS_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.ORGANIZATION_VIEW;

import ai.coyot.hr.tenancy.application.Permission;
import java.util.Set;

/** Ready-made roles. Manager and Employee are automatic, so they are not listed here. */
public enum BuiltinRole {
    COMPANY_ADMIN(Set.of(Permission.values())),
    HR_MANAGER(Set.of(ORGANIZATION_VIEW, MEMBERS_VIEW, EMPLOYEE_VIEW, EMPLOYEE_CREATE, EMPLOYEE_EDIT,
            EMPLOYEE_HISTORY_VIEW, EMPLOYEE_RECORDS_MANAGE)),
    HR_EXECUTIVE(Set.of(ORGANIZATION_VIEW, EMPLOYEE_VIEW, EMPLOYEE_CREATE, EMPLOYEE_EDIT, EMPLOYEE_HISTORY_VIEW)),
    PAYROLL_ADMIN(Set.of(ORGANIZATION_VIEW, EMPLOYEE_VIEW, EMPLOYEE_VIEW_SENSITIVE, EMPLOYEE_HISTORY_VIEW)),
    FINANCE(Set.of(ORGANIZATION_VIEW, EMPLOYEE_VIEW, EMPLOYEE_VIEW_SENSITIVE, EMPLOYEE_HISTORY_VIEW));

    private final Set<Permission> permissions;

    BuiltinRole(Set<Permission> permissions) {
        this.permissions = permissions;
    }

    public Set<Permission> permissions() {
        return permissions;
    }
}

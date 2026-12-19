package ai.coyot.hr.tenancy.application;

import java.util.Arrays;
import java.util.Optional;

/** Every allowed action, as {@code <module>.<action>}. Each module adds its own here. */
public enum Permission {
    ORGANIZATION_VIEW("organization.view", false),
    ORGANIZATION_EDIT("organization.edit", true),
    MEMBERS_VIEW("members.view", true),
    MEMBERS_MANAGE("members.manage", true),
    ROLES_MANAGE("roles.manage", true),
    AUDIT_VIEW("audit.view", true),
    NOTIFICATIONS_MANAGE("notifications.manage", true),
    WORKFLOW_MANAGE("workflow.manage", true),
    // Company-wide only until step 1.2 gives each person a branch and department to limit by.
    EMPLOYEE_VIEW("employee.view", true),
    EMPLOYEE_CREATE("employee.create", true),
    EMPLOYEE_EDIT("employee.edit", true),
    EMPLOYEE_VIEW_SENSITIVE("employee.view_sensitive", true),
    CUSTOM_FIELDS_MANAGE("customfields.manage", true);

    private final String code;
    private final boolean companyWide;

    Permission(String code, boolean companyWide) {
        this.code = code;
        this.companyWide = companyWide;
    }

    public String code() {
        return code;
    }

    /** Only counts from a role given for the whole company. */
    public boolean companyWide() {
        return companyWide;
    }

    public static Optional<Permission> of(String code) {
        return Arrays.stream(values()).filter(p -> p.code.equals(code)).findFirst();
    }
}

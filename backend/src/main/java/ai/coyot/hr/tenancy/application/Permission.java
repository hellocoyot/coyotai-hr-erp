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
    // View, edit and sensitive view can be limited to a branch, legal entity or department (by the person's current
    // job). Adding a person stays company-wide: a new person has no job yet, so a limited role could not see them.
    EMPLOYEE_VIEW("employee.view", false),
    EMPLOYEE_CREATE("employee.create", true),
    EMPLOYEE_EDIT("employee.edit", false),
    EMPLOYEE_VIEW_SENSITIVE("employee.view_sensitive", false),
    // History timeline (limited like the other employee permissions) and disciplinary / performance entries.
    EMPLOYEE_HISTORY_VIEW("employee.history_view", false),
    EMPLOYEE_RECORDS_MANAGE("employee.records_manage", false),
    // Documents: see, add / replace / withdraw, verify or reject, and see the confidential types. All can be limited
    // like the other employee permissions. Document types are set up for the whole company.
    EMPLOYEE_DOCUMENTS_VIEW("employee.documents_view", false),
    EMPLOYEE_DOCUMENTS_MANAGE("employee.documents_manage", false),
    EMPLOYEE_DOCUMENTS_VERIFY("employee.documents_verify", false),
    EMPLOYEE_DOCUMENTS_CONFIDENTIAL("employee.documents_confidential", false),
    DOCUMENT_TYPES_MANAGE("documents.types_manage", true),
    // Letters: make and download letters (company-wide; who can be chosen still follows the employee view limits),
    // and edit the letter templates and signing details.
    LETTERS_GENERATE("letters.generate", true),
    LETTERS_TEMPLATES_MANAGE("letters.templates_manage", true),
    // Company policy files (the library employees read in self-service).
    POLICIES_MANAGE("policies.manage", true),
    // Company announcements: post, change, switch off, and see who has read them.
    ANNOUNCEMENTS_MANAGE("announcements.manage", true),
    // Time set-up: shifts, holiday calendars, weekly offs (company-wide), and giving people their shift (limited like
    // the employee permissions, by the person's current job).
    ATTENDANCE_SETUP("attendance.setup", true),
    ATTENDANCE_ASSIGN("attendance.assign", false),
    // Punching: see other people's punches, and add or cancel them (both limited like the employee permissions, by the
    // person's current job). Punching for yourself needs no permission, as with the other Me pages.
    ATTENDANCE_VIEW("attendance.view", false),
    ATTENDANCE_MANAGE("attendance.manage", false),
    // Locking a month of attendance (company-wide). Unlocking is for the Company admin only, with a reason.
    ATTENDANCE_LOCK("attendance.lock", true),
    // Leave types, leave policies and the leave year (company-wide).
    LEAVE_SETUP("leave.setup", true),
    // Other people's leave: see requests, balances and documents; and enter leave, change balances and give case days.
    // Both are limited like the employee permissions, by the person's current job.
    LEAVE_VIEW("leave.view", false),
    LEAVE_MANAGE("leave.manage", false),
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

    /**
     * Never part of a company's own role: giving roles, and reading ID numbers, bank accounts and salary (the owner's
     * rule: salaries are for the Company admin, Payroll admin and Finance only).
     */
    public boolean readyMadeRolesOnly() {
        return this == ROLES_MANAGE || this == EMPLOYEE_VIEW_SENSITIVE;
    }

    public static Optional<Permission> of(String code) {
        return Arrays.stream(values()).filter(p -> p.code.equals(code)).findFirst();
    }
}

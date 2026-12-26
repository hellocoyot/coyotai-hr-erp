package ai.coyot.hr.access.domain;

import static ai.coyot.hr.tenancy.application.Permission.ANNOUNCEMENTS_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.ATTENDANCE_ASSIGN;
import static ai.coyot.hr.tenancy.application.Permission.ATTENDANCE_LOCK;
import static ai.coyot.hr.tenancy.application.Permission.ATTENDANCE_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.ATTENDANCE_SETUP;
import static ai.coyot.hr.tenancy.application.Permission.ATTENDANCE_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_CREATE;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_DOCUMENTS_CONFIDENTIAL;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_DOCUMENTS_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_DOCUMENTS_VERIFY;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_DOCUMENTS_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_EDIT;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_HISTORY_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_RECORDS_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.EMPLOYEE_VIEW_SENSITIVE;
import static ai.coyot.hr.tenancy.application.Permission.LEAVE_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.LEAVE_SETUP;
import static ai.coyot.hr.tenancy.application.Permission.LEAVE_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.LETTERS_GENERATE;
import static ai.coyot.hr.tenancy.application.Permission.LETTERS_TEMPLATES_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.MEMBERS_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.ORGANIZATION_VIEW;
import static ai.coyot.hr.tenancy.application.Permission.POLICIES_MANAGE;

import ai.coyot.hr.tenancy.application.Permission;
import java.util.Set;

/** Ready-made roles. Manager and Employee are automatic, so they are not listed here. */
public enum BuiltinRole {
    COMPANY_ADMIN(Set.of(Permission.values())),
    HR_MANAGER(Set.of(ORGANIZATION_VIEW, MEMBERS_VIEW, EMPLOYEE_VIEW, EMPLOYEE_CREATE, EMPLOYEE_EDIT,
            EMPLOYEE_HISTORY_VIEW, EMPLOYEE_RECORDS_MANAGE, EMPLOYEE_DOCUMENTS_VIEW, EMPLOYEE_DOCUMENTS_MANAGE,
            EMPLOYEE_DOCUMENTS_VERIFY, EMPLOYEE_DOCUMENTS_CONFIDENTIAL, LETTERS_GENERATE, LETTERS_TEMPLATES_MANAGE,
            POLICIES_MANAGE, ANNOUNCEMENTS_MANAGE, ATTENDANCE_SETUP, ATTENDANCE_ASSIGN, ATTENDANCE_VIEW,
            ATTENDANCE_MANAGE, ATTENDANCE_LOCK, LEAVE_SETUP, LEAVE_VIEW, LEAVE_MANAGE)),
    HR_EXECUTIVE(Set.of(ORGANIZATION_VIEW, EMPLOYEE_VIEW, EMPLOYEE_CREATE, EMPLOYEE_EDIT, EMPLOYEE_HISTORY_VIEW,
            EMPLOYEE_DOCUMENTS_VIEW, EMPLOYEE_DOCUMENTS_MANAGE, LETTERS_GENERATE, ATTENDANCE_ASSIGN, ATTENDANCE_VIEW,
            ATTENDANCE_MANAGE, LEAVE_VIEW, LEAVE_MANAGE)),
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

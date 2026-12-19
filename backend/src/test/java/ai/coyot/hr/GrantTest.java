package ai.coyot.hr;

import static ai.coyot.hr.tenancy.application.Permission.MEMBERS_MANAGE;
import static ai.coyot.hr.tenancy.application.Permission.ORGANIZATION_EDIT;
import static ai.coyot.hr.tenancy.application.Permission.ORGANIZATION_VIEW;
import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.Grant;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.tenancy.application.Permission;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GrantTest {

    @Test
    void rolesAddUp() {
        assertThat(Grant.combine(List.of(
                new Grant(Set.of(ORGANIZATION_VIEW), ScopeType.COMPANY),
                new Grant(Set.of(MEMBERS_MANAGE), ScopeType.COMPANY))))
                .containsExactlyInAnyOrder(ORGANIZATION_VIEW, MEMBERS_MANAGE);
    }

    @Test
    void aRoleForSomeBranchesGivesNoCompanyWideAction() {
        var grant = new Grant(Set.of(ORGANIZATION_VIEW, ORGANIZATION_EDIT, MEMBERS_MANAGE), ScopeType.BRANCHES);
        assertThat(Grant.combine(List.of(grant))).containsExactly(ORGANIZATION_VIEW);
    }

    @Test
    void onlyTheCompanyAdminRoleManagesRoles() {
        for (var role : BuiltinRole.values()) {
            assertThat(role.permissions().contains(Permission.ROLES_MANAGE))
                    .isEqualTo(role == BuiltinRole.COMPANY_ADMIN);
        }
    }

    @Test
    void limitedRolesGiveALimitAndACompanyWideRoleLiftsIt() {
        var kochi = java.util.UUID.randomUUID();
        var care = java.util.UUID.randomUUID();
        var view = Set.of(Permission.EMPLOYEE_VIEW);
        var limited = List.of(new Grant(view, ScopeType.BRANCHES, List.of(kochi)),
                new Grant(view, ScopeType.DEPARTMENTS, List.of(care)));
        var limit = Grant.limits(limited).get(Permission.EMPLOYEE_VIEW);
        assertThat(limit.covers(kochi, java.util.UUID.randomUUID(), java.util.UUID.randomUUID())).isTrue();
        assertThat(limit.covers(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), care)).isTrue();
        assertThat(limit.covers(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), java.util.UUID.randomUUID())).isFalse();
        var withWide = new java.util.ArrayList<>(limited);
        withWide.add(new Grant(view, ScopeType.COMPANY));
        assertThat(Grant.limits(withWide)).doesNotContainKey(Permission.EMPLOYEE_VIEW);
    }

    @Test
    void addingAnEmployeeCannotBeLimited() {
        var grant = new Grant(Set.of(Permission.EMPLOYEE_VIEW, Permission.EMPLOYEE_CREATE), ScopeType.BRANCHES,
                List.of(java.util.UUID.randomUUID()));
        assertThat(Grant.combine(List.of(grant))).containsExactly(Permission.EMPLOYEE_VIEW);
        assertThat(Grant.limits(List.of(grant))).containsOnlyKeys(Permission.EMPLOYEE_VIEW);
    }
}

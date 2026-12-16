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
}

package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

class AccessApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";

    record Member(UUID membership, Cookie session) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;

    UUID companyA;
    UUID companyB;
    Member adminA;
    Member adminB;
    Member staff;

    @BeforeEach
    void twoCompanies() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = member(companyA, true);
        adminB = member(companyB, true);
        staff = member(companyA, false);
    }

    @Test
    void someoneWithNoRoleCanDoNothingInTheCompany() throws Exception {
        for (var path : List.of("/api/v1/organization/departments", "/api/v1/company/members",
                "/api/v1/access/roles", "/api/v1/access/people")) {
            mvc.perform(get(path).cookie(staff.session())).andExpect(status().isForbidden());
        }
    }

    @Test
    void aReadyMadeRoleGivesItsActionsAndNoMore() throws Exception {
        assign(adminA, staff, "{\"builtin\":\"HR_MANAGER\",\"scopeType\":\"COMPANY\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/organization/departments").cookie(staff.session())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/access/people").cookie(staff.session())).andExpect(status().isOk());
        send(staff, post("/api/v1/organization/departments"), "{\"name\":\"X\"}").andExpect(status().isForbidden());
        assign(staff, staff, "{\"builtin\":\"COMPANY_ADMIN\",\"scopeType\":\"COMPANY\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void aCompanysOwnRoleWorksUntilItIsSwitchedOff() throws Exception {
        var role = createRole(adminA, "Coordinator", "organization.view", "organization.edit");
        assign(adminA, staff, "{\"roleId\":\"%s\",\"scopeType\":\"COMPANY\"}".formatted(role))
                .andExpect(status().isNoContent());
        send(staff, post("/api/v1/organization/departments"), "{\"name\":\"X\"}").andExpect(status().isCreated());

        send(adminA, post("/api/v1/access/roles/" + role + "/active"), "{\"active\":false}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/organization/departments").cookie(staff.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void aCustomRoleCanNeverManageRoles() throws Exception {
        send(adminA, post("/api/v1/access/roles"), "{\"name\":\"Sneaky\",\"permissions\":[\"roles.manage\"]}")
                .andExpect(jsonPath("$.code").value("permission.invalid"));
    }

    @Test
    void anOwnRoleMayHaveEveryPermissionExceptGivingRolesAndSeeingSalaries() throws Exception {
        send(adminA, post("/api/v1/access/roles"),
                "{\"name\":\"Pay reader\",\"permissions\":[\"employee.view\",\"employee.view_sensitive\"]}")
                .andExpect(jsonPath("$.code").value("permission.invalid"));
        var all = Arrays.stream(Permission.values()).filter(p -> !p.readyMadeRolesOnly()).map(Permission::code)
                .toArray(String[]::new);
        assertThat(all).hasSize(Permission.values().length - 2);
        var role = createRole(adminA, "Everything", all);
        assign(adminA, staff, "{\"roleId\":\"%s\",\"scopeType\":\"COMPANY\"}".formatted(role))
                .andExpect(status().isNoContent());

        // Even a role saved with it before this rule does not give it.
        asCompany(companyA, () -> new JdbcTemplate(dataSource).update(
                "insert into role_permissions (id, tenant_id, role_id, permission) values (?, ?, ?, ?)", UUID.randomUUID(), companyA, UUID.fromString(role), "employee.view_sensitive"));
        mvc.perform(get("/api/v1/companies/mine").cookie(staff.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions", containsInAnyOrder(all)));
    }

    @Test
    void anOwnRoleForAttendanceOpensAttendanceAndNothingElse() throws Exception {
        var role = createRole(adminA, "Attendance clerk", "organization.view", "employee.view", "attendance.view");
        assign(adminA, staff, "{\"roleId\":\"%s\",\"scopeType\":\"COMPANY\"}".formatted(role))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/employees").cookie(staff.session())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/punches?from=2026-12-01&to=2026-12-02").cookie(staff.session())).andExpect(status().isOk());
        for (var path : List.of("/api/v1/shifts/branch-defaults", "/api/v1/leave-types", "/api/v1/audit", "/api/v1/access/people")) {
            mvc.perform(get(path).cookie(staff.session())).andExpect(status().isForbidden());
        }
    }

    @Test
    void theLastAdministratorCannotBeRemoved() throws Exception {
        assign(adminA, adminA).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("admin.last"));
    }

    @Test
    void onlyAnAdministratorCanRemoveAnAdministrator() throws Exception {
        var role = createRole(adminA, "People desk", "members.view", "members.manage");
        assign(adminA, staff, "{\"roleId\":\"%s\",\"scopeType\":\"COMPANY\"}".formatted(role));
        var second = member(companyA, true);
        send(staff, post("/api/v1/company/members/" + second.membership() + "/deactivate"), "{}")
                .andExpect(status().isForbidden());
        send(adminA, post("/api/v1/company/members/" + second.membership() + "/deactivate"), "{}")
                .andExpect(status().isNoContent());
    }

    @Test
    void anAdminCanInviteSomeone() throws Exception {
        var email = "n" + UUID.randomUUID() + "@example.test";
        var body = "{\"email\":\"%s\",\"fullName\":\"New Person\"}".formatted(email);
        send(staff, post("/api/v1/company/members"), body).andExpect(status().isForbidden());
        send(adminA, post("/api/v1/company/members"), body).andExpect(status().isCreated());
        send(adminA, post("/api/v1/company/members"), body).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/access/people").cookie(adminA.session())).andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void aRemovedPersonCanBeInvitedBackWithoutTheirOldRoles() throws Exception {
        assign(adminA, staff, "{\"builtin\":\"HR_MANAGER\",\"scopeType\":\"COMPANY\"}")
                .andExpect(status().is2xxSuccessful());
        String me = mvc.perform(get("/api/v1/auth/me").cookie(staff.session()))
                .andReturn().getResponse().getContentAsString();
        String email = JsonPath.read(me, "$.email");
        send(adminA, post("/api/v1/company/members/" + staff.membership() + "/deactivate"), "{}")
                .andExpect(status().isNoContent());
        send(adminA, post("/api/v1/company/members"), "{\"email\":\"%s\",\"fullName\":\"Back\"}".formatted(email))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/access/roles").cookie(staff.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/organization/departments").cookie(staff.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherCompanysPeopleRolesAndBranchesCannotBeUsed() throws Exception {
        var roleB = createRole(adminB, "Theirs", "organization.view");
        var entityB = create(adminB, "/api/v1/organization/legal-entities",
                "{\"name\":\"B Ltd\",\"countryCode\":\"IN\",\"currency\":\"INR\",\"fiscalYearStartMonth\":4}");

        assign(adminA, adminB, "{\"builtin\":\"HR_MANAGER\",\"scopeType\":\"COMPANY\"}")
                .andExpect(status().isNotFound());
        assign(adminA, staff, "{\"roleId\":\"%s\",\"scopeType\":\"COMPANY\"}".formatted(roleB))
                .andExpect(status().isBadRequest());
        assign(adminA, staff, "{\"builtin\":\"HR_EXECUTIVE\",\"scopeType\":\"LEGAL_ENTITIES\",\"scopeIds\":[\"%s\"]}"
                .formatted(entityB)).andExpect(status().isBadRequest());
        send(adminA, put("/api/v1/access/roles/" + roleB), "{\"name\":\"Taken\",\"permissions\":[],\"version\":0}")
                .andExpect(status().isNotFound());
        send(adminA, post("/api/v1/access/roles/" + roleB + "/active"), "{\"active\":false}")
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/access/roles").cookie(adminA.session()))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void theDatabaseKeepsRolesApart() throws Exception {
        var roleB = createRole(adminB, "Theirs", "organization.view");
        assertThat(roleB).isNotNull();
        var jdbc = new JdbcTemplate(dataSource);
        for (var table : List.of("roles", "role_permissions", "membership_roles")) {
            var count = "select count(*) from " + table + " where tenant_id = ?";
            assertThat(asCompany(companyB, () -> jdbc.queryForObject(count, Integer.class, companyB))).as(table)
                    .isPositive();
            asCompany(companyA, () -> {
                assertThat(jdbc.queryForObject(count, Integer.class, companyB)).as(table).isZero();
                assertThat(jdbc.update("update " + table + " set tenant_id = tenant_id where tenant_id = ?",
                        companyB)).as(table).isZero();
                assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyB)).as(table).isZero();
                return null;
            });
        }
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId),
                () -> transaction.execute(tx -> work.get()));
    }

    private ResultActions assign(Member by, Member to, String... roles) throws Exception {
        return send(by, put("/api/v1/access/people/" + to.membership() + "/roles"),
                "{\"roles\":[" + String.join(",", roles) + "]}");
    }

    private String createRole(Member by, String name, String... permissions) throws Exception {
        var list = permissions.length == 0 ? "" : "\"" + String.join("\",\"", permissions) + "\"";
        return create(by, "/api/v1/access/roles", "{\"name\":\"%s\",\"permissions\":[%s]}".formatted(name, list));
    }

    private String create(Member by, String path, String body) throws Exception {
        var response = send(by, post(path), body).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(response.getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Member by, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(by.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Member member(UUID company, boolean admin) throws Exception {
        var email = "a" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var membership = companies.addMember(company, users.save(user).getId(), admin, null);
        var session = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        return new Member(membership, session);
    }
}

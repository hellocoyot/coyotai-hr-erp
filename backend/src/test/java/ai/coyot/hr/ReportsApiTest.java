package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ReportsApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/reports";

    record Person(UUID id, String email, Cookie session) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    RoleService roleService;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person plainA;
    Person executiveA;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        plainA = person(companyA, false);
        executiveA = person(companyA, false);
        TenantContext.runAs(new TenantContext.Scope(adminA.id(), companyA, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(executiveA.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(BuiltinRole.HR_EXECUTIVE, null, ScopeType.COMPANY, List.of())));
            return null;
        });
        department(adminA, "Nursing");
        department(adminA, "Pharmacy");
        department(adminA, "Lab (old)");
        department(adminB, "Secret B");
    }

    @Test
    void everyoneSeesOnlyTheReportsTheirPermissionsAllow() throws Exception {
        var all = mvc.perform(get(API).cookie(adminA.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(all, "$[*].code")).containsExactly("attendance-branches", "attendance-days", "attendance-late", "attendance-register", "attendance-totals", "audit-log", "branch-wise", "branches",
                "department-wise", "departments", "employees", "grades", "job-titles", "leave-departments", "leave-history", "leave-requests", "legal-companies", "letters",
                "new-joinings", "overtime", "pending-documents", "people", "punches");
        var some = mvc.perform(get(API).cookie(executiveA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(some, "$[*].code")).containsExactly("attendance-branches", "attendance-days", "attendance-late", "attendance-register", "attendance-totals", "branch-wise", "branches", "department-wise",
                "departments", "employees", "grades", "job-titles", "leave-departments", "leave-history", "leave-requests", "legal-companies", "letters", "new-joinings", "overtime",
                "pending-documents", "punches"); // not the people list or the audit log
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(API)).andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/people/run").cookie(executiveA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/audit-log/export").cookie(executiveA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/departments/run").cookie(plainA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/departments/export").cookie(plainA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/nope/run").cookie(adminA.session())).andExpect(status().isNotFound());
    }

    @Test
    void aReportShowsOnlyThisCompaniesRowsWithTheChosenColumnsSortedAndPaged() throws Exception {
        var run = mvc.perform(get(API + "/departments/run?columns=name,status&sort=name&dir=desc&size=2").cookie(adminA.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.columns.length()").value(2)).andExpect(jsonPath("$.columns[0].key").value("name"))
                .andExpect(jsonPath("$.rows.length()").value(2)).andExpect(jsonPath("$.cutOff").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(run, "$.rows[*][0]")).containsExactly("Pharmacy", "Nursing");
        var second = mvc.perform(get(API + "/departments/run?columns=name&sort=name&dir=desc&size=2&page=1").cookie(adminA.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(second, "$.rows[*][0]")).containsExactly("Lab (old)");
        assertThat(run).doesNotContain("Secret B");
        // By default the standard columns appear.
        mvc.perform(get(API + "/departments/run").cookie(adminA.session())).andExpect(jsonPath("$.columns.length()").value(3));
    }

    @Test
    void filtersNarrowTheReport() throws Exception {
        mvc.perform(get(API + "/departments/run?f.search=ph").cookie(adminA.session())).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get(API + "/departments/run?f.status=inactive").cookie(adminA.session())).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(API + "/departments/run?f.status=active&f.search=").cookie(adminA.session())).andExpect(jsonPath("$.total").value(3));
        mvc.perform(get(API + "/departments/run?f.status=maybe").cookie(adminA.session()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("report.filter"));
        mvc.perform(get(API + "/departments/run?f.nothing=1").cookie(adminA.session())).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/departments/run?columns=name,nope").cookie(adminA.session()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("report.column"));
        mvc.perform(get(API + "/departments/run?columns=name,name").cookie(adminA.session())).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/departments/run?sort=nope").cookie(adminA.session())).andExpect(status().isBadRequest());
        mvc.perform(get(API + "/people/run?f.search=" + plainA.email().substring(0, 6)).cookie(adminA.session()))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get(API + "/people/run").cookie(adminA.session())).andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void theAuditLogReportFiltersByKindAndDay() throws Exception {
        var today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
        var info = mvc.perform(get(API + "/audit-log").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(info, "$.filters[?(@.name=='entityType')].options[*].value")).contains("Department");
        mvc.perform(get(API + "/audit-log/run?f.entityType=Department").cookie(adminA.session()))
                .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.rows[0][2]").value("Added"));
        mvc.perform(get(API + "/audit-log/run?f.entityType=Department&f.from=" + today + "&f.to=" + today).cookie(adminA.session()))
                .andExpect(jsonPath("$.total").value(3));
        mvc.perform(get(API + "/audit-log/run?f.entityType=Department&f.from=" + today.plusDays(1)).cookie(adminA.session()))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(API + "/audit-log/run?f.from=yesterday").cookie(adminA.session())).andExpect(status().isBadRequest());
    }

    @Test
    void filesAreMadeSafeAndTheExportIsWrittenToTheAuditLog() throws Exception {
        department(adminA, "=1+1");
        var csv = mvc.perform(get(API + "/departments/export?format=csv&columns=name,status&sort=name").cookie(adminA.session()))
                .andExpect(status().isOk()).andReturn();
        assertThat(csv.getResponse().getHeader("Content-Disposition")).contains("attachment").contains("departments-")
                .contains(".csv");
        var text = new String(csv.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿Department,Status\r\n").contains("'=1+1,Active").contains("Nursing,Active");
        var xlsx = mvc.perform(get(API + "/departments/export?format=xlsx").cookie(adminA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Department");
            assertThat(sheet.getLastRowNum()).isEqualTo(4);
        }
        mvc.perform(get(API + "/departments/export?format=pdf").cookie(adminA.session())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("report.format"));
        var log = mvc.perform(get("/api/v1/audit?entityType=Report").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary")).contains(
                "Exported report “Departments” (csv, 4 rows)", "Exported report “Departments” (xlsx, 4 rows)");
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].action")).containsOnly("ACCESS");
    }

    @Test
    void savedReportsArePersonalAndUnique() throws Exception {
        var made = send(adminA, post(API + "/departments/saved"),
                "{\"name\":\"Pharmacy only\",\"filters\":{\"search\":\"pharm\"},\"columns\":[\"name\"]}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        send(adminA, post(API + "/departments/saved"), "{\"name\":\"Pharmacy only\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("report.name-taken"));
        send(adminA, post(API + "/departments/saved"), "{\"name\":\"  \"}").andExpect(status().isBadRequest());
        send(adminA, post(API + "/departments/saved"), "{\"name\":\"Bad\",\"columns\":[\"nope\"]}").andExpect(status().isBadRequest());
        mvc.perform(get(API + "/departments/saved").cookie(adminA.session())).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].filters.search").value("pharm")).andExpect(jsonPath("$[0].columns[0]").value("name"));
        // Nobody else sees it, and nobody else can remove it.
        mvc.perform(get(API + "/departments/saved").cookie(executiveA.session())).andExpect(jsonPath("$.length()").value(0));
        var id = JsonPath.<String>read(made, "$.id");
        mvc.perform(delete(API + "/saved/" + id).cookie(executiveA.session()).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(delete(API + "/saved/" + id).cookie(adminB.session()).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(delete(API + "/saved/" + id).cookie(adminA.session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(API + "/departments/saved").cookie(adminA.session())).andExpect(jsonPath("$.length()").value(0));
        // The same name can be used again, and by another person.
        send(adminA, post(API + "/departments/saved"), "{\"name\":\"Pharmacy only\"}").andExpect(status().isCreated());
        send(executiveA, post(API + "/departments/saved"), "{\"name\":\"Pharmacy only\"}").andExpect(status().isCreated());
    }

    private void department(Person who, String name) throws Exception {
        send(who, post("/api/v1/organization/departments"), "{\"name\":\"" + name + "\"}").andExpect(status().isCreated());
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "r" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var saved = users.save(user);
        companies.addMember(company, saved.getId(), admin, null);
        var cookie = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        return new Person(saved.getId(), email, cookie);
    }
}

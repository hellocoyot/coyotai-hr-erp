package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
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

class OrganizationApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String BASE = "/api/v1/organization";
    static final List<String> TABLES = List.of("legal_entities", "legal_entity_registrations", "locations",
            "location_weekly_offs", "departments", "designations", "grades", "employee_categories",
            "employment_types");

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
    Cookie adminA;
    Cookie adminB;

    @BeforeEach
    void twoCompanies() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = signedIn(companyA, true);
        adminB = signedIn(companyB, true);
    }

    @Test
    void aNewCompanyStartsWithTheAgreedLists() throws Exception {
        mvc.perform(get(BASE + "/lists/employment_types").cookie(adminA))
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.items[0].name").value("Contract"));
        mvc.perform(get(BASE + "/lists/employee_categories").cookie(adminA)).andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void onlyGradesFollowTheOrderNumber() throws Exception {
        for (var list : List.of("grades", "designations")) {
            create(adminA, "/lists/" + list, "{\"name\":\"Senior\",\"sortOrder\":2}");
            create(adminA, "/lists/" + list, "{\"name\":\"Zonal junior\",\"sortOrder\":1}");
        }
        mvc.perform(get(BASE + "/lists/grades").cookie(adminA))
                .andExpect(jsonPath("$.items[0].name").value("Zonal junior"));
        mvc.perform(get(BASE + "/lists/designations").cookie(adminA))
                .andExpect(jsonPath("$.items[0].name").value("Senior"));
    }

    @Test
    void legalCompanyAndBranchAreSavedWithTheirDetails() throws Exception {
        var entity = create(adminA, "/legal-entities", legalEntity("Sunrise Pvt Ltd"));
        create(adminA, "/branches", branch("Kochi", entity));
        mvc.perform(get(BASE + "/legal-entities").cookie(adminA))
                .andExpect(jsonPath("$.items[0].registrations.PAN").value("AAAAA0000A"))
                .andExpect(jsonPath("$.items[0].currency").value("INR"));
        mvc.perform(get(BASE + "/branches").cookie(adminA))
                .andExpect(jsonPath("$.items[0].radiusM").value(100))
                .andExpect(jsonPath("$.items[0].weeklyOffs[0].dayOfWeek").value(6))
                .andExpect(jsonPath("$.items[0].weeklyOffs[0].weeks.length()").value(2))
                .andExpect(jsonPath("$.items[0].weeklyOffs[1].dayOfWeek").value(7));
    }

    @Test
    void badValuesAreRefused() throws Exception {
        var entity = create(adminA, "/legal-entities", legalEntity("Sunrise"));
        send(adminA, post(BASE + "/branches"), branch("Kochi", entity).replace("Asia/Kolkata", "Mars/Base"))
                .andExpect(jsonPath("$.code").value("timezone.unknown"));
        send(adminA, post(BASE + "/branches"), branch("Kochi", entity).replace("[2,4]", "[6]"))
                .andExpect(status().isBadRequest());
        send(adminA, post(BASE + "/legal-entities"), legalEntity("Other").replace("\"PAN\"", "\"NOPE\""))
                .andExpect(jsonPath("$.code").value("registration.invalid"));
    }

    @Test
    void namesAreUniqueWithinACompanyOnly() throws Exception {
        create(adminA, "/departments", "{\"name\":\"Nursing\"}");
        send(adminA, post(BASE + "/departments"), "{\"name\":\"NURSING\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("name.taken"));
        create(adminB, "/departments", "{\"name\":\"Nursing\"}");
    }

    @Test
    void anOldCopyCannotOverwriteANewerOne() throws Exception {
        var id = create(adminA, "/lists/grades", "{\"name\":\"G1\",\"sortOrder\":1}");
        var change = "{\"name\":\"G2\",\"sortOrder\":1,\"version\":0}";
        send(adminA, put(BASE + "/lists/grades/" + id), change).andExpect(status().isOk());
        send(adminA, put(BASE + "/lists/grades/" + id), change.replace("G2", "G3"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("record.changed"));
    }

    @Test
    void aDepartmentCannotGoUnderItsOwnSubDepartment() throws Exception {
        var top = create(adminA, "/departments", "{\"name\":\"Care\"}");
        var sub = create(adminA, "/departments", "{\"name\":\"Nursing\",\"parentId\":\"%s\"}".formatted(top));
        send(adminA, put(BASE + "/departments/" + top),
                "{\"name\":\"Care\",\"parentId\":\"%s\",\"version\":0}".formatted(sub))
                .andExpect(jsonPath("$.code").value("department.loop"));
    }

    @Test
    void onlyCompanyAdminsMayUseIt() throws Exception {
        var staff = signedIn(companyA, false);
        mvc.perform(get(BASE + "/departments").cookie(staff)).andExpect(status().isForbidden());
        send(staff, post(BASE + "/departments"), "{\"name\":\"Mine\"}").andExpect(status().isForbidden());
    }

    @Test
    void anotherCompanyCannotBeReadChangedOrLinkedTo() throws Exception {
        var entity = create(adminB, "/legal-entities", legalEntity("Beta Pvt Ltd"));
        var branch = create(adminB, "/branches", branch("Beta branch", entity));
        var department = create(adminB, "/departments", "{\"name\":\"Secret\"}");
        var grade = create(adminB, "/lists/grades", "{\"name\":\"B1\",\"sortOrder\":1}");

        for (var path : List.of("/legal-entities", "/branches", "/departments", "/lists/grades")) {
            mvc.perform(get(BASE + path).cookie(adminA)).andExpect(jsonPath("$.total").value(0));
        }
        send(adminA, put(BASE + "/legal-entities/" + entity),
                legalEntity("Taken").replace("}}", "},\"version\":0}")).andExpect(status().isNotFound());
        for (var path : List.of("/legal-entities/" + entity, "/branches/" + branch, "/departments/" + department,
                "/lists/grades/" + grade)) {
            send(adminA, post(BASE + path + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        }
        send(adminA, post(BASE + "/branches"), branch("Sneaky", entity)).andExpect(status().isNotFound());
        send(adminA, post(BASE + "/departments"), "{\"name\":\"X\",\"parentId\":\"%s\"}".formatted(department))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/departments").cookie(adminB)).andExpect(jsonPath("$.items[0].active").value(true));
    }

    @Test
    void theDatabaseItselfKeepsEveryTableApart() throws Exception {
        var entity = create(adminB, "/legal-entities", legalEntity("Beta Pvt Ltd"));
        create(adminB, "/branches", branch("Beta branch", entity));
        create(adminB, "/departments", "{\"name\":\"D\"}");
        create(adminB, "/lists/grades", "{\"name\":\"B1\",\"sortOrder\":1}");
        create(adminB, "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        var jdbc = new JdbcTemplate(dataSource);
        for (var table : TABLES) {
            var mine = "select count(*) from " + table + " where tenant_id = ?";
            assertThat(asCompany(companyB, () -> jdbc.queryForObject(mine, Integer.class, companyB))).as(table)
                    .isPositive();
            asCompany(companyA, () -> {
                assertThat(jdbc.queryForObject(mine, Integer.class, companyB)).as(table).isZero();
                assertThat(jdbc.update("update " + table + " set tenant_id = tenant_id where tenant_id = ?",
                        companyB)).as(table).isZero();
                assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyB)).as(table).isZero();
                return null;
            });
        }
        // Even a direct insert cannot point at another company's record.
        assertThatThrownBy(() -> asCompany(companyA, () -> jdbc.update("""
                insert into locations (id, tenant_id, name, legal_entity_id, time_zone, created_at, updated_at, version)
                values (uuidv7(), ?, 'x', ?, 'Asia/Kolkata', now(), now(), 0)
                """, companyA, UUID.fromString(entity)))).hasStackTraceContaining("foreign key");
    }

    private static String legalEntity(String name) {
        return """
                {"name":"%s","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4,\
                "registrations":{"PAN":"AAAAA0000A","TAN":""}}""".formatted(name);
    }

    private static String branch(String name, String legalEntityId) {
        return """
                {"name":"%s","legalEntityId":"%s","timeZone":"Asia/Kolkata","weeklyOffs":[\
                {"dayOfWeek":7,"weeks":[1,2,3,4,5],"halfDay":false},\
                {"dayOfWeek":6,"weeks":[2,4],"halfDay":true}]}""".formatted(name, legalEntityId);
    }

    private ResultActions send(Cookie session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String create(Cookie session, String path, String body) throws Exception {
        var response = send(session, post(BASE + path), body).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(response.getResponse().getContentAsString(), "$.id");
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId, true),
                () -> transaction.execute(tx -> work.get()));
    }

    private Cookie signedIn(UUID company, boolean companyAdmin) throws Exception {
        var email = "o" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        companies.addMember(company, users.save(user).getId(), companyAdmin, null);
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}

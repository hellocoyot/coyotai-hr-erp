package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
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

class AuditLogApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String AUDIT = "/api/v1/audit";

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
    @Autowired
    AuditLog audit;

    UUID companyA;
    UUID companyB;
    Cookie adminA;
    Cookie adminB;
    Cookie plainA;
    String adminEmailA;

    @BeforeEach
    void twoCompanies() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminEmailA = email();
        adminA = signedIn(companyA, adminEmailA, true);
        adminB = signedIn(companyB, email(), true);
        plainA = signedIn(companyA, email(), false);
    }

    @Test
    void everyChangeIsRecordedWithWhoAndTheValuesBeforeAndAfter() throws Exception {
        var id = create(adminA, "/api/v1/organization/departments", "{\"name\":\"Nursing\"}");
        send(adminA, put("/api/v1/organization/departments/" + id), "{\"name\":\"Nursing care\",\"version\":0}")
                .andExpect(status().isOk());
        send(adminA, post("/api/v1/organization/departments/" + id + "/active"), "{\"active\":false}")
                .andExpect(status().isNoContent());

        var entries = mvc.perform(get(AUDIT).param("entityType", "Department").cookie(adminA))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3)).andReturn();
        var body = entries.getResponse().getContentAsString();
        // Newest first: switched off, renamed, created.
        assertThat((String) JsonPath.read(body, "$.items[0].action")).isEqualTo("UPDATE");
        assertThat((Object) JsonPath.read(body, "$.items[0].changes.active.from")).isEqualTo(true);
        assertThat((Object) JsonPath.read(body, "$.items[0].changes.active.to")).isEqualTo(false);
        assertThat((Object) JsonPath.read(body, "$.items[1].changes.name.from")).isEqualTo("Nursing");
        assertThat((Object) JsonPath.read(body, "$.items[1].changes.name.to")).isEqualTo("Nursing care");
        assertThat((String) JsonPath.read(body, "$.items[2].action")).isEqualTo("CREATE");
        assertThat((String) JsonPath.read(body, "$.items[2].summary")).isEqualTo("Department “Nursing”");
        assertThat((String) JsonPath.read(body, "$.items[2].actor")).isEqualTo(adminEmailA);
        // Bookkeeping fields are not noise in the log.
        assertThat(body).doesNotContain("\"version\"").doesNotContain("\"updatedAt\"").doesNotContain("tenantId");
    }

    @Test
    void settingsRolesAndPeopleAreRecordedToo() throws Exception {
        send(adminA, post("/api/v1/access/roles"),
                "{\"name\":\"Auditor\",\"permissions\":[\"audit.view\"]}").andExpect(status().isCreated());
        send(adminA, post("/api/v1/company/members"),
                "{\"email\":\"%s\",\"fullName\":\"New Person\"}".formatted(email())).andExpect(status().isCreated());
        mvc.perform(get(AUDIT + "/entity-types").cookie(adminA)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@=='Role')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@=='Person in company')]").isNotEmpty());
    }

    @Test
    void aFailedChangeLeavesNoRecord() throws Exception {
        create(adminA, "/api/v1/organization/departments", "{\"name\":\"Pharmacy\"}");
        send(adminA, post("/api/v1/organization/departments"), "{\"name\":\"Pharmacy\"}").andExpect(status().isConflict());
        mvc.perform(get(AUDIT).param("entityType", "Department").cookie(adminA)).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void onlyPeopleWithTheAuditPermissionCanRead() throws Exception {
        mvc.perform(get(AUDIT).cookie(plainA)).andExpect(status().isForbidden());
        mvc.perform(get(AUDIT + "/entity-types").cookie(plainA)).andExpect(status().isForbidden());
        mvc.perform(get(AUDIT)).andExpect(status().isUnauthorized());
        mvc.perform(get(AUDIT).cookie(adminA)).andExpect(status().isOk());
    }

    @Test
    void oneCompanyNeverSeesAnothersLog() throws Exception {
        create(adminB, "/api/v1/organization/departments", "{\"name\":\"Secret\"}");
        mvc.perform(get(AUDIT).cookie(adminA)).andExpect(jsonPath("$.items[?(@.summary=~/.*Secret.*/)]").isEmpty());
        mvc.perform(get(AUDIT).cookie(adminB)).andExpect(jsonPath("$.items[?(@.summary=~/.*Secret.*/)]").isNotEmpty());
    }

    @Test
    void theDatabaseKeepsTheLogApartAndNeverLetsItBeChanged() throws Exception {
        create(adminB, "/api/v1/organization/departments", "{\"name\":\"Secret\"}");
        var jdbc = new JdbcTemplate(dataSource);
        var mine = "select count(*) from audit_events where tenant_id = ?";
        assertThat(asCompany(companyB, () -> jdbc.queryForObject(mine, Integer.class, companyB))).isPositive();
        asCompany(companyA, () -> {
            assertThat(jdbc.queryForObject(mine, Integer.class, companyB)).isZero();
            return null;
        });
        // Not even the owner of the data can rewrite history through the application's database user.
        assertThatThrownBy(() -> asCompany(companyB, () -> jdbc.update(
                "update audit_events set summary = 'x' where tenant_id = ?", companyB))).hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> asCompany(companyB, () -> jdbc.update(
                "delete from audit_events where tenant_id = ?", companyB))).hasStackTraceContaining("permission denied");
        // Nor can one company write into another's log.
        assertThatThrownBy(() -> asCompany(companyA, () -> jdbc.update("""
                insert into audit_events (id, tenant_id, at, action, entity_type)
                values (uuidv7(), ?, now(), 'CREATE', 'X')""", companyB))).hasStackTraceContaining("row-level security");
    }

    @Test
    void lookingAtSensitiveDataIsRecordedWithoutTheValue() throws Exception {
        var person = UUID.randomUUID();
        asCompany(companyA, () -> {
            audit.recordAccess("Employee", person, "salary");
            return null;
        });
        mvc.perform(get(AUDIT).param("entityType", "Employee").cookie(adminA))
                .andExpect(jsonPath("$.items[0].action").value("ACCESS"))
                .andExpect(jsonPath("$.items[0].summary").value("Viewed salary"))
                .andExpect(jsonPath("$.items[0].entityId").value(person.toString()));
    }

    @Test
    void theLogCanBeFilteredByPersonAndDate() throws Exception {
        create(adminA, "/api/v1/organization/departments", "{\"name\":\"HR\"}");
        mvc.perform(get(AUDIT).param("actor", adminEmailA.substring(0, 8)).cookie(adminA))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get(AUDIT).param("actor", "nobody-like-this").cookie(adminA)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(AUDIT).param("from", "2999-01-01T00:00:00Z").cookie(adminA)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(AUDIT).param("to", "2999-01-01T00:00:00Z").cookie(adminA))
                .andExpect(jsonPath("$.total").value(org.hamcrest.Matchers.greaterThan(0)));
    }

    private static String email() {
        return "a" + UUID.randomUUID() + "@example.test";
    }

    private ResultActions send(Cookie session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String create(Cookie session, String path, String body) throws Exception {
        var response = send(session, post(path), body).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(response.getResponse().getContentAsString(), "$.id");
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(UUID.randomUUID(), companyId),
                () -> transaction.execute(tx -> work.get()));
    }

    private Cookie signedIn(UUID company, String email, boolean companyAdmin) throws Exception {
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        companies.addMember(company, users.save(user).getId(), companyAdmin, null);
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}

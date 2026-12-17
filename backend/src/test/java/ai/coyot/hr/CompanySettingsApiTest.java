package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.organization.domain.CompanySettings;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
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

class CompanySettingsApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String SETTINGS = "/api/v1/company/settings";
    static final String CHECKLIST = "/api/v1/company/checklist";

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
    Cookie plainA;

    @BeforeEach
    void twoCompanies() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = signedIn(companyA, true);
        adminB = signedIn(companyB, true);
        plainA = signedIn(companyA, false);
    }

    @Test
    void aNewCompanyStartsWithDefaultsEveryoneCanRead() throws Exception {
        for (var person : new Cookie[] {adminA, plainA}) {
            mvc.perform(get(SETTINGS).cookie(person)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.dateFormat").value("DAY_MONTH_YEAR"))
                    .andExpect(jsonPath("$.timeFormat").value("H12"))
                    .andExpect(jsonPath("$.weekStartsOn").value("MONDAY"))
                    .andExpect(jsonPath("$.language").value("en"))
                    .andExpect(jsonPath("$.employeeIdExample").value("EMP-0001"))
                    .andExpect(jsonPath("$.version").doesNotExist());
        }
        mvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyThoseWhoMayEditCompanySetupCanChangeSettings() throws Exception {
        send(plainA, put(SETTINGS), settings("HR", 5, null)).andExpect(status().isForbidden());
        send(adminA, put(SETTINGS), settings("hr", 5, null)).andExpect(status().isNoContent());
        mvc.perform(get(SETTINGS).cookie(plainA))
                .andExpect(jsonPath("$.employeeIdPrefix").value("HR"))
                .andExpect(jsonPath("$.employeeIdExample").value("HR-00001"))
                .andExpect(jsonPath("$.dateFormat").value("YEAR_MONTH_DAY"))
                .andExpect(jsonPath("$.contactEmail").value("hello@alpha.example.test"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void nobodyOverwritesAnotherPersonsChange() throws Exception {
        send(adminA, put(SETTINGS), settings("EMP", 4, null)).andExpect(status().isNoContent());
        send(adminA, put(SETTINGS), settings("EMP", 4, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("record.changed"));
        send(adminA, put(SETTINGS), settings("ABC", 4, 0L)).andExpect(status().isNoContent());
        send(adminA, put(SETTINGS), settings("XYZ", 4, 0L)).andExpect(status().isConflict());
    }

    @Test
    void hidingTheChecklistNeverClashesWithSavingSettings() throws Exception {
        // The screen read the settings (no row yet), then someone hides the list, then the settings are saved.
        mvc.perform(get(SETTINGS).cookie(adminA)).andExpect(jsonPath("$.version").doesNotExist());
        send(adminA, post(CHECKLIST + "/hidden"), "{\"hidden\":true}").andExpect(status().isNoContent());
        send(adminA, put(SETTINGS), settings("EMP", 4, null)).andExpect(status().isNoContent());
        // Once saved, the list can be shown and hidden again without moving the settings version.
        send(adminA, post(CHECKLIST + "/hidden"), "{\"hidden\":false}").andExpect(status().isNoContent());
        send(adminA, post(CHECKLIST + "/hidden"), "{\"hidden\":true}").andExpect(status().isNoContent());
        mvc.perform(get(SETTINGS).cookie(adminA)).andExpect(jsonPath("$.version").value(1));
        send(adminA, put(SETTINGS), settings("ABC", 4, 1L)).andExpect(status().isNoContent());
        mvc.perform(get(CHECKLIST).cookie(adminA)).andExpect(jsonPath("$.hidden").value(true));
    }

    @Test
    void badValuesAreRefused() throws Exception {
        send(adminA, put(SETTINGS), settings("EMP", 2, null)).andExpect(status().isBadRequest());
        send(adminA, put(SETTINGS), settings("EMP", 9, null)).andExpect(status().isBadRequest());
        send(adminA, put(SETTINGS), settings("E M!", 4, null)).andExpect(status().isBadRequest());
        send(adminA, put(SETTINGS), settings("EMP", 4, null).replace("\"en\"", "\"xx\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("language.unknown"));
        send(adminA, put(SETTINGS), settings("EMP", 4, null).replace("\"DAY_MONTH_YEAR\"", "\"SOON\"").replace("YEAR_MONTH_DAY", "SOON"))
                .andExpect(status().isBadRequest());
        send(adminA, put(SETTINGS), settings("EMP", 4, null).replace("hello@alpha.example.test", "not an email"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theChecklistTicksItselfOffAndCanBeHidden() throws Exception {
        mvc.perform(get(CHECKLIST).cookie(plainA)).andExpect(status().isForbidden());
        mvc.perform(get(CHECKLIST).cookie(adminA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(false))
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[?(@.done==true)].code").value("people"));

        var entity = createId(adminA, "/api/v1/organization/legal-entities", """
                {"name":"Alpha Pvt Ltd","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4}""");
        createId(adminA, "/api/v1/organization/branches", """
                {"name":"Main","legalEntityId":"%s","timeZone":"Asia/Kolkata"}""".formatted(entity));
        createId(adminA, "/api/v1/organization/departments", "{\"name\":\"HR\"}");
        send(adminA, put(SETTINGS), settings("EMP", 4, null)).andExpect(status().isNoContent());
        mvc.perform(get(CHECKLIST).cookie(adminA))
                .andExpect(jsonPath("$.items[?(@.done==false)]").isEmpty());

        send(adminA, post(CHECKLIST + "/hidden"), "{\"hidden\":true}").andExpect(status().isNoContent());
        mvc.perform(get(CHECKLIST).cookie(adminA)).andExpect(jsonPath("$.hidden").value(true));
        // Hiding the checklist does not touch the settings the company saved.
        mvc.perform(get(SETTINGS).cookie(adminA)).andExpect(jsonPath("$.employeeIdPrefix").value("EMP"));
        send(plainA, post(CHECKLIST + "/hidden"), "{\"hidden\":false}").andExpect(status().isForbidden());
    }

    @Test
    void oneCompanyNeverSeesOrChangesAnothersSettings() throws Exception {
        send(adminB, put(SETTINGS), settings("BETA", 6, null)).andExpect(status().isNoContent());
        mvc.perform(get(SETTINGS).cookie(adminA)).andExpect(jsonPath("$.employeeIdPrefix").value("EMP"))
                .andExpect(jsonPath("$.version").doesNotExist());
        send(adminA, put(SETTINGS), settings("ALPHA", 4, null)).andExpect(status().isNoContent());
        mvc.perform(get(SETTINGS).cookie(adminB)).andExpect(jsonPath("$.employeeIdPrefix").value("BETA"))
                .andExpect(jsonPath("$.version").value(0));
        mvc.perform(get(CHECKLIST).cookie(adminB)).andExpect(jsonPath("$.items[?(@.code=='settings')].done").value(true));
    }

    @Test
    void theDatabaseItselfKeepsSettingsApart() throws Exception {
        send(adminB, put(SETTINGS), settings("BETA", 6, null)).andExpect(status().isNoContent());
        var jdbc = new JdbcTemplate(dataSource);
        var mine = "select count(*) from company_settings where tenant_id = ?";
        assertThat(asCompany(companyB, () -> jdbc.queryForObject(mine, Integer.class, companyB))).isEqualTo(1);
        asCompany(companyA, () -> {
            assertThat(jdbc.queryForObject(mine, Integer.class, companyB)).isZero();
            assertThat(jdbc.update("update company_settings set phone = 'x' where tenant_id = ?", companyB)).isZero();
            assertThat(jdbc.update("delete from company_settings where tenant_id = ?", companyB)).isZero();
            return null;
        });
    }

    @Test
    void employeeNumbersArePaddedWithAnOptionalPrefix() {
        assertThat(CompanySettings.employeeId("EMP", 4, 42)).isEqualTo("EMP-0042");
        assertThat(CompanySettings.employeeId("", 3, 7)).isEqualTo("007");
        assertThat(CompanySettings.employeeId("HR", 3, 12345)).isEqualTo("HR-12345");
    }

    private static String settings(String prefix, int digits, Long version) {
        return """
                {"displayName":"Alpha Hospitals","contactEmail":"hello@alpha.example.test","phone":"+91 484 000 0000",\
                "website":"https://alpha.example.test","dateFormat":"YEAR_MONTH_DAY","timeFormat":"H24","language":"en",\
                "weekStartsOn":"SUNDAY","employeeIdPrefix":"%s","employeeIdDigits":%d,"version":%s}"""
                .formatted(prefix, digits, version);
    }

    private ResultActions send(Cookie session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String createId(Cookie session, String path, String body) throws Exception {
        var response = send(session, post(path), body).andExpect(status().isCreated()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(response.getResponse().getContentAsString(), "$.id");
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId),
                () -> transaction.execute(tx -> work.get()));
    }

    private Cookie signedIn(UUID company, boolean companyAdmin) throws Exception {
        var email = "s" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        companies.addMember(company, users.save(user).getId(), companyAdmin, null);
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}

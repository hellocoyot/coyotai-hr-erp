package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.PlatformRole;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import java.util.function.ToIntFunction;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

// "View as" is off by default; these tests keep its rules proven for the day it is switched back on.
@TestPropertySource(properties = "app.platform.view-as-enabled=true")
class PlatformApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String PILOT = CompanyService.PILOT_PLAN.toString();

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

    Cookie platform;
    UUID company;
    Cookie companyAdmin;

    @BeforeEach
    void setUp() throws Exception {
        platform = signIn(newUser(true));
        company = companies.createCompany("Gamma " + UUID.randomUUID(), null);
        companyAdmin = signIn(addToCompany(company, true));
    }

    @Test
    void onlyPlatformAdminsCanUseTheConsole() throws Exception {
        for (var path : new String[] {"/api/platform/v1/companies", "/api/platform/v1/plans",
                "/api/platform/v1/usage", "/api/platform/v1/log", "/api/platform/v1/support/current"}) {
            mvc.perform(get(path).cookie(companyAdmin)).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/platform/v1/companies")).andExpect(status().isUnauthorized());
    }

    @Test
    void aNewCompanyGetsItsFirstAdmin() throws Exception {
        var name = "Delta " + UUID.randomUUID();
        var id = create("{\"name\":\"%s\",\"planId\":\"%s\",\"adminName\":\"First Admin\",\"adminEmail\":\"%s\"}"
                .formatted(name, PILOT, email()));

        var detail = send(platform, get("/api/platform/v1/companies/" + id), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.company.people").value(1))
                .andExpect(jsonPath("$.company.status").value("ACTIVE"))
                .andExpect(jsonPath("$.planName").value("Pilot (all modules)"))
                .andExpect(jsonPath("$.modules.length()").value(20))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(detail, "$.people[0].fullName")).isEqualTo("First Admin");
        assertThat(asCompany(UUID.fromString(id), db -> db.queryForObject(
                "select count(*) from membership_roles where builtin = 'COMPANY_ADMIN'", Integer.class))).isEqualTo(1);

        send(platform, get("/api/platform/v1/companies?search=" + name.substring(0, 12).toLowerCase()), null)
                .andExpect(jsonPath("$.items[?(@.id == '%s')]".formatted(id)).exists());
        send(platform, post("/api/platform/v1/companies"),
                "{\"name\":\"%s\",\"planId\":\"%s\",\"adminName\":\"X\",\"adminEmail\":\"%s\"}"
                        .formatted(name.toUpperCase(), PILOT, email()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("name.taken"));
        send(platform, post("/api/platform/v1/companies"),
                "{\"name\":\"Other %s\",\"planId\":\"%s\",\"adminName\":\"X\",\"adminEmail\":\"%s\"}"
                        .formatted(UUID.randomUUID(), UUID.randomUUID(), email()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("plan.missing"));
        send(platform, post("/api/platform/v1/companies"),
                "{\"name\":\"Limit %s\",\"planId\":\"%s\",\"employeeLimit\":0,\"adminName\":\"X\",\"adminEmail\":\"%s\"}"
                        .formatted(UUID.randomUUID(), PILOT, email())).andExpect(status().isBadRequest());
    }

    @Test
    void aPlanDecidesWhichModulesACompanyHas() throws Exception {
        var plan = createPlan("Starter " + UUID.randomUUID(), "[\"leave\",\"attendance\"]");
        var id = create("{\"name\":\"Eps %s\",\"planId\":\"%s\",\"adminName\":\"A\",\"adminEmail\":\"%s\"}"
                .formatted(UUID.randomUUID(), plan, email()));
        var admin = signIn(addToCompany(UUID.fromString(id), true));

        mvc.perform(get("/api/v1/companies/mine").cookie(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.modules[0]").value("employees")) // always on
                .andExpect(jsonPath("$.modules[1]").value("attendance"))
                .andExpect(jsonPath("$.modules[2]").value("leave"))
                .andExpect(jsonPath("$.modules.length()").value(3));

        // This company also gets payroll, and loses leave.
        var version = (Integer) JsonPath.read(send(platform, get("/api/platform/v1/companies/" + id), null)
                .andReturn().getResponse().getContentAsString(), "$.company.version");
        send(platform, put("/api/platform/v1/companies/" + id),
                "{\"name\":\"Eps %s\",\"planId\":\"%s\",\"modules\":[\"attendance\",\"payroll\"],\"version\":%d}"
                        .formatted(UUID.randomUUID(), plan, version)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/companies/mine").cookie(admin)).andExpect(jsonPath("$.modules[1]").value("attendance"))
                .andExpect(jsonPath("$.modules[2]").value("payroll")).andExpect(jsonPath("$.modules.length()").value(3));

        // A stale screen cannot overwrite a newer change.
        send(platform, put("/api/platform/v1/companies/" + id),
                "{\"name\":\"Eps again %s\",\"planId\":\"%s\",\"modules\":[],\"version\":%d}"
                        .formatted(UUID.randomUUID(), plan, version)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("record.changed"));
        send(platform, post("/api/platform/v1/plans"), "{\"name\":\"Bad\",\"modules\":[\"nothing\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("module.unknown"));

        // A plan that is switched off cannot be given to a new company.
        send(platform, post("/api/platform/v1/plans/" + plan + "/active"), "{\"active\":false}")
                .andExpect(status().isNoContent());
        send(platform, post("/api/platform/v1/companies"),
                "{\"name\":\"Zeta %s\",\"planId\":\"%s\",\"adminName\":\"A\",\"adminEmail\":\"%s\"}"
                        .formatted(UUID.randomUUID(), plan, email()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("plan.off"));
    }

    @Test
    void aSuspendedCompanyIsClosedToItsPeopleAndACompanyThatIsClosedStaysClosed() throws Exception {
        mvc.perform(get("/api/v1/organization/departments").cookie(companyAdmin)).andExpect(status().isOk());

        send(platform, post("/api/platform/v1/companies/" + company + "/status"), "{\"status\":\"SUSPENDED\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/organization/departments").cookie(companyAdmin)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/companies/mine").cookie(companyAdmin))
                .andExpect(jsonPath("$.companies.length()").value(0));

        send(platform, post("/api/platform/v1/companies/" + company + "/status"), "{\"status\":\"ACTIVE\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/organization/departments").cookie(companyAdmin)).andExpect(status().isOk());

        send(platform, post("/api/platform/v1/companies/" + company + "/status"), "{\"status\":\"CLOSED\"}")
                .andExpect(status().isNoContent());
        send(platform, post("/api/platform/v1/companies/" + company + "/status"), "{\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("company.closed"));
        send(platform, post("/api/platform/v1/companies/" + company + "/status"), "{\"status\":\"PAUSED\"}")
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/organization/departments").cookie(companyAdmin)).andExpect(status().isForbidden());
    }

    @Test
    void viewAsNeedsAReasonIsReadOnlyEndsAndIsRecorded() throws Exception {
        send(platform, post("/api/platform/v1/support/sessions"),
                "{\"companyId\":\"%s\",\"reason\":\"too short\"}".formatted(company))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("reason.short"));
        send(companyAdmin, post("/api/platform/v1/support/sessions"),
                "{\"companyId\":\"%s\",\"reason\":\"I would like to look around\"}".formatted(company))
                .andExpect(status().isForbidden());

        // Before: the platform admin belongs to no company.
        mvc.perform(get("/api/v1/organization/departments").cookie(platform)).andExpect(status().isForbidden());

        send(platform, post("/api/platform/v1/support/sessions"),
                "{\"companyId\":\"%s\",\"reason\":\"Helping with the branch setup, ticket 12\"}".formatted(company))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/companies/mine").cookie(platform)).andExpect(status().isOk())
                .andExpect(jsonPath("$.viewAs.reason").value("Helping with the branch setup, ticket 12"))
                .andExpect(jsonPath("$.activeId").value(company.toString()));
        mvc.perform(get("/api/v1/organization/departments").cookie(platform)).andExpect(status().isOk());
        send(platform, post("/api/v1/organization/departments"), "{\"name\":\"Nope\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("view-as.read-only"));
        mvc.perform(get("/api/platform/v1/companies").cookie(platform)).andExpect(status().isOk());

        // The company can see that support looked in; it is in the record.
        assertThat(asCompany(company, db -> db.queryForObject("select count(*) from support_sessions",
                Integer.class))).isEqualTo(1);
        var log = send(platform, get("/api/platform/v1/log"), null).andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(log, "$.items[0].action")).isEqualTo("support.started");
        assertThat((String) JsonPath.read(log, "$.items[0].reason")).contains("ticket 12");

        // An hour at first, then an hour at a time, never past four.
        for (var i = 0; i < 3; i++) {
            send(platform, post("/api/platform/v1/support/current/extend"), "{}").andExpect(status().isOk());
        }
        send(platform, post("/api/platform/v1/support/current/extend"), "{}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("support.longest"));

        send(platform, post("/api/platform/v1/support/current/stop"), "{}").andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/organization/departments").cookie(platform)).andExpect(status().isForbidden());
        mvc.perform(get("/api/platform/v1/support/current").cookie(platform)).andExpect(status().isNoContent());
    }

    @Test
    void viewAsEndsByItself() throws Exception {
        send(platform, post("/api/platform/v1/support/sessions"),
                "{\"companyId\":\"%s\",\"reason\":\"Checking a reported problem\"}".formatted(company))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/organization/departments").cookie(platform)).andExpect(status().isOk());

        asPlatform(db -> db.update("update support_sessions set expires_at = now() - interval '1 minute'"));
        mvc.perform(get("/api/v1/organization/departments").cookie(platform)).andExpect(status().isForbidden());
        mvc.perform(get("/api/platform/v1/support/current").cookie(platform)).andExpect(status().isNoContent());
    }

    @Test
    void theDatabaseKeepsPlatformRecordsApart() throws Exception {
        var other = companies.createCompany("Theta " + UUID.randomUUID(), null);
        send(platform, post("/api/platform/v1/support/sessions"),
                "{\"companyId\":\"%s\",\"reason\":\"Looking at company two\"}".formatted(other))
                .andExpect(status().isCreated());
        asPlatform(db -> db.update("insert into tenant_modules (tenant_id, module_code, enabled)"
                + " values (?, 'leave', false)", other));
        asPlatform(db -> db.update("insert into tenant_module_breaks (id, tenant_id, module_code, off_at)"
                + " values (?, ?, 'leave', now())", UUID.randomUUID(), other));

        for (var table : new String[] {"tenant_modules", "tenant_module_breaks", "support_sessions"}) {
            var rows = "select count(*) from " + table + " where tenant_id = ?";
            // A company sees its own rows, and never another company's.
            assertThat(asCompany(other, db -> db.queryForObject(rows, Integer.class, other))).as(table).isPositive();
            assertThat(asCompany(company, db -> db.queryForObject(rows, Integer.class, other))).as(table).isZero();
            // Nobody but the platform may change them, not even their own company.
            assertThat(asCompany(company, db -> db.update("update " + table + " set tenant_id = tenant_id"
                    + " where tenant_id = ?", other))).as(table).isZero();
            assertThat(asCompany(other, db -> db.update("update " + table + " set tenant_id = tenant_id"
                    + " where tenant_id = ?", other))).as(table).isZero();
            assertThat(asCompany(company, db -> db.update("delete from " + table + " where tenant_id = ?", other)))
                    .as(table).isZero();
        }
        assertThrows(Exception.class, () -> asCompany(other, db -> db.update(
                "insert into tenant_modules (tenant_id, module_code, enabled) values (?, 'payroll', true)", other)));

        assertThrows(Exception.class, () -> asCompany(other, db -> db.update("insert into tenant_module_breaks"
                + " (id, tenant_id, module_code, off_at) values (?, ?, 'payroll', now())", UUID.randomUUID(), other)));

        // The platform record is invisible outside the platform and can never be edited or deleted.
        assertThat(asCompany(company, db -> db.queryForObject("select count(*) from platform_events",
                Integer.class))).isZero();
        assertThat(asPlatform(db -> db.queryForObject("select count(*) from platform_events", Integer.class)))
                .isPositive();
        assertThrows(Exception.class, () -> asPlatform(db -> db.update("delete from platform_events")));
        assertThrows(Exception.class, () -> asPlatform(db -> db.update("update platform_events set action = 'x'")));
    }

    private int asCompany(UUID companyId, ToIntFunction<JdbcTemplate> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId),
                () -> transaction.execute(tx -> work.applyAsInt(new JdbcTemplate(dataSource))));
    }

    private int asPlatform(ToIntFunction<JdbcTemplate> work) {
        return TenantContext.runAs(TenantContext.Scope.forPlatform(null),
                () -> transaction.execute(tx -> work.applyAsInt(new JdbcTemplate(dataSource))));
    }

    private String create(String body) throws Exception {
        var response = send(platform, post("/api/platform/v1/companies"), body).andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(response.getResponse().getContentAsString(), "$.id");
    }

    private String createPlan(String name, String modules) throws Exception {
        var response = send(platform, post("/api/platform/v1/plans"),
                "{\"name\":\"%s\",\"employeeLimit\":5,\"modules\":%s}".formatted(name, modules))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(response.getResponse().getContentAsString(), "$.id");
    }

    @Test
    void supportCanLookAndUseViewAsButChangeNothing() throws Exception {
        var support = signIn(newSupportUser());
        for (var path : new String[] {"/api/platform/v1/companies", "/api/platform/v1/companies/" + company,
                "/api/platform/v1/plans", "/api/platform/v1/usage", "/api/platform/v1/log",
                "/api/platform/v1/support/current"}) {
            mvc.perform(get(path).cookie(support)).andExpect(status().is2xxSuccessful());
        }
        mvc.perform(get("/api/v1/auth/me").cookie(support)).andExpect(jsonPath("$.platformSupport").value(true))
                .andExpect(jsonPath("$.platformAdmin").value(false));

        send(support, post("/api/platform/v1/companies"),
                "{\"name\":\"X\",\"planId\":\"%s\",\"adminName\":\"A\",\"adminEmail\":\"%s\"}"
                        .formatted(PILOT, email())).andExpect(status().isForbidden());
        send(support, post("/api/platform/v1/companies/" + company + "/status"), "{\"status\":\"SUSPENDED\"}")
                .andExpect(status().isForbidden());
        send(support, post("/api/platform/v1/plans"), "{\"name\":\"P\",\"modules\":[]}")
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/platform/v1/users").cookie(support)).andExpect(status().isForbidden());
        send(support, post("/api/platform/v1/users"),
                "{\"email\":\"%s\",\"fullName\":\"Y\",\"role\":\"ADMIN\"}".formatted(email()))
                .andExpect(status().isForbidden());

        send(support, post("/api/platform/v1/support/sessions"),
                "{\"companyId\":\"%s\",\"reason\":\"Looking into a support ticket\"}".formatted(company))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/organization/departments").cookie(support)).andExpect(status().isOk());
        send(support, post("/api/v1/organization/departments"), "{\"name\":\"Nope\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("view-as.read-only"));
    }

    @Test
    void platformAdminsManageThePlatformTeam() throws Exception {
        var address = email();
        var created = send(platform, post("/api/platform/v1/users"),
                "{\"email\":\"%s\",\"fullName\":\"New Support\",\"role\":\"SUPPORT\"}".formatted(address))
                .andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/platform/v1/users").cookie(platform)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email=='%s')].role".formatted(address)).value("SUPPORT"))
                .andExpect(jsonPath("$[?(@.email=='%s')].status".formatted(address)).value("INVITED"));

        send(platform, post("/api/platform/v1/users"),
                "{\"email\":\"%s\",\"fullName\":\"Again\",\"role\":\"ADMIN\"}".formatted(address))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("user.exists"));

        send(platform, put("/api/platform/v1/users/" + id), "{\"role\":\"ADMIN\"}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/platform/v1/users").cookie(platform))
                .andExpect(jsonPath("$[?(@.email=='%s')].role".formatted(address)).value("ADMIN"));

        // Nobody can change or remove their own access, so the team can never be left without an admin.
        var myEmail = newUser(true);
        var me = signIn(myEmail);
        var myId = users.findByEmail(myEmail).orElseThrow().getId();
        send(me, put("/api/platform/v1/users/" + myId), "{\"role\":\"SUPPORT\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("platform.self"));
        mvc.perform(delete("/api/platform/v1/users/" + myId).cookie(me).with(csrf()))
                .andExpect(status().isConflict());

        mvc.perform(delete("/api/platform/v1/users/" + id).cookie(platform).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/platform/v1/users").cookie(platform))
                .andExpect(jsonPath("$[?(@.email=='%s')]".formatted(address)).isEmpty());
        mvc.perform(delete("/api/platform/v1/users/" + id).cookie(platform).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/platform/v1/log").cookie(platform)).andExpect(jsonPath("$.items[?(@.action=='team.added')]").isNotEmpty())
                .andExpect(jsonPath("$.items[?(@.action=='team.removed')]").isNotEmpty());
    }

    @Test
    void givingAnExistingPersonPlatformAccessSignsThemOutAndRemovingEndsIt() throws Exception {
        var supportEmail = addToCompany(company, false);
        var session = signIn(supportEmail);
        mvc.perform(get("/api/v1/auth/me").cookie(session)).andExpect(status().isOk());
        send(platform, post("/api/platform/v1/users"),
                "{\"email\":\"%s\",\"fullName\":\"Ignored\",\"role\":\"SUPPORT\"}".formatted(supportEmail))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/auth/me").cookie(session)).andExpect(status().isUnauthorized());

        var again = signIn(supportEmail);
        mvc.perform(get("/api/platform/v1/companies").cookie(again)).andExpect(status().isOk());
        String id = users.findByEmail(supportEmail).orElseThrow().getId().toString();
        mvc.perform(delete("/api/platform/v1/users/" + id).cookie(platform).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/platform/v1/companies").cookie(again)).andExpect(status().isUnauthorized());
        var third = signIn(supportEmail);
        mvc.perform(get("/api/platform/v1/companies").cookie(third)).andExpect(status().isForbidden());
    }

    private ResultActions send(Cookie as, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.cookie(as);
        if (body != null) {
            request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private static String email() {
        return "n" + UUID.randomUUID() + "@example.test";
    }

    private String newSupportUser() {
        var email = email();
        var user = User.invited(email, "Support Person", PlatformRole.SUPPORT, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        users.save(user);
        return email;
    }

    private String newUser(boolean platformAdmin) {
        var email = email();
        var user = User.invited(email, "Test Person", platformAdmin, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        users.save(user);
        return email;
    }

    private String addToCompany(UUID companyId, boolean admin) {
        var email = email();
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        companies.addMember(companyId, users.save(user).getId(), admin, null);
        return email;
    }

    private Cookie signIn(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}

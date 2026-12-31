package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.platform.application.PlatformCompanyService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Step 0.9: a module that is off for a company. The server refuses its requests, nothing is deleted, switching it back on
 * restores everything, and other companies notice nothing. The person asking holds every permission throughout.
 * Own context, like the other tests that use the csrf() helper a lot.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=module-switches")
class ModuleSwitchesApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
    static final String DAYS = "?from=" + TODAY.minusDays(3) + "&to=" + TODAY;

    /** Every screen's request, by the module that must be on. {@code #} is the person's employee id. */
    static final Map<String, List<String>> PATHS = Map.of(
            "dashboard", List.of("/dashboard/hr", "/dashboard/attendance", "/dashboard/leave"),
            "leave", List.of("/dashboard/leave", "/leave-calendar", "/leave-types"),
            "attendance", List.of("/attendance/rules", "/attendance/days" + DAYS, "/punches" + DAYS, "/punch-rules",
                    "/punch-exemptions", "/shifts", "/employees/#/shifts", "/me/punches/today", "/me/punches" + DAYS,
                    "/me/attendance" + DAYS, "/me/corrections" + DAYS, "/dashboard/attendance"),
            "documents", List.of("/document-types", "/employees/#/documents", "/me/documents", "/me/document-types"),
            "letters", List.of("/letters", "/letter-templates", "/letter-signing", "/employees/#/letters", "/me/letters"),
            "policies", List.of("/policies", "/policies/mine"),
            "reports", List.of("/reports", "/reports/employees/run", "/reports/employees/export"),
            "self_service", List.of("/me/summary", "/me/change-options", "/announcements", "/announcements/mine",
                    "/policies/mine", "/me/documents", "/me/document-types", "/me/letters", "/me/attendance" + DAYS,
                    "/me/corrections" + DAYS, "/me/time"));

    /** These must answer whatever is switched off. */
    static final List<String> ALWAYS = List.of("/auth/me", "/companies/mine", "/company/settings", "/company/members",
            "/organization/branches", "/access/roles", "/audit", "/approvals/inbox", "/approvals/mine",
            "/approvals/chains", "/notifications", "/notifications/wording", "/employees", "/employees/me",
            "/employees/team", "/employees/#", "/employees/#/job", "/employees/#/history", "/employees/#/records",
            "/custom-fields", "/imports");

    record Person(UUID company, Cookie session, String employeeId) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    PlatformCompanyService platform;
    @Autowired
    UserRepository users;
    @Autowired
    EmployeeRepository employees;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TransactionTemplate transaction;

    Person a;
    Person b;

    @BeforeEach
    void setUp() throws Exception {
        a = person("Alpha ");
        b = person("Beta ");
    }

    @Test
    void aModuleThatIsOffIsRefusedAndComesBackWhileTheOtherCompanyWorksOn() throws Exception {
        for (var entry : PATHS.entrySet()) {
            for (var path : entry.getValue()) {
                open(a, path);
            }
            ModuleControl.off(platform, a.company(), entry.getKey());
            for (var path : entry.getValue()) {
                refused(a, path);
                open(b, path);
            }
            for (var path : ALWAYS) {
                open(a, path);
            }
            ModuleControl.allOn(platform, a.company());
            for (var path : entry.getValue()) {
                open(a, path);
            }
        }
    }

    @Test
    void changesAreRefusedTooAndTheDataIsStillThereAfterwards() throws Exception {
        var shift = "{\"name\":\"Day\",\"code\":\"DAY\",\"kind\":\"FIXED\"}";
        send(a, post("/api/v1/document-types"), documentType("Health card")).andExpect(status().isCreated());
        ModuleControl.off(platform, a.company(), "documents", "attendance");
        send(a, post("/api/v1/document-types"), documentType("Another")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("module.off"));
        send(a, post("/api/v1/shifts"), shift).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("module.off"));
        ModuleControl.allOn(platform, a.company());
        var names = JsonPath.<List<String>>read(open(a, "/document-types"), "$..name");
        assertThat(names).contains("Health card").doesNotContain("Another");
    }

    @Test
    void punchingStaysWithoutSelfServiceAndHolidaysStayWithAttendanceOrLeave() throws Exception {
        ModuleControl.off(platform, a.company(), "self_service");
        open(a, "/me/punches/today");
        open(a, "/holiday-calendars");
        open(a, "/policies"); // the Setup screen
        refused(a, "/me/time");

        ModuleControl.allOn(platform, a.company());
        for (var one : List.of("attendance", "leave")) {
            ModuleControl.off(platform, a.company(), one);
            open(a, "/holiday-calendars");
            open(a, "/me/time");
            ModuleControl.allOn(platform, a.company());
        }
        ModuleControl.off(platform, a.company(), "attendance", "leave");
        refused(a, "/holiday-calendars");
        refused(a, "/me/time");
    }

    @Test
    void reportsAndSummariesLeaveOutAModuleThatIsOff() throws Exception {
        assertThat(JsonPath.<List<String>>read(open(a, "/reports"), "$[*].code"))
                .contains("punches", "attendance-days", "attendance-totals", "letters", "pending-documents", "employees");
        assertThat(JsonPath.<Integer>read(open(a, "/dashboard/hr"), "$.pendingDocuments")).isZero();
        ModuleControl.off(platform, a.company(), "attendance", "letters", "documents");
        assertThat(JsonPath.<List<String>>read(open(a, "/reports"), "$[*].code"))
                .contains("employees").doesNotContain("punches", "attendance-days", "attendance-totals", "letters", "pending-documents");
        for (var code : List.of("attendance-branches", "attendance-late", "attendance-register", "overtime")) {
            refused(a, "/reports/" + code + "/run");
        }
        assertThat(JsonPath.<List<String>>read(open(a, "/reports"), "$[*].code")).contains("leave-requests", "leave-departments", "leave-history");
        ModuleControl.off(platform, a.company(), "attendance", "letters", "documents", "leave");
        refused(a, "/reports/leave-departments/run");
        refused(a, "/reports/leave-history/run");
        refused(a, "/reports/punches/run");
        refused(a, "/reports/letters/export");
        refused(a, "/reports/pending-documents/saved");
        assertThat(JsonPath.<Map<String, Object>>read(open(a, "/dashboard/hr"), "$").get("pendingDocuments")).isNull();
        assertThat(JsonPath.<List<Object>>read(open(a, "/me/summary"), "$.recentLetters")).isEmpty();
    }

    @Test
    void anotherSpellingOfTheAddressDoesNotGetIn() throws Exception {
        ModuleControl.off(platform, a.company(), "attendance");
        for (var path : List.of("/shifts/", "/shifts;x=1", "/%73hifts", "/SHIFTS", "//shifts")) {
            var answer = mvc.perform(get(java.net.URI.create("/api/v1" + path)).cookie(a.session())).andReturn().getResponse();
            assertThat(answer.getStatus()).as(path).isIn(400, 403, 404);
        }
    }

    @Test
    void employeesCannotBeSwitchedOffByCompanyOrPlan() throws Exception {
        platform.update(null, a.company(), "Alpha " + UUID.randomUUID(), CompanyService.PILOT_PLAN, null, java.util.Set.of(),
                platform.detail(null, a.company()).company().version());
        assertThat(platform.detail(null, a.company()).modules()).containsExactly("employees");
        open(a, "/employees");
        var plan = platform.createPlan(null, "Tiny " + UUID.randomUUID(), null, List.of());
        assertThat(platform.plans(null).stream().filter(p -> p.id().equals(plan)).findFirst().orElseThrow().modules())
                .containsExactly("employees");
    }

    @Test
    void theTimesAModuleWasOffAreNotedForTheCompanyAndForAPlan() throws Exception {
        ModuleControl.off(platform, a.company(), "letters");
        assertThat(breaks(a, "letters", "on_at is null")).isEqualTo(1);
        assertThat(breaks(b, "letters", "true")).isZero();
        ModuleControl.off(platform, a.company(), "letters", "reports"); // letters is still off: no second line
        assertThat(breaks(a, "letters", "true")).isEqualTo(1);
        ModuleControl.allOn(platform, a.company());
        assertThat(breaks(a, "letters", "on_at is not null")).isEqualTo(1);
        assertThat(breaks(a, "letters", "on_at is null")).isZero();

        // A plan that loses and regains a module does the same for the companies on it, from their first day.
        var name = "Plan " + UUID.randomUUID();
        var plan = platform.createPlan(null, name, null, List.of("letters"));
        var company = platform.create(null, "Gamma " + UUID.randomUUID(), plan, null, "First Admin",
                "g" + UUID.randomUUID() + "@example.test");
        var c = new Person(company, null, null);
        assertThat(breaks(c, "attendance", "on_at is null")).isEqualTo(1);
        assertThat(breaks(c, "letters", "true")).isZero();
        platform.updatePlan(null, plan, name, null, List.of("attendance"), 0);
        assertThat(breaks(c, "attendance", "on_at is not null")).isEqualTo(1);
        assertThat(breaks(c, "letters", "on_at is null")).isEqualTo(1);
    }

    // ----- helpers -----

    private int breaks(Person who, String module, String condition) {
        return TenantContext.runAs(new TenantContext.Scope(null, who.company()), () -> transaction.execute(tx ->
                jdbc.queryForObject("select count(*) from tenant_module_breaks where module_code = ? and " + condition,
                        Integer.class, module)));
    }

    private static String documentType(String name) {
        return "{\"name\":\"" + name + "\",\"hasExpiry\":false,\"confidential\":false}";
    }

    private String open(Person who, String path) throws Exception {
        var answer = mvc.perform(get("/api/v1" + path.replace("#", who.employeeId())).cookie(who.session())).andReturn()
                .getResponse();
        assertThat(answer.getStatus()).as(path + " " + answer.getErrorMessage()).isEqualTo(200);
        return answer.getContentAsString();
    }

    private void refused(Person who, String path) throws Exception {
        mvc.perform(get("/api/v1" + path.replace("#", who.employeeId())).cookie(who.session()))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("module.off"))
                .andExpect(jsonPath("$.status").value(403));
    }

    private org.springframework.test.web.servlet.ResultActions send(Person who, MockHttpServletRequestBuilder request,
            String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** A Company admin (every permission) with their own employee record, in a company of their own. */
    private Person person(String company) throws Exception {
        var id = companies.createCompany(company + UUID.randomUUID(), null);
        var email = "m" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var saved = users.save(user);
        companies.addMember(id, saved.getId(), true, null);
        var session = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        var person = new Person(id, session, null);
        String employee = JsonPath.read(send(person, post("/api/v1/employees"), """
                {"firstName":"Asha","lastName":"Nair","dateOfBirth":"1991-05-05","gender":"FEMALE","contactNumber":"+91 98765 43210"}""")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        TenantContext.runAs(new TenantContext.Scope(null, id), () -> transaction.execute(tx -> {
            var row = employees.findById(UUID.fromString(employee)).orElseThrow();
            row.setUserId(saved.getId());
            row.touch(saved.getId(), Instant.now());
            return employees.saveAndFlush(row);
        }));
        return new Person(id, session, employee);
    }
}

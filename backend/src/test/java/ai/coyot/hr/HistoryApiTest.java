package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeePayRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.notification.MailService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Step 1.3: the history timeline (worked out from jobs and pay), disciplinary and performance entries, who may see
 * what, and company isolation of the new table.
 *
 * <p>Has its own application context (see {@link EmployeesApiTest}: the test helper {@code csrf()} must not leak
 * into the shared security filter).
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=history")
class HistoryApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    record Person(UUID id, Cookie session) {
    }

    /** A company's structure: ids of the entries a job needs. */
    record Org(String entity, String kochi, String pune, String care, String admin, String nurse, String permanent,
            String contract, String grade, String category) {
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
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EmployeeRepository employees;
    @Autowired
    EmployeeJobRepository jobs;
    @Autowired
    EmployeePayRepository pay;
    @Autowired
    ai.coyot.hr.employee.infrastructure.PersonRecordRepository personRecords;
    @MockitoBean
    MailService mail;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;
    Person payrollA;
    Person hrManagerA;
    Org a;
    Org b;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrA = person(companyA, false);
        payrollA = person(companyA, false);
        assign(companyA, adminA, hrA, BuiltinRole.HR_EXECUTIVE, ScopeType.COMPANY, List.of());
        assign(companyA, adminA, payrollA, BuiltinRole.PAYROLL_ADMIN, ScopeType.COMPANY, List.of());
        hrManagerA = person(companyA, false);
        assign(companyA, adminA, hrManagerA, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        a = org(adminA, "A");
        b = org(adminB, "B");
    }

    // --- the timeline ---

    @Test
    void theTimelineIsWorkedOutFromJobsAndPayNewestFirstWithTheReason() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(100), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        // A promotion (the grade appears), then a transfer, then both at once.
        job(hrA, id, jobJson(a, TODAY.minusDays(100), TODAY.minusDays(60), a.kochi, a.care, "ACTIVE", null,
                ",\"gradeId\":\"" + a.grade + "\",\"reason\":\"Annual review\"")).andExpect(status().isNoContent());
        job(hrA, id, jobJson(a, TODAY.minusDays(100), TODAY.minusDays(30), a.pune, a.admin, "ACTIVE", null,
                ",\"gradeId\":\"" + a.grade + "\",\"reason\":\"Moved to the new clinic\"")).andExpect(status().isNoContent());
        job(hrA, id, jobJson(a, TODAY.minusDays(100), TODAY.minusDays(10), a.pune, a.admin, "ON_NOTICE", null,
                ",\"gradeId\":\"" + a.grade + "\"")).andExpect(status().isNoContent());

        var body = history(hrA, id);
        assertThat(JsonPath.<List<String>>read(body, "$.lines[*].kind"))
                .containsExactly("STATUS", "TRANSFER", "PROMOTION", "JOINED", "CREATED");
        assertThat(JsonPath.<String>read(body, "$.lines[1].from")).isEqualTo("Kochi A, Care");
        assertThat(JsonPath.<String>read(body, "$.lines[1].to")).isEqualTo("Pune A, Admin");
        assertThat(JsonPath.<String>read(body, "$.lines[1].reason")).isEqualTo("Moved to the new clinic");
        assertThat(JsonPath.<String>read(body, "$.lines[2].from")).isEqualTo("Nurse");
        assertThat(JsonPath.<String>read(body, "$.lines[2].to")).isEqualTo("Nurse (G1)");
        assertThat(JsonPath.<String>read(body, "$.lines[2].reason")).isEqualTo("Annual review");
        assertThat(JsonPath.<String>read(body, "$.lines[0].from")).isEqualTo("ACTIVE");
        assertThat(JsonPath.<String>read(body, "$.lines[0].to")).isEqualTo("ON_NOTICE");
        assertThat(JsonPath.<String>read(body, "$.lines[3].date")).isEqualTo(TODAY.minusDays(100).toString());
        assertThat(JsonPath.<String>read(body, "$.lines[3].to")).isEqualTo("Nurse");
        // HR sees who entered each line.
        assertThat(JsonPath.<String>read(body, "$.lines[1].enteredBy")).isEqualTo("Test Person");
    }

    @Test
    void aChangeOfOnlyTheManagerOrTypeIsNotAPromotionOrTransfer() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        var boss = employee(hrA, "Boss", "Person");
        job(hrA, id, jobBody(a, TODAY.minusDays(50), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, id, jobJson(a, TODAY.minusDays(50), TODAY.minusDays(20), a.kochi, a.care, "ACTIVE", boss, "")).andExpect(status().isNoContent());
        var kinds = JsonPath.<List<String>>read(history(hrA, id), "$.lines[*].kind");
        assertThat(kinds).containsExactly("MANAGER", "JOINED", "CREATED");
    }

    @Test
    void aFutureChangeIsMarkedUpcoming() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(50), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, id, jobBody2(a, TODAY.minusDays(50), TODAY.plusDays(20), a.pune, a.admin)).andExpect(status().isNoContent());
        var body = history(hrA, id);
        assertThat(JsonPath.<Boolean>read(body, "$.lines[0].upcoming")).isTrue();
        assertThat(JsonPath.<Boolean>read(body, "$.lines[1].upcoming")).isFalse();
    }

    @Test
    void salaryRevisionsShowAmountsOnlyToThoseAllowedAndLookingIsLogged() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(100), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        pay(hrA, id, "1200000", TODAY.minusDays(90)).andExpect(status().isNoContent());
        send(hrA, post(API + "/" + id + "/pay"), "{\"annualCtc\":1320000,\"effectiveFrom\":\"" + TODAY.minusDays(10)
                + "\",\"reason\":\"Annual review\"}").andExpect(status().isNoContent());

        var hr = history(hrA, id);
        assertThat(JsonPath.<List<String>>read(hr, "$.lines[*].kind")).contains("PAY_REVISED", "PAY_SET");
        assertThat(hr).doesNotContain("1200000").doesNotContain("1320000");
        assertThat(JsonPath.<String>read(hr, "$.lines[0].reason")).isEqualTo("Annual review");

        var payroll = history(payrollA, id);
        assertThat(JsonPath.<String>read(payroll, "$.lines[0].from")).isEqualTo("INR 1200000.00");
        assertThat(JsonPath.<String>read(payroll, "$.lines[0].to")).isEqualTo("INR 1320000.00");

        var log = mvc.perform(get("/api/v1/audit?size=100").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary").toString()).contains("pay history of Asha Nair");
    }

    @Test
    void aPersonSeesTheirOwnTimelineWithoutNamesAndOthersWithoutThePermissionAreRefused() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(100), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        var own = person(companyA, false);
        link(companyA, id, own);
        var body = history(own, id);
        assertThat(JsonPath.<List<String>>read(body, "$.lines[*].kind")).contains("JOINED", "CREATED");
        assertThat(body).doesNotContain("Test Person");
        assertThat(JsonPath.<List<Object>>read(body, "$.lines[*].enteredBy")).containsOnlyNulls();
        assertThat(JsonPath.<List<Object>>read(body, "$.lines[*].enteredAt")).containsOnlyNulls();

        var stranger = person(companyA, false);
        mvc.perform(get(API + "/" + id + "/history").cookie(stranger.session)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + id + "/history").cookie(adminB.session)).andExpect(status().isNotFound());
    }

    // --- disciplinary and performance entries ---

    @Test
    void onlyCompanyAdminAndHrManagerReadOrKeepRecords() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        var own = person(companyA, false);
        link(companyA, id, own);
        record(hrManagerA, id, "DISCIPLINARY", "Written warning", "Late three times", null, null).andExpect(status().isCreated());
        mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Written warning")).andExpect(jsonPath("$[0].details").value("Late three times"));
        for (var denied : List.of(hrA, payrollA, own)) {
            mvc.perform(get(API + "/" + id + "/records").cookie(denied.session)).andExpect(status().isForbidden());
            record(denied, id, "DISCIPLINARY", "x", "y", null, null).andExpect(status().isForbidden());
        }
    }

    @Test
    void theDetailsAreLockedInTheDatabaseAndLookingIsLogged() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        record(adminA, id, "DISCIPLINARY", "Written warning", "Secret details here", null, null).andExpect(status().isCreated());
        var stored = asCompany(companyA, () -> new JdbcTemplate(dataSource)
                .queryForList("select details_encrypted from employee_records", String.class));
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0)).doesNotContain("Secret");
        mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session)).andExpect(status().isOk());
        var log = mvc.perform(get("/api/v1/audit?size=100").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        assertThat(log).contains("disciplinary and performance entries of Asha Nair").doesNotContain("Secret");
    }

    @Test
    void performanceEntriesHaveAPeriodAndARatingAndDisciplinaryOnesDoNot() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        record(adminA, id, "PERFORMANCE", "Yearly review", "Good year", "Apr 2025 - Mar 2026", "EXCEEDS").andExpect(status().isCreated());
        mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session))
                .andExpect(jsonPath("$[0].rating").value("EXCEEDS")).andExpect(jsonPath("$[0].reviewPeriod").value("Apr 2025 - Mar 2026"));
        record(adminA, id, "DISCIPLINARY", "Warning", "x", null, "MEETS").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("record.fields"));
        record(adminA, id, "PERFORMANCE", "Review", "x", null, "BRILLIANT").andExpect(status().isBadRequest());
    }

    @Test
    void datesTooFarAheadAndEmptyTitlesAreRefused() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        var far = send(adminA, post(API + "/" + id + "/records/DISCIPLINARY"),
                "{\"date\":\"" + TODAY.plusDays(30) + "\",\"title\":\"Warning\"}").andExpect(status().isBadRequest());
        far.andExpect(jsonPath("$.code").value("record.date"));
        send(adminA, post(API + "/" + id + "/records/DISCIPLINARY"),
                "{\"date\":\"" + TODAY + "\",\"title\":\" \"}").andExpect(status().isBadRequest());
        send(adminA, post(API + "/" + id + "/records/DISCIPLINARY"),
                "{\"date\":\"" + TODAY.plusDays(3) + "\",\"title\":\"Warning\"}").andExpect(status().isCreated());
    }

    @Test
    void anEntryIsChangedWithItsVersionAndWithdrawnNeverDeleted() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        var recordId = JsonPath.<String>read(record(adminA, id, "DISCIPLINARY", "Warning", "First", null, null)
                .andReturn().getResponse().getContentAsString(), "$.id");
        var first = mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        long version = JsonPath.<Number>read(first, "$[0].version").longValue();
        send(adminA, put(API + "/" + id + "/records/" + recordId), "{\"date\":\"" + TODAY + "\",\"title\":\"Warning\","
                + "\"details\":\"Changed\",\"version\":" + version + "}").andExpect(status().isOk());
        send(adminA, put(API + "/" + id + "/records/" + recordId), "{\"date\":\"" + TODAY + "\",\"title\":\"Warning\","
                + "\"details\":\"Stale\",\"version\":" + version + "}").andExpect(status().isConflict());

        send(adminA, post(API + "/" + id + "/records/" + recordId + "/withdraw"), "").andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session)).andExpect(jsonPath("$[0].active").value(false))
                .andExpect(jsonPath("$[0].details").value("Changed")).andExpect(jsonPath("$[0].withdrawnBy").value("Test Person"));
        var latest = mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        send(adminA, put(API + "/" + id + "/records/" + recordId), "{\"date\":\"" + TODAY + "\",\"title\":\"Warning\","
                + "\"version\":" + JsonPath.<Number>read(latest, "$[0].version").longValue() + "}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("record.withdrawn"));
    }

    @Test
    void entriesStayOnTheRecordAfterTheExit() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(50), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        record(adminA, id, "PERFORMANCE", "Review", "ok", null, "MEETS").andExpect(status().isCreated());
        job(hrA, id, jobJson(a, TODAY.minusDays(50), TODAY.minusDays(1), a.kochi, a.care, "EXITED", null, "")).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/records").cookie(adminA.session)).andExpect(jsonPath("$[0].title").value("Review"));
        assertThat(JsonPath.<List<String>>read(history(adminA, id), "$.lines[*].kind")).contains("STATUS");
    }

    @Test
    void anotherCompanyCannotReadChangeOrDeleteRecordsOrHistory() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        record(adminA, id, "DISCIPLINARY", "Warning", "x", null, null).andExpect(status().isCreated());
        var recordId = asCompany(companyA, () -> personRecords.findAll().get(0).getId());

        mvc.perform(get(API + "/" + id + "/records").cookie(adminB.session)).andExpect(status().isNotFound());
        record(adminB, id, "DISCIPLINARY", "x", "y", null, null).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + id + "/history").cookie(adminB.session)).andExpect(status().isNotFound());
        send(adminB, post(API + "/" + id + "/records/" + recordId + "/withdraw"), "").andExpect(status().isNotFound());

        asCompany(companyB, () -> {
            assertThat(personRecords.findAll()).isEmpty();
            assertThat(personRecords.findById(recordId)).isEmpty();
            return null;
        });
        var jdbc = new JdbcTemplate(dataSource);
        asCompany(companyB, () -> {
            assertThat(jdbc.queryForObject("select count(*) from employee_records where tenant_id = ?", Integer.class, companyA)).isZero();
            assertThat(jdbc.update("delete from employee_records where tenant_id = ?", companyA)).isZero();
            assertThat(jdbc.update("update employee_records set title = 'x' where tenant_id = ?", companyA)).isZero();
            return null;
        });
        assertThat(personRecords.count()).isZero(); // no company chosen: nothing is visible
        assertThat(asCompany(companyA, () -> personRecords.count())).isEqualTo(1);
    }

    // --- helpers for this test ---

    private String history(Person who, String employeeId) throws Exception {
        return mvc.perform(get(API + "/" + employeeId + "/history").cookie(who.session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private ResultActions record(Person who, String employeeId, String kind, String title, String details,
            String period, String rating) throws Exception {
        return send(who, post(API + "/" + employeeId + "/records/" + kind), "{\"date\":\"" + TODAY + "\",\"title\":\"" + title
                + "\",\"details\":\"" + details + "\"" + (period == null ? "" : ",\"reviewPeriod\":\"" + period + "\"")
                + (rating == null ? "" : ",\"rating\":\"" + rating + "\"") + "}");
    }

    // --- helpers ---

    private String employee(Person who, String first, String last) throws Exception {
        return JsonPath.read(employee(who, first, last, status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions employee(Person who, String first, String last,
            org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        return send(who, post(API), "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"1990-04-12\","
                + "\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}").andExpect(expected);
    }

    private ResultActions job(Person who, String employeeId, String body) throws Exception {
        return send(who, post(API + "/" + employeeId + "/job"), body);
    }

    private ResultActions pay(Person who, String employeeId, String amount, LocalDate from) throws Exception {
        return send(who, post(API + "/" + employeeId + "/pay"), "{\"annualCtc\":" + amount + ",\"effectiveFrom\":\"" + from + "\"}");
    }

    /** A job starting on the joining date. {@code extra} is added inside the object, e.g. {@code ,"probationMonths":6}. */
    private static String jobBody(Org o, LocalDate joining, String branch, String department, String status,
            String manager, String extra) {
        return jobJson(o, joining, joining, branch, department, status, manager, extra);
    }

    /** A change starting on its own date, for someone who joined earlier. */
    private static String jobBody2(Org o, LocalDate joining, LocalDate from, String branch, String department) {
        return jobJson(o, joining, from, branch, department, "ACTIVE", null, "");
    }

    private static String jobJson(Org o, LocalDate joining, LocalDate from, String branch, String department,
            String status, String manager, String extra) {
        return "{\"effectiveFrom\":\"" + from + "\",\"dateOfJoining\":\"" + joining + "\",\"designationId\":\"" + o.nurse
                + "\",\"departmentId\":\"" + department + "\",\"locationId\":\"" + branch + "\",\"employmentTypeId\":\"" + o.permanent
                + "\",\"employmentStatus\":\"" + status + "\"" + (manager == null ? "" : ",\"reportingManagerId\":\"" + manager + "\"")
                + extra + "}";
    }

    private List<EmployeeJob> rows(UUID company, String employeeId) {
        return asCompany(company, () -> jobs.findByEmployeeIdOrderByValidFromAsc(UUID.fromString(employeeId)));
    }

    /** Makes the person's sign-in account the account of this employee. */
    private void link(UUID company, String employeeId, Person who) {
        asCompany(company, () -> {
            var employee = employees.findById(UUID.fromString(employeeId)).orElseThrow();
            employee.setUserId(who.id());
            employee.touch(who.id(), Instant.now());
            employees.saveAndFlush(employee);
            return null;
        });
    }

    private Org org(Person admin, String tag) throws Exception {
        var entity = created(admin, ORG + "/legal-entities", """
                {"name":"%s Pvt","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4,"registrations":{"PAN":"AAAAA0000A","TAN":""}}"""
                .formatted(tag.equals("A") ? "Alpha" : tag.equals("B") ? "Beta" : "Limited"));
        var kochi = created(admin, ORG + "/branches", branch(tag.equals("A") ? "Kochi A" : "Kochi " + tag, entity));
        var pune = created(admin, ORG + "/branches", branch(tag.equals("A") ? "Pune A" : "Pune " + tag, entity));
        var care = created(admin, ORG + "/departments", "{\"name\":\"Care\"}");
        var administration = created(admin, ORG + "/departments", "{\"name\":\"Admin\"}");
        var nurse = created(admin, ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        var grade = created(admin, ORG + "/lists/grades", "{\"name\":\"G1\",\"sortOrder\":1}");
        var types = mvcGet(admin, ORG + "/lists/employment_types");
        var permanent = JsonPath.<List<String>>read(types, "$.items[?(@.name=='Permanent')].id").get(0);
        var contract = JsonPath.<List<String>>read(types, "$.items[?(@.name=='Contract')].id").get(0);
        var categories = mvcGet(admin, ORG + "/lists/employee_categories");
        var category = JsonPath.<String>read(categories, "$.items[0].id");
        return new Org(entity, kochi, pune, care, administration, nurse, permanent, contract, grade, category);
    }

    private static String branch(String name, String legalEntityId) {
        return "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + legalEntityId + "\",\"timeZone\":\"Asia/Kolkata\",\"weeklyOffs\":[]}";
    }

    private String mvcGet(Person who, String path) throws Exception {
        return mvc.perform(get(path).cookie(who.session)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String created(Person who, String path, String body) throws Exception {
        return JsonPath.read(send(who, post(path), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asCompany(UUID company, java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), () -> transaction.execute(tx -> work.get()));
    }

    private void assign(UUID company, Person by, Person who, BuiltinRole role, ScopeType scope, List<UUID> ids) {
        TenantContext.runAs(new TenantContext.Scope(by.id(), company, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(role, null, scope, ids)));
            return null;
        });
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "j" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var saved = users.save(user);
        companies.addMember(company, saved.getId(), admin, null);
        var cookie = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        return new Person(saved.getId(), cookie);
    }
}

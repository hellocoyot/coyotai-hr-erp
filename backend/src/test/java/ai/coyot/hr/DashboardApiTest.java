package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;


/**
 * Steps 1.10 and 1.11: the HR dashboard and the three new reports (new joinings, employees by department and by branch),
 * which share its rules. Known-answer numbers for a small made-up company (with the edge days of every window),
 * the viewer's reach (a role limited to one branch, no permission, another company) and the filters. Own context.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=dashboard")
class DashboardApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ME = "/api/v1/me";
    static final String ORG = "/api/v1/organization";
    static final String HR = "/api/v1/dashboard/hr";
    static final String REPORTS = "/api/v1/reports";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
    static final byte[] PDF = "%PDF-1.4\n1 0 obj << >> endobj\ntrailer << >>\n%%EOF".getBytes();

    record Person(UUID id, Cookie session) {
    }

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
    @MockitoBean
    MailService mail;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person managerA;   // HR manager
    Person puneHr;     // HR executive limited to the Pune branch
    Person asha;       // an employee (the first person below, signed in)
    String ashaId;
    String raviId;
    String meeraId;
    String oldId;
    Org a;
    Org b;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        managerA = person(companyA, false);
        puneHr = person(companyA, false);
        asha = person(companyA, false);
        assign(companyA, adminA, managerA, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        a = org(adminA, "A");
        b = org(adminB, "B");
        assign(companyA, adminA, puneHr, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(a.pune)));
        // Asha (Kochi): birthday in 10 days, work anniversary (2 years) in 5 days, active.
        ashaId = employee(managerA, "Asha", "Nair", TODAY.plusDays(10).withYear(1991));
        job(managerA, ashaId, "ACTIVE", a.kochi, TODAY.minusYears(2).plusDays(5), null, null, null);
        // Ravi (Pune): joined 10 days ago, 6 months' probation, contract ends in exactly 60 days, birthday in 31 days (too far).
        raviId = employee(managerA, "Ravi", "Menon", TODAY.plusDays(31).withYear(1991));
        job(managerA, raviId, "ACTIVE", a.pune, TODAY.minusDays(10), 6, TODAY.plusDays(60), null);
        // Meera (Kochi): on notice (45 days), birthday in exactly 30 days, joined 31 days ago (not new), contract ends in 61 days (too far).
        meeraId = employee(managerA, "Meera", "Das", TODAY.plusDays(30).withYear(1991));
        job(managerA, meeraId, "ON_NOTICE", a.kochi, TODAY.minusDays(31), null, TODAY.plusDays(61), 45);
        // An old colleague who has left: counted nowhere.
        oldId = employee(managerA, "Omar", "Khan", TODAY.plusDays(1).withYear(1991));
        job(managerA, oldId, "EXITED", a.pune, TODAY.minusDays(5), 3, TODAY.plusDays(2), 30);
        link(companyA, ashaId, asha);
    }

    @Test
    void theNumbersAreRightIncludingTheEdgeDaysOfEveryWindow() throws Exception {
        var d = mvcGet(managerA, HR);
        assertThat(JsonPath.<Integer>read(d, "$.total")).isEqualTo(3);     // Asha, Ravi, Meera; not Omar (Exited)
        assertThat(JsonPath.<Integer>read(d, "$.active")).isEqualTo(2);    // Meera is on notice
        assertThat(names(d, "newJoinings")).containsExactly("Ravi Menon");
        assertThat(names(d, "onProbation")).containsExactly("Ravi Menon");
        assertThat(JsonPath.<String>read(d, "$.onProbation.items[0].date")).isEqualTo(TODAY.minusDays(10).plusMonths(6).toString());
        assertThat(names(d, "birthdays")).containsExactly("Asha Nair", "Meera Das");   // 10 and 30 days; Ravi's is 31 days away
        assertThat(names(d, "anniversaries")).containsExactly("Asha Nair");
        assertThat(JsonPath.<Integer>read(d, "$.anniversaries.items[0].number")).isEqualTo(2);
        assertThat(JsonPath.<String>read(d, "$.anniversaries.items[0].date")).isEqualTo(TODAY.plusDays(5).toString());
        assertThat(names(d, "renewals")).containsExactly("Ravi Menon");   // 60 days counts, 61 does not
        assertThat(JsonPath.<String>read(d, "$.renewals.items[0].date")).isEqualTo(TODAY.plusDays(60).toString());
        assertThat(names(d, "onNotice")).containsExactly("Meera Das");
        assertThat(JsonPath.<Integer>read(d, "$.onNotice.items[0].number")).isEqualTo(45);
        assertThat(JsonPath.<Integer>read(d, "$.birthdays.count")).isEqualTo(2);
        // Strength: Kochi has Asha and Meera, Pune has Ravi; all work in Care.
        assertThat(JsonPath.<List<String>>read(d, "$.byBranch[*].name")).containsExactly("Kochi A", "Pune A");
        assertThat(JsonPath.<List<Integer>>read(d, "$.byBranch[*].count")).containsExactly(2, 1);
        assertThat(JsonPath.<List<String>>read(d, "$.byDepartment[*].name")).containsExactly("Care");
        assertThat(JsonPath.<List<Integer>>read(d, "$.byDepartment[*].count")).containsExactly(3);
    }

    @Test
    void pendingDocumentsAndPendingApprovalsAreCounted() throws Exception {
        assertThat(JsonPath.<Integer>read(mvcGet(managerA, HR), "$.pendingDocuments")).isZero();
        assertThat(JsonPath.<Integer>read(mvcGet(managerA, HR), "$.pendingApprovals")).isZero();
        var types = mvcGet(asha, ME + "/document-types");
        var address = JsonPath.<List<String>>read(types, "$[?(@.name=='Address proof')].id").get(0);
        mvc.perform(multipart(ME + "/documents").file(new MockMultipartFile("file", "scan.pdf", "application/pdf", PDF))
                .param("typeId", address).param("title", "Rent").cookie(asha.session()).with(csrf())).andExpect(status().isCreated());
        send(asha, post(ME + "/changes"), "{\"changes\":{\"CONTACT_NUMBER\":\"+91 90000 11111\"}}").andExpect(status().isCreated());
        var d = mvcGet(managerA, HR);
        assertThat(JsonPath.<Integer>read(d, "$.pendingDocuments")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(d, "$.pendingApprovals")).isEqualTo(1);   // waiting for the HR manager
        // The person who asked has nothing waiting for them to decide.
        mvc.perform(get(HR).cookie(asha.session())).andExpect(status().isForbidden());
    }

    @Test
    void theFilterNarrowsEveryNumberToOneBranchOrLegalCompany() throws Exception {
        var kochi = mvcGet(managerA, HR + "?branchId=" + a.kochi);
        assertThat(JsonPath.<Integer>read(kochi, "$.total")).isEqualTo(2);
        assertThat(names(kochi, "birthdays")).containsExactly("Asha Nair", "Meera Das");
        assertThat(names(kochi, "newJoinings")).isEmpty();
        var pune = mvcGet(managerA, HR + "?branchId=" + a.pune + "&legalEntityId=" + a.entity);
        assertThat(JsonPath.<Integer>read(pune, "$.total")).isEqualTo(1);
        assertThat(names(pune, "renewals")).containsExactly("Ravi Menon");
        // A legal company from another company matches nobody.
        assertThat(JsonPath.<Integer>read(mvcGet(managerA, HR + "?legalEntityId=" + b.entity), "$.total")).isZero();
    }

    @Test
    void aRoleLimitedToOneBranchSeesOnlyThatBranchAndAnotherCompanySeesNothingOfThisOne() throws Exception {
        var pune = mvcGet(puneHr, HR);
        assertThat(JsonPath.<Integer>read(pune, "$.total")).isEqualTo(1);   // Ravi only
        assertThat(names(pune, "birthdays")).isEmpty();
        assertThat(names(pune, "newJoinings")).containsExactly("Ravi Menon");
        assertThat(JsonPath.<List<String>>read(pune, "$.byBranch[*].name")).containsExactly("Pune A");
        // Without the permission there is no dashboard.
        mvc.perform(get(HR).cookie(asha.session())).andExpect(status().isForbidden());
        // Another company's admin sees an empty company, never these people.
        var other = mvcGet(adminB, HR);
        assertThat(JsonPath.<Integer>read(other, "$.total")).isZero();
        assertThat(names(other, "onNotice")).isEmpty();
        assertThat(JsonPath.<List<String>>read(other, "$.byBranch")).isEmpty();
    }

    // ----- reports, part 1 (step 1.11) -----

    @Test
    void theNewJoiningReportShowsTheLastThirtyDaysUnlessDatesAreChosen() throws Exception {
        // No dates: the last 30 days, newest first, people who have left included (no status chosen).
        var def = mvcGet(managerA, REPORTS + "/new-joinings/run");
        assertThat(JsonPath.<List<String>>read(def, "$.rows[*][1]")).containsExactly("Omar Khan", "Ravi Menon");
        assertThat(JsonPath.<List<String>>read(def, "$.rows[*][7]")).containsExactly("Exited", "Active");
        // Chosen dates (both ends count): 31 days ago up to 10 days ago.
        var range = mvcGet(managerA, REPORTS + "/new-joinings/run?f.from=" + TODAY.minusDays(31) + "&f.to=" + TODAY.minusDays(10));
        assertThat(JsonPath.<List<String>>read(range, "$.rows[*][1]")).containsExactly("Ravi Menon", "Meera Das");
        var edge = mvcGet(managerA, REPORTS + "/new-joinings/run?f.from=" + TODAY.minusDays(30) + "&f.to=" + TODAY.minusDays(11));
        assertThat(JsonPath.<List<String>>read(edge, "$.rows[*][1]")).isEmpty();
        // Only a start date: everything from then on.
        var open = mvcGet(managerA, REPORTS + "/new-joinings/run?f.from=" + TODAY.minusDays(40));
        assertThat(JsonPath.<List<String>>read(open, "$.rows[*][1]")).containsExactly("Omar Khan", "Ravi Menon", "Meera Das");
        // Filters: status and branch.
        var active = mvcGet(managerA, REPORTS + "/new-joinings/run?f.status=ACTIVE");
        assertThat(JsonPath.<List<String>>read(active, "$.rows[*][1]")).containsExactly("Ravi Menon");
        var kochi = mvcGet(managerA, REPORTS + "/new-joinings/run?f.from=" + TODAY.minusDays(40) + "&f.branch=" + a.kochi);
        assertThat(JsonPath.<List<String>>read(kochi, "$.rows[*][1]")).containsExactly("Meera Das");
        // The probation end is an optional column.
        var cols = mvcGet(managerA, REPORTS + "/new-joinings/run?columns=name,probationEnds&f.status=ACTIVE");
        assertThat(JsonPath.<String>read(cols, "$.rows[0][1]")).isEqualTo(TODAY.minusDays(10).plusMonths(6).toString());
        mvc.perform(get(REPORTS + "/new-joinings/run?f.from=not-a-date").cookie(managerA.session())).andExpect(status().isBadRequest());
    }

    @Test
    void theDepartmentAndBranchReportsCountLikeTheDashboardAndEndWithATotalLine() throws Exception {
        var branches = mvcGet(managerA, REPORTS + "/branch-wise/run");
        assertThat(JsonPath.<List<String>>read(branches, "$.rows[*][0]")).containsExactly("Kochi A", "Pune A");
        // Columns: name, total, active, on notice, exited, share.
        assertThat(JsonPath.<List<Object>>read(branches, "$.rows[0]")).containsExactly("Kochi A", 2, 1, 1, 0, 66.7);
        assertThat(JsonPath.<List<Object>>read(branches, "$.rows[1]")).containsExactly("Pune A", 1, 1, 0, 1, 33.3);
        assertThat(JsonPath.<List<Object>>read(branches, "$.totalRow")).containsExactly("Total", 3, 2, 1, 1, 100.0);
        // The same counts as the dashboard's bars.
        assertThat(JsonPath.<List<Integer>>read(mvcGet(managerA, HR), "$.byBranch[*].count")).containsExactly(2, 1);
        var departments = mvcGet(managerA, REPORTS + "/department-wise/run");
        assertThat(JsonPath.<List<Object>>read(departments, "$.rows[0]")).containsExactly("Care", 3, 2, 1, 1, 100.0);
        assertThat(JsonPath.<List<Object>>read(departments, "$.totalRow")).containsExactly("Total", 3, 2, 1, 1, 100.0);
        // Filters; with nobody left the lines go and the total is zero.
        var onePlace = mvcGet(managerA, REPORTS + "/branch-wise/run?f.department=" + a.care + "&f.legalEntity=" + a.entity);
        assertThat(JsonPath.<List<String>>read(onePlace, "$.rows[*][0]")).containsExactly("Kochi A", "Pune A");
        var none = mvcGet(managerA, REPORTS + "/branch-wise/run?f.department=" + a.admin);
        assertThat(JsonPath.<List<String>>read(none, "$.rows[*][0]")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(none, "$.totalRow").subList(0, 5)).containsExactly("Total", 0, 0, 0, 0);
        // Another company's legal entity is not one of the choices.
        mvc.perform(get(REPORTS + "/branch-wise/run?f.legalEntity=" + b.entity).cookie(managerA.session())).andExpect(status().isBadRequest());
    }

    @Test
    void theTotalLineIsInTheFileAndTheExportIsAudited() throws Exception {
        var csv = mvc.perform(get(REPORTS + "/branch-wise/export?format=csv").cookie(managerA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var lines = csv.strip().split("\\R");
        assertThat(lines).hasSize(4);   // heading, Kochi, Pune, Total
        assertThat(lines[0]).contains("Branch").contains("Total employees");
        assertThat(lines[3]).startsWith("Total,3,2,1,1,100.0");
        var audited = asCompany(companyA, () -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where summary like 'Exported report “Employees by branch”%'", Integer.class));
        assertThat(audited).isEqualTo(1);
    }

    @Test
    void theReportsFollowTheViewersReachAndStayInsideTheCompany() throws Exception {
        // A role limited to Pune sees only Pune's line, and only Pune's joiners.
        var pune = mvcGet(puneHr, REPORTS + "/branch-wise/run");
        assertThat(JsonPath.<List<String>>read(pune, "$.rows[*][0]")).containsExactly("Pune A");
        assertThat(JsonPath.<List<Object>>read(pune, "$.totalRow")).containsExactly("Total", 1, 1, 0, 1, 100.0);
        assertThat(JsonPath.<List<String>>read(mvcGet(puneHr, REPORTS + "/new-joinings/run"), "$.rows[*][1]")).containsExactly("Omar Khan", "Ravi Menon");
        // No permission: not in the list, and refused.
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, REPORTS), "$[*].code")).doesNotContain("new-joinings", "branch-wise", "department-wise");
        mvc.perform(get(REPORTS + "/department-wise/run").cookie(asha.session())).andExpect(status().isForbidden());
        assertThat(JsonPath.<List<String>>read(mvcGet(managerA, REPORTS), "$[*].code")).contains("new-joinings", "branch-wise", "department-wise");
        // Another company sees none of these people.
        var other = mvcGet(adminB, REPORTS + "/department-wise/run");
        assertThat(JsonPath.<List<String>>read(other, "$.rows[*][0]")).isEmpty();
        assertThat(JsonPath.<List<String>>read(mvcGet(adminB, REPORTS + "/new-joinings/run?f.from=" + TODAY.minusDays(400)), "$.rows[*][1]")).isEmpty();
    }

    // ----- helpers -----

    private static List<String> names(String dashboard, String widget) {
        return JsonPath.read(dashboard, "$." + widget + ".items[*].name");
    }

    private String employee(Person who, String first, String last, LocalDate born) throws Exception {
        return JsonPath.read(send(who, post(API), "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"" + born
                + "\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void job(Person who, String employeeId, String status, String branch, LocalDate joined, Integer probationMonths,
            LocalDate contractEnd, Integer noticeDays) throws Exception {
        send(who, post(API + "/" + employeeId + "/job"), "{\"effectiveFrom\":\"" + joined + "\",\"dateOfJoining\":\"" + joined
                + "\",\"designationId\":\"" + a.nurse + "\",\"departmentId\":\"" + a.care + "\",\"locationId\":\"" + branch
                + "\",\"employmentTypeId\":\"" + a.permanent + "\",\"employmentStatus\":\"" + status + "\""
                + (probationMonths == null ? "" : ",\"probationMonths\":" + probationMonths)
                + (contractEnd == null ? "" : ",\"contractEndDate\":\"" + contractEnd + "\"")
                + (noticeDays == null ? "" : ",\"noticePeriodDays\":" + noticeDays) + "}").andExpect(status().isNoContent());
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

package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.notification.MailService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Step 1.12: an employee's sign-in (Access tab and bulk invitation), who may use it, and company isolation.
 *
 * <p>Own application context, like {@link EmployeesApiTest}, because of the {@code csrf()} test helper.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=signin")
class SignInAccessApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";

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
    @MockitoBean
    MailService mail;

    final String tag = UUID.randomUUID().toString().substring(0, 8);
    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrA = person(companyA, false);
        // The ready-made HR executive: may see and add employees, may not manage who can sign in.
        TenantContext.runAs(new TenantContext.Scope(adminA.id(), companyA, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(hrA.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(BuiltinRole.HR_EXECUTIVE, null, ScopeType.COMPANY, List.of())));
            return null;
        });
    }

    // --- the tab ---

    @Test
    void anInvitationLinksTheAccountToTheEmployeeAndTheTabShowsWhereTheyStand() throws Exception {
        var id = createEmployee(adminA, "Asha", addr("asha@alpha.test"), null);
        view(adminA, id).andExpect(jsonPath("$.state").value("NONE")).andExpect(jsonPath("$.inviteEmail").value(addr("asha@alpha.test")))
                .andExpect(jsonPath("$.canManage").value(true)).andExpect(jsonPath("$.canRoles").value(true))
                .andExpect(jsonPath("$.existingAccountEmail").doesNotExist());

        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SENT"));
        view(adminA, id).andExpect(jsonPath("$.state").value("INVITED")).andExpect(jsonPath("$.accountEmail").value(addr("asha@alpha.test")))
                .andExpect(jsonPath("$.membershipId").exists());
        mvc.perform(get(API + "/" + id).cookie(adminA.session())).andExpect(jsonPath("$.hasLogin").value(true));
        // A second invitation is refused; the first is still waiting.
        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("access.already"));
        // The invitation can be sent again while no password is set.
        send(adminA, post(API + "/" + id + "/sign-in/resend"), "").andExpect(status().isNoContent());
        // The invitation goes to the personal email when there is no work email.
        var personal = createEmployee(adminA, "Ravi", null, addr("ravi@home.test"));
        view(adminA, personal).andExpect(jsonPath("$.inviteEmail").value(addr("ravi@home.test")));
        send(adminA, post(API + "/" + personal + "/sign-in/invite"), "{}").andExpect(jsonPath("$.result").value("SENT"));
    }

    @Test
    void aPersonWithNoEmailCannotBeInvited() throws Exception {
        var id = createEmployee(adminA, "Noor", null, null);
        view(adminA, id).andExpect(jsonPath("$.inviteEmail").doesNotExist());
        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.invite-needs-email"));
    }

    @Test
    void anExistingAccountIsLinkedOnlyAfterHrConfirms() throws Exception {
        var staff = person(companyA, false);
        var id = createEmployee(adminA, "Mina", staff.email(), null);
        view(adminA, id).andExpect(jsonPath("$.existingAccountEmail").value(staff.email()));
        // Without confirmation nothing is changed.
        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CONFIRM_NEEDED")).andExpect(jsonPath("$.accountEmail").value(staff.email()));
        view(adminA, id).andExpect(jsonPath("$.state").value("NONE"));
        mvc.perform(get(API + "/me").cookie(staff.session())).andExpect(status().isNotFound());
        // With confirmation the account becomes this person's own.
        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{\"confirmLink\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("LINKED"));
        view(adminA, id).andExpect(jsonPath("$.state").value("ACTIVE"));
        mvc.perform(get(API + "/me").cookie(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Mina Test"));
        // Resending only makes sense while no password is set.
        send(adminA, post(API + "/" + id + "/sign-in/resend"), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("access.not-invited"));
    }

    @Test
    void anAccountThatBelongsToAnotherEmployeeIsNeverLinkedTwice() throws Exception {
        var staff = person(companyA, false);
        var first = createEmployee(adminA, "First", staff.email(), null);
        send(adminA, post(API + "/" + first + "/sign-in/invite"), "{\"confirmLink\":true}").andExpect(jsonPath("$.result").value("LINKED"));
        // A second person typed with the same work email is refused by the existing one-email rule.
        var second = createEmployee(adminA, "Second", null, staff.email());
        send(adminA, post(API + "/" + second + "/sign-in/invite"), "{\"confirmLink\":true}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("employee.user-linked"));
        view(adminA, second).andExpect(jsonPath("$.state").value("NONE"));
    }

    @Test
    void removingAccessKeepsTheRecordAndInvitingAgainRestoresTheSamePerson() throws Exception {
        var staff = person(companyA, false);
        var id = createEmployee(adminA, "Dev", staff.email(), null);
        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{\"confirmLink\":true}").andExpect(status().isOk());
        send(adminA, post(API + "/" + id + "/sign-in/remove"), "").andExpect(status().isNoContent());
        view(adminA, id).andExpect(jsonPath("$.state").value("REMOVED")).andExpect(jsonPath("$.membershipId").doesNotExist());
        mvc.perform(get(API + "/" + id).cookie(adminA.session())).andExpect(jsonPath("$.name").value("Dev Test"));
        send(adminA, post(API + "/" + id + "/sign-in/remove"), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("access.none"));
        send(adminA, post(API + "/" + id + "/sign-in/invite"), "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("RESTORED"));
        view(adminA, id).andExpect(jsonPath("$.state").value("ACTIVE"));
    }

    @Test
    void theListShowsAndFiltersBySignIn() throws Exception {
        var none = createEmployee(adminA, "Alpha", addr("a@alpha.test"), null);
        var invited = createEmployee(adminA, "Bravo", addr("b@alpha.test"), null);
        var staff = person(companyA, false);
        var active = createEmployee(adminA, "Charlie", staff.email(), null);
        var removed = createEmployee(adminA, "Delta", null, addr("d@home.test"));
        send(adminA, post(API + "/" + invited + "/sign-in/invite"), "{}");
        send(adminA, post(API + "/" + active + "/sign-in/invite"), "{\"confirmLink\":true}");
        send(adminA, post(API + "/" + removed + "/sign-in/invite"), "{}");
        send(adminA, post(API + "/" + removed + "/sign-in/remove"), "");
        for (var state : List.of("NONE", "INVITED", "ACTIVE", "REMOVED")) {
            var expected = switch (state) {
                case "NONE" -> none;
                case "INVITED" -> invited;
                case "ACTIVE" -> active;
                default -> removed;
            };
            mvc.perform(get(API + "?signIn=" + state).cookie(adminA.session())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(expected))
                    .andExpect(jsonPath("$.items[0].signIn").value(state));
        }
        mvc.perform(get(API).cookie(adminA.session())).andExpect(jsonPath("$.total").value(4));
    }

    // --- bulk ---

    @Test
    void bulkInvitationSendsSkipsAndExplainsEachPerson() throws Exception {
        var fresh = createEmployee(adminA, "Fresh", addr("fresh@alpha.test"), null);
        var noEmail = createEmployee(adminA, "Noemail", null, null);
        var staff = person(companyA, false);
        var hasAccount = createEmployee(adminA, "Hasaccount", staff.email(), null);
        var already = createEmployee(adminA, "Already", addr("already@alpha.test"), null);
        send(adminA, post(API + "/" + already + "/sign-in/invite"), "{}");
        var other = createEmployee(adminB, "Other", addr("other@beta.test"), null);

        var ids = "[\"" + String.join("\",\"", fresh, noEmail, hasAccount, already, other) + "\"]";
        var result = send(adminA, post(API + "/sign-in/bulk-invite"), "{\"ids\":" + ids + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(1)).andExpect(jsonPath("$.skipped").value(4)).andExpect(jsonPath("$.failed").value(0))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(result, "$.rows[?(@.employeeId=='" + noEmail + "')].reason")).containsExactly("no-email");
        assertThat(JsonPath.<List<String>>read(result, "$.rows[?(@.employeeId=='" + hasAccount + "')].reason")).containsExactly("email-has-account");
        assertThat(JsonPath.<List<String>>read(result, "$.rows[?(@.employeeId=='" + already + "')].reason")).containsExactly("already-invited");
        // Another company's person is simply not found, and nothing was sent to them.
        assertThat(JsonPath.<List<String>>read(result, "$.rows[?(@.employeeId=='" + other + "')].reason")).containsExactly("not-found");
        view(adminA, fresh).andExpect(jsonPath("$.state").value("INVITED"));
        mvc.perform(get(API + "/" + other + "/sign-in").cookie(adminB.session())).andExpect(jsonPath("$.state").value("NONE"));
        // The account that already existed was not linked.
        view(adminA, hasAccount).andExpect(jsonPath("$.state").value("NONE"));
    }

    @Test
    void bulkInvitationCanFollowTheListFilters() throws Exception {
        createEmployee(adminA, "One", addr("one@alpha.test"), null);
        createEmployee(adminA, "Two", addr("two@alpha.test"), null);
        send(adminA, post(API + "/sign-in/bulk-invite"), "{\"signIn\":\"NONE\"}").andExpect(jsonPath("$.sent").value(2))
                .andExpect(jsonPath("$.moreMatched").value(false));
        // Everyone now has an invitation, so the same filter finds nobody.
        send(adminA, post(API + "/sign-in/bulk-invite"), "{\"signIn\":\"NONE\"}").andExpect(jsonPath("$.sent").value(0))
                .andExpect(jsonPath("$.rows.length()").value(0));
    }

    @Test
    void bulkInvitationHasALimit() throws Exception {
        var ids = new StringBuilder("[");
        for (var i = 0; i <= 200; i++) {
            ids.append(i == 0 ? "" : ",").append("\"").append(UUID.randomUUID()).append("\"");
        }
        ids.append("]");
        send(adminA, post(API + "/sign-in/bulk-invite"), "{\"ids\":" + ids + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("access.too-many"));
    }

    // --- who may use it, and other companies ---

    @Test
    void onlyThoseWhoMayManageMembersCanUseTheTabAndTheBulkInvitation() throws Exception {
        var id = createEmployee(adminA, "Asha", addr("asha@alpha.test"), null);
        // An HR executive may see employees but may not manage who can sign in.
        mvc.perform(get(API + "/" + id + "/sign-in").cookie(hrA.session())).andExpect(status().isForbidden());
        send(hrA, post(API + "/" + id + "/sign-in/invite"), "{}").andExpect(status().isForbidden());
        send(hrA, post(API + "/" + id + "/sign-in/resend"), "").andExpect(status().isForbidden());
        send(hrA, post(API + "/" + id + "/sign-in/remove"), "").andExpect(status().isForbidden());
        send(hrA, post(API + "/sign-in/bulk-invite"), "{\"signIn\":\"NONE\"}").andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + id + "/sign-in")).andExpect(status().isUnauthorized());
        view(adminA, id).andExpect(jsonPath("$.state").value("NONE"));
    }

    @Test
    void anotherCompanyCannotSeeInviteOrRemove() throws Exception {
        var id = createEmployee(adminA, "Asha", addr("asha@alpha.test"), null);
        mvc.perform(get(API + "/" + id + "/sign-in").cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, post(API + "/" + id + "/sign-in/invite"), "{\"confirmLink\":true}").andExpect(status().isNotFound());
        send(adminB, post(API + "/" + id + "/sign-in/resend"), "").andExpect(status().isNotFound());
        send(adminB, post(API + "/" + id + "/sign-in/remove"), "").andExpect(status().isNotFound());
        view(adminA, id).andExpect(jsonPath("$.state").value("NONE"));
    }

    @Test
    void everyStepIsWrittenToTheAuditLog() throws Exception {
        var staff = person(companyA, false);
        var invited = createEmployee(adminA, "Asha", addr("asha@alpha.test"), null);
        var linked = createEmployee(adminA, "Mina", staff.email(), null);
        send(adminA, post(API + "/" + invited + "/sign-in/invite"), "{}").andExpect(status().isOk());
        send(adminA, post(API + "/" + invited + "/sign-in/resend"), "").andExpect(status().isNoContent());
        send(adminA, post(API + "/" + linked + "/sign-in/invite"), "{\"confirmLink\":true}").andExpect(status().isOk());
        send(adminA, post(API + "/" + linked + "/sign-in/remove"), "").andExpect(status().isNoContent());
        send(adminA, post(API + "/" + linked + "/sign-in/invite"), "{}").andExpect(status().isOk());
        var log = mvc.perform(get("/api/v1/audit?size=100").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        assertThat(log).contains("Sign-in invitation sent to " + addr("asha@alpha.test"), "Sign-in invitation sent again",
                "Linked to the existing sign-in " + staff.email(), "Sign-in access removed", "Sign-in access given back");
    }

    // --- helpers ---

    /** Accounts are global and the test database is shared, so every run gets its own addresses. */
    private String addr(String address) {
        return address.replace("@", "-" + tag + "@");
    }

    private ResultActions view(Person who, String id) throws Exception {
        return mvc.perform(get(API + "/" + id + "/sign-in").cookie(who.session())).andExpect(status().isOk());
    }

    private String createEmployee(Person who, String first, String workEmail, String personalEmail) throws Exception {
        var body = "{\"firstName\":\"" + first + "\",\"lastName\":\"Test\",\"dateOfBirth\":\"1990-04-12\",\"gender\":\"FEMALE\","
                + "\"contactNumber\":\"+91 98765 43210\",\"workEmail\":" + (workEmail == null ? "null" : "\"" + workEmail + "\"")
                + ",\"personalEmail\":" + (personalEmail == null ? "null" : "\"" + personalEmail + "\"") + "}";
        return JsonPath.read(send(who, post(API), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "e" + UUID.randomUUID() + "@example.test";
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

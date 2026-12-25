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
 * Step 1.8: employee self-service. Each person sees only their own profile, letters and documents; asks HR to change
 * some details; reads the policies meant for them; and another company sees none of it. Own application context.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=selfservice")
class SelfServiceApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ME = "/api/v1/me";
    static final String ORG = "/api/v1/organization";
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
    Person managerA;   // HR manager: approves changes, verifies documents, makes letters, sets up policies
    Person asha;       // an employee in Kochi
    Person ravi;       // an employee in Pune
    Person outsiderB;  // an employee of the other company
    String ashaId;
    String raviId;
    Org a;
    Org b;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        managerA = person(companyA, false);
        asha = person(companyA, false);
        ravi = person(companyA, false);
        outsiderB = person(companyB, false);
        assign(companyA, adminA, managerA, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        a = org(adminA, "A");
        b = org(adminB, "B");
        ashaId = employee(managerA, "Asha", "Nair");
        raviId = employee(managerA, "Ravi", "Menon");
        job(managerA, ashaId, "ACTIVE", a.kochi);
        job(managerA, raviId, "ACTIVE", a.pune);
        link(companyA, ashaId, asha);
        link(companyA, raviId, ravi);
    }

    // ----- my details -----

    @Test
    void anEmployeeSeesOnlyTheirOwnRecordAndSummary() throws Exception {
        var mine = mvcGet(asha, API + "/me");
        assertThat(JsonPath.<String>read(mine, "$.firstName")).isEqualTo("Asha");
        assertThat(JsonPath.<String>read(mvcGet(ravi, API + "/me"), "$.firstName")).isEqualTo("Ravi");
        var summary = mvcGet(asha, ME + "/summary");
        assertThat(JsonPath.<String>read(summary, "$.employeeId")).isEqualTo(ashaId);
        assertThat(JsonPath.<Integer>read(summary, "$.openRequests")).isZero();
        // Someone with no employee record has no self-service record.
        mvc.perform(get(ME + "/summary").cookie(adminA.session())).andExpect(status().isNotFound());
    }

    @Test
    void aChangeIsSentToHrAndAppliedOnlyWhenApproved() throws Exception {
        var options = mvcGet(asha, ME + "/change-options");
        assertThat(JsonPath.<List<String>>read(options, "$.fields[*].field")).containsExactly("CONTACT_NUMBER",
                "PERSONAL_EMAIL", "RESIDENTIAL_ADDRESS", "PERMANENT_ADDRESS", "EMERGENCY_CONTACT_NAME",
                "EMERGENCY_CONTACT_RELATIONSHIP", "EMERGENCY_CONTACT_PHONE", "MARITAL_STATUS", "BLOOD_GROUP");
        var id = created(asha, ME + "/changes", "{\"changes\":{\"CONTACT_NUMBER\":\"+91 90000 11111\",\"BLOOD_GROUP\":\"O+\"}}");
        // Nothing changes yet.
        assertThat(JsonPath.<String>read(mvcGet(asha, API + "/me"), "$.contactNumber")).isEqualTo("+91 98765 43210");
        // The approver sees the old and the new value.
        var detail = mvcGet(managerA, "/api/v1/approvals/" + id);
        assertThat(JsonPath.<String>read(detail, "$.request.summary")).contains("Phone number: +91 98765 43210 → +91 90000 11111");
        assertThat(JsonPath.<String>read(detail, "$.payload['Blood group']")).isEqualTo("O+");
        // A second request waits for the first.
        send(asha, post(ME + "/changes"), "{\"changes\":{\"PERSONAL_EMAIL\":\"asha@example.test\"}}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("selfservice.change-open"));
        assertThat(JsonPath.<String>read(mvcGet(asha, ME + "/change-options"), "$.openRequestId")).isEqualTo(id);
        send(managerA, post("/api/v1/approvals/" + id + "/approve"), "{}").andExpect(status().isNoContent());
        var now = mvcGet(asha, API + "/me");
        assertThat(JsonPath.<String>read(now, "$.contactNumber")).isEqualTo("+91 90000 11111");
        assertThat(JsonPath.<String>read(now, "$.bloodGroup")).isEqualTo("O+");
        assertThat(JsonPath.<String>read(now, "$.firstName")).isEqualTo("Asha");
        assertThat(JsonPath.<Object>read(mvcGet(asha, ME + "/change-options"), "$.openRequestId")).isNull();
    }

    @Test
    void aRejectedOrCancelledChangeChangesNothing() throws Exception {
        var rejected = created(asha, ME + "/changes", "{\"changes\":{\"CONTACT_NUMBER\":\"+91 90000 22222\"}}");
        send(managerA, post("/api/v1/approvals/" + rejected + "/reject"), "{\"note\":\"Please check the number\"}")
                .andExpect(status().isNoContent());
        var cancelled = created(asha, ME + "/changes", "{\"changes\":{\"CONTACT_NUMBER\":\"+91 90000 33333\"}}");
        send(asha, post("/api/v1/approvals/" + cancelled + "/cancel"), "{}").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(mvcGet(asha, API + "/me"), "$.contactNumber")).isEqualTo("+91 98765 43210");
    }

    @Test
    void wrongOrUnchangedValuesAndOtherFieldsAreRefused() throws Exception {
        send(asha, post(ME + "/changes"), "{\"changes\":{\"CONTACT_NUMBER\":\"abc\"}}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.contact-number"));
        send(asha, post(ME + "/changes"), "{\"changes\":{\"CONTACT_NUMBER\":\"+91 98765 43210\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("selfservice.no-change"));
        send(asha, post(ME + "/changes"), "{\"changes\":{}}").andExpect(status().isBadRequest());
        // The name, birth date and pay are not on the list: the field is simply not understood.
        send(asha, post(ME + "/changes"), "{\"changes\":{\"FIRST_NAME\":\"Other\"}}").andExpect(status().isBadRequest());
        send(asha, post(ME + "/changes"), "{\"changes\":{\"MARITAL_STATUS\":\"MARRIED\",\"BLOOD_GROUP\":\"Z+\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("employee.blood-group"));
    }

    @Test
    void anEmployeeChangesTheirOwnPhotoWithoutApprovalAndNotSomeoneElses() throws Exception {
        var png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R', 0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0};
        mvc.perform(multipart(ME + "/photo").file(new MockMultipartFile("file", "me.png", "image/png", png))
                .cookie(asha.session()).with(csrf())).andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(mvcGet(asha, API + "/me"), "$.photoFileId")).isNotNull();
        assertThat(JsonPath.<Object>read(mvcGet(ravi, API + "/me"), "$.photoFileId")).isNull();
        mvc.perform(delete(ME + "/photo").cookie(asha.session()).with(csrf())).andExpect(status().isNoContent());
        assertThat(JsonPath.<Object>read(mvcGet(asha, API + "/me"), "$.photoFileId")).isNull();
    }

    @Test
    void anEmployeeReadsTheirOwnIdNumbersAndBankAccountsAndTheKindsOfIdButNotSomeoneElses() throws Exception {
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, API + "/identifier-types?country=IN"), "$[*].code")).contains("PAN");
        // With no country: the kinds of the countries the company works in, for someone who may not see those companies.
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, API + "/identifier-types"), "$[*].countryCode")).isNotEmpty().containsOnly("IN");
        send(managerA, put(API + "/" + ashaId + "/identifiers/IN/PAN"), "{\"value\":\"ABCDE1234F\"}").andExpect(status().isOk());
        assertThat(JsonPath.<String>read(mvcGet(asha, API + "/" + ashaId + "/identifiers"), "$[0].value")).isEqualTo("ABCDE1234F");
        mvc.perform(get(API + "/" + ashaId + "/identifiers").cookie(ravi.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + ashaId + "/bank-accounts").cookie(ravi.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + ashaId + "/job").cookie(ravi.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + ashaId + "/documents").cookie(ravi.session())).andExpect(status().isForbidden());
    }

    // ----- my documents -----

    @Test
    void aDocumentUploadedByTheEmployeeWaitsForHrAndHrsDecisionIsToldToThem() throws Exception {
        var types = mvcGet(asha, ME + "/document-types");
        assertThat(JsonPath.<List<String>>read(types, "$[*].name")).contains("Address proof").doesNotContain("Warning letters");
        var address = JsonPath.<List<String>>read(types, "$[?(@.name=='Address proof')].id").get(0);
        var id = JsonPath.<String>read(upload(asha, address, "Rent agreement").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        var mine = mvcGet(asha, ME + "/documents");
        assertThat(JsonPath.<List<String>>read(mine, "$.documents[?(@.id=='" + id + "')].status")).containsExactly("PENDING");
        // HR sees it on the person's file and rejects it with a reason; the person is told.
        send(managerA, post(API + "/" + ashaId + "/documents/" + id + "/reject"), "{\"reason\":\"Page is cut off\"}")
                .andExpect(status().isNoContent());
        assertThat(told("document.rejected.employee")).isEqualTo(1);
        // The file comes back exactly, to its owner only.
        var file = mvc.perform(get(ME + "/documents/" + id + "/file").cookie(asha.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(file).isEqualTo(PDF);
        mvc.perform(get(ME + "/documents/" + id + "/file").cookie(ravi.session())).andExpect(status().isNotFound());
        var second = JsonPath.<String>read(upload(asha, address, "New scan").andReturn().getResponse().getContentAsString(), "$.id");
        send(managerA, post(API + "/" + ashaId + "/documents/" + second + "/verify"), "{}").andExpect(status().isNoContent());
        assertThat(told("document.verified.employee")).isEqualTo(1);
    }

    @Test
    void confidentialKindsCannotBeUploadedOrSeenByTheEmployee() throws Exception {
        var all = JsonPath.<List<String>>read(mvcGet(adminA, "/api/v1/document-types"), "$[?(@.name=='Warning letters')].id");
        upload(asha, all.get(0), "Sneaky").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("document.type"));
        // HR puts a confidential document on Asha's file: she does not see it.
        mvc.perform(multipart(API + "/" + ashaId + "/documents").file(new MockMultipartFile("file", "w.pdf", "application/pdf", PDF))
                .param("typeId", all.get(0)).cookie(managerA.session()).with(csrf())).andExpect(status().isCreated());
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, ME + "/documents"), "$.documents[*].typeName")).doesNotContain("Warning letters");
    }

    @Test
    void aFileCanBeTakenBackOnlyByItsOwnerWhileItIsWaiting() throws Exception {
        var address = JsonPath.<List<String>>read(mvcGet(asha, ME + "/document-types"), "$[?(@.name=='Address proof')].id").get(0);
        var id = JsonPath.<String>read(upload(asha, address, "Rent").andReturn().getResponse().getContentAsString(), "$.id");
        send(ravi, post(ME + "/documents/" + id + "/withdraw"), "{}").andExpect(status().isNotFound());
        send(asha, post(ME + "/documents/" + id + "/withdraw"), "{}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, ME + "/documents"), "$.documents[*].id")).doesNotContain(id);
        var again = JsonPath.<String>read(upload(asha, address, "Bill").andReturn().getResponse().getContentAsString(), "$.id");
        send(managerA, post(API + "/" + ashaId + "/documents/" + again + "/verify"), "{}").andExpect(status().isNoContent());
        send(asha, post(ME + "/documents/" + again + "/withdraw"), "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document.cannot-withdraw"));
    }

    // ----- my letters -----

    @Test
    void anEmployeeDownloadsOnlyTheLettersMadeForThem() throws Exception {
        var made = send(managerA, post(API + "/" + ashaId + "/letters"), "{\"kind\":\"APPOINTMENT\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var letter = JsonPath.<String>read(made, "$.id");
        send(managerA, post(API + "/" + raviId + "/letters"), "{\"kind\":\"NOC\",\"extras\":{\"purpose\":\"a visa\"}}").andExpect(status().isOk());
        var list = mvcGet(asha, ME + "/letters");
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].kind")).containsExactly("APPOINTMENT");
        var pdf = mvc.perform(get(ME + "/letters/" + letter + "/file").cookie(asha.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 4)).isEqualTo("%PDF");
        mvc.perform(get(ME + "/letters/" + letter + "/file").cookie(ravi.session())).andExpect(status().isNotFound());
        mvc.perform(get(ME + "/letters/" + letter + "/file").cookie(outsiderB.session())).andExpect(status().isNotFound());
        assertThat(JsonPath.<Integer>read(mvcGet(asha, ME + "/summary"), "$.recentLetters.length()")).isEqualTo(1);
        // The ordinary letter lists stay with HR.
        mvc.perform(get("/api/v1/letters").cookie(asha.session())).andExpect(status().isForbidden());
    }

    // ----- policies -----

    @Test
    void policiesReachOnlyThePeopleTheyAreMeantFor() throws Exception {
        var everyone = policy(managerA, "Code of conduct", "COMPANY", null);
        var kochiOnly = policy(managerA, "Kochi parking", "BRANCH", a.kochi);
        var puneOnly = policy(managerA, "Pune canteen", "BRANCH", a.pune);
        var careOnly = policy(managerA, "Care protocol", "DEPARTMENT", a.care);
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/policies/mine"), "$[*].title"))
                .containsExactly("Care protocol", "Code of conduct", "Kochi parking");
        assertThat(JsonPath.<List<String>>read(mvcGet(ravi, "/api/v1/policies/mine"), "$[*].title"))
                .containsExactly("Care protocol", "Code of conduct", "Pune canteen");
        mvc.perform(get("/api/v1/policies/" + kochiOnly + "/file").cookie(asha.session())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/policies/" + puneOnly + "/file").cookie(asha.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/policies/" + everyone + "/file").cookie(outsiderB.session())).andExpect(status().isNotFound());
        assertThat(JsonPath.<List<String>>read(mvcGet(outsiderB, "/api/v1/policies/mine"), "$[*].title")).isEmpty();
        // Switching one off hides it from employees but keeps it for HR.
        send(managerA, put("/api/v1/policies/" + careOnly + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/policies/mine"), "$[*].title")).doesNotContain("Care protocol");
        assertThat(JsonPath.<List<String>>read(mvcGet(managerA, "/api/v1/policies"), "$[*].title")).contains("Care protocol");
    }

    @Test
    void onlyThePolicyManagersSetUpPoliciesAndAnotherCompanyCannotTouchThem() throws Exception {
        mvc.perform(multipart("/api/v1/policies").file(new MockMultipartFile("file", "p.pdf", "application/pdf", PDF))
                .param("title", "Mine").param("scopeType", "COMPANY").cookie(asha.session()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/policies").cookie(asha.session())).andExpect(status().isForbidden());
        var id = policy(managerA, "Leave policy", "COMPANY", null);
        // A scope in another company is refused.
        mvc.perform(multipart("/api/v1/policies").file(new MockMultipartFile("file", "p.pdf", "application/pdf", PDF))
                .param("title", "X").param("scopeType", "BRANCH").param("scopeId", b.kochi).cookie(managerA.session()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("policy.scope"));
        mvc.perform(get("/api/v1/policies").cookie(adminB.session())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        send(adminB, put("/api/v1/policies/" + id + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/policies/" + id + "/file").cookie(adminB.session())).andExpect(status().isNotFound());
        assertThat(new JdbcTemplate(dataSource).queryForObject("select count(*) from policies", Integer.class)).isZero(); // the runtime user sees nothing without a company
    }

    @Test
    void replacingAPolicyFileKeepsTheOldOneForHr() throws Exception {
        var id = policy(managerA, "Dress code", "COMPANY", null);
        var version = JsonPath.<Integer>read(mvcGet(managerA, "/api/v1/policies"), "$[0].version");
        mvc.perform(multipart("/api/v1/policies/" + id + "/file").file(new MockMultipartFile("file", "v2.pdf", "application/pdf", PDF))
                .param("version", String.valueOf(version)).cookie(managerA.session()).with(csrf())).andExpect(status().isNoContent());
        var list = mvcGet(managerA, "/api/v1/policies");
        assertThat(JsonPath.<String>read(list, "$[0].fileName")).isEqualTo("v2.pdf");
        var older = JsonPath.<String>read(list, "$[0].olderFiles[0].id");
        mvc.perform(get("/api/v1/policies/" + id + "/file?older=" + older).cookie(managerA.session())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/policies/" + id + "/file?older=" + older).cookie(asha.session())).andExpect(status().isForbidden());
        // A stale version is refused.
        mvc.perform(multipart("/api/v1/policies/" + id + "/file").file(new MockMultipartFile("file", "v3.pdf", "application/pdf", PDF))
                .param("version", String.valueOf(version)).cookie(managerA.session()).with(csrf())).andExpect(status().isConflict());
    }

    // ----- announcements (step 1.9) -----

    @Test
    void announcementsReachOnlyThePeopleTheyAreMeantForAndTheyAreToldOnce() throws Exception {
        var everyone = announcement(managerA, "Holiday notice", "COMPANY", null, false, true);
        var kochiOnly = announcement(managerA, "Kochi water cut", "BRANCH", a.kochi, false, false);
        announcement(managerA, "Pune parking", "BRANCH", a.pune, true, false);
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[*].title"))
                .containsExactly("Kochi water cut", "Holiday notice");
        assertThat(JsonPath.<List<String>>read(mvcGet(ravi, "/api/v1/announcements/mine"), "$[*].title"))
                .containsExactly("Pune parking", "Holiday notice");
        assertThat(JsonPath.<List<String>>read(mvcGet(outsiderB, "/api/v1/announcements/mine"), "$[*].title")).isEmpty();
        // The messages: in-app for each person it is meant for (the Pune one was also emailed).
        assertThat(told("announcement.posted")).isEqualTo(2 + 1);     // company-wide: Asha, Ravi; Kochi: Asha
        assertThat(told("announcement.posted.email")).isEqualTo(1);   // Pune: Ravi
        // The file: only for those it is meant for; another company and other branches get "not found".
        mvc.perform(get("/api/v1/announcements/" + everyone + "/file").cookie(asha.session())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/announcements/" + kochiOnly + "/file").cookie(ravi.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/announcements/" + everyone + "/file").cookie(outsiderB.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/announcements/" + kochiOnly + "/file").cookie(managerA.session())).andExpect(status().isNotFound()); // no file was attached
    }

    @Test
    void openingAnAnnouncementMarksItReadAndHrSeesWhoHasRead() throws Exception {
        var id = announcement(managerA, "Fire drill", "COMPANY", null, false, false);
        var other = announcement(managerA, "Pune only", "BRANCH", a.pune, false, false);
        assertThat(JsonPath.<Integer>read(mvcGet(asha, ME + "/summary"), "$.unreadAnnouncements")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[0].read")).isFalse();
        mvc.perform(post("/api/v1/announcements/" + id + "/read").cookie(asha.session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/announcements/" + id + "/read").cookie(asha.session()).with(csrf())).andExpect(status().isNoContent()); // twice is fine
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[0].read")).isTrue();
        assertThat(JsonPath.<Integer>read(mvcGet(asha, ME + "/summary"), "$.unreadAnnouncements")).isZero();
        assertThat(JsonPath.<Integer>read(mvcGet(ravi, ME + "/summary"), "$.unreadAnnouncements")).isEqualTo(2);
        // One that is not meant for the person, or for another company, cannot be marked.
        mvc.perform(post("/api/v1/announcements/" + other + "/read").cookie(asha.session()).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/announcements/" + id + "/read").cookie(outsiderB.session()).with(csrf())).andExpect(status().isNotFound());
        // HR sees who read and who has not.
        var readers = mvcGet(managerA, "/api/v1/announcements/" + id + "/readers");
        assertThat(JsonPath.<List<String>>read(readers, "$.read[*].name")).containsExactly("Asha Nair");
        assertThat(JsonPath.<List<String>>read(readers, "$.notRead[*].name")).containsExactly("Ravi Menon");
        var row = JsonPath.<List<Integer>>read(mvcGet(managerA, "/api/v1/announcements"), "$[?(@.id=='" + id + "')].readCount");
        assertThat(row).containsExactly(1);
        mvc.perform(get("/api/v1/announcements/" + id + "/readers").cookie(asha.session())).andExpect(status().isForbidden());
    }

    @Test
    void anAnnouncementCanBeChangedSwitchedOffOrExpireAndStaysInTheRecord() throws Exception {
        var id = announcement(managerA, "Old news", "COMPANY", null, false, false);
        mvc.perform(post("/api/v1/announcements/" + id + "/read").cookie(asha.session()).with(csrf())).andExpect(status().isNoContent());
        var version = JsonPath.<Integer>read(mvcGet(managerA, "/api/v1/announcements"), "$[0].version");
        // A change keeps the read marks; a stale version is refused.
        mvc.perform(put("/api/v1/announcements/" + id).param("version", String.valueOf(version)).param("title", "Updated news")
                .param("body", "New text").param("scopeType", "COMPANY").cookie(managerA.session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(put("/api/v1/announcements/" + id).param("version", String.valueOf(version)).param("title", "Again")
                .param("body", "x").param("scopeType", "COMPANY").cookie(managerA.session()).with(csrf())).andExpect(status().isConflict());
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[*].title")).containsExactly("Updated news");
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[0].read")).isTrue();
        // Rules: a past end date, a scope from another company, an empty text.
        mvc.perform(multipart("/api/v1/announcements").param("title", "T").param("body", "B").param("scopeType", "COMPANY")
                .param("expiresOn", TODAY.minusDays(1).toString()).cookie(managerA.session()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("announcement.expires"));
        mvc.perform(multipart("/api/v1/announcements").param("title", "T").param("body", "B").param("scopeType", "BRANCH")
                .param("scopeId", b.kochi).cookie(managerA.session()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("announcement.scope"));
        mvc.perform(multipart("/api/v1/announcements").param("title", "T").param("body", " ").param("scopeType", "COMPANY")
                .cookie(managerA.session()).with(csrf())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("announcement.body"));
        // Past its end date it disappears for employees but HR still has it.
        var jdbc = new JdbcTemplate(dataSource);
        asCompany(companyA, () -> jdbc.update("update announcements set expires_on = ?", java.sql.Date.valueOf(TODAY.minusDays(1))));
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[*].title")).isEmpty();
        assertThat(JsonPath.<List<String>>read(mvcGet(managerA, "/api/v1/announcements"), "$[*].title")).containsExactly("Updated news");
        // Switched off: hidden from employees, kept for HR.
        asCompany(companyA, () -> jdbc.update("update announcements set expires_on = null"));
        send(managerA, put("/api/v1/announcements/" + id + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/announcements/mine"), "$[*].title")).isEmpty();
        assertThat(JsonPath.<Boolean>read(mvcGet(managerA, "/api/v1/announcements"), "$[0].active")).isFalse();
    }

    @Test
    void onlyAnnouncementManagersPostAndAnotherCompanyCannotTouchThem() throws Exception {
        mvc.perform(multipart("/api/v1/announcements").param("title", "T").param("body", "B").param("scopeType", "COMPANY")
                .cookie(asha.session()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/announcements").cookie(asha.session())).andExpect(status().isForbidden());
        var id = announcement(managerA, "Secret plans", "COMPANY", null, false, true);
        mvc.perform(get("/api/v1/announcements").cookie(adminB.session())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        send(adminB, put("/api/v1/announcements/" + id + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/announcements/" + id + "/readers").cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/announcements/" + id + "/file").cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/announcements/" + id).param("version", "0").param("title", "x").param("body", "x")
                .param("scopeType", "COMPANY").cookie(adminB.session()).with(csrf())).andExpect(status().isNotFound());
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("select count(*) from announcements", Integer.class)).isZero();     // no company, no rows
        assertThat(jdbc.queryForObject("select count(*) from announcement_reads", Integer.class)).isZero();
    }

    // ----- helpers -----

    private String policy(Person who, String title, String scope, String scopeId) throws Exception {
        var request = multipart("/api/v1/policies").file(new MockMultipartFile("file", "policy.pdf", "application/pdf", PDF))
                .param("title", title).param("scopeType", scope);
        if (scopeId != null) {
            request.param("scopeId", scopeId);
        }
        return JsonPath.read(mvc.perform(request.cookie(who.session()).with(csrf())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String announcement(Person who, String title, String scope, String scopeId, boolean alsoEmail, boolean withFile) throws Exception {
        var request = multipart("/api/v1/announcements").param("title", title).param("body", "Please read.")
                .param("scopeType", scope).param("alsoEmail", String.valueOf(alsoEmail));
        if (withFile) {
            request.file(new MockMultipartFile("file", "notice.pdf", "application/pdf", PDF));
        }
        if (scopeId != null) {
            request.param("scopeId", scopeId);
        }
        return JsonPath.read(mvc.perform(request.cookie(who.session()).with(csrf())).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions upload(Person who, String typeId, String title) throws Exception {
        return mvc.perform(multipart(ME + "/documents").file(new MockMultipartFile("file", "scan.pdf", "application/pdf", PDF))
                .param("typeId", typeId).param("title", title).cookie(who.session()).with(csrf()));
    }

    /** How many in-app messages of this kind exist in company A. */
    private int told(String type) {
        var jdbc = new JdbcTemplate(dataSource);
        return asCompany(companyA, () -> jdbc.queryForObject("select count(*) from notifications where type = ?", Integer.class, type));
    }

    private String employee(Person who, String first, String last) throws Exception {
        return JsonPath.read(send(who, post(API), "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"1990-04-12\","
                + "\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void job(Person who, String employeeId, String status, String branch) throws Exception {
        send(who, post(API + "/" + employeeId + "/job"), "{\"effectiveFrom\":\"" + TODAY.minusDays(30) + "\",\"dateOfJoining\":\""
                + TODAY.minusDays(30) + "\",\"designationId\":\"" + a.nurse + "\",\"departmentId\":\"" + a.care + "\",\"locationId\":\""
                + branch + "\",\"employmentTypeId\":\"" + a.permanent + "\",\"employmentStatus\":\"" + status + "\"}")
                .andExpect(status().isNoContent());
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

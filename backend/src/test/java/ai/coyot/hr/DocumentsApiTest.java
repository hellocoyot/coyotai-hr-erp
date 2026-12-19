package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.employee.application.DocumentReminders;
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
 * Step 1.6: document types, a person's documents (adding, replacing, checking, withdrawing, downloading), who sees
 * which, mandatory documents, the pending list, expiry reminders and company isolation. Own application context, like
 * the other employee tests.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=documents")
class DocumentsApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String TYPES = "/api/v1/document-types";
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
    @Autowired
    DocumentReminders reminders;
    @MockitoBean
    MailService mail;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person managerA;   // HR manager: verifies, sees confidential
    Person hrA;        // HR executive: uploads, does not verify, no confidential
    Person payrollA;   // no documents rights at all
    Org a;
    Org b;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        managerA = person(companyA, false);
        hrA = person(companyA, false);
        payrollA = person(companyA, false);
        assign(companyA, adminA, managerA, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        assign(companyA, adminA, hrA, BuiltinRole.HR_EXECUTIVE, ScopeType.COMPANY, List.of());
        assign(companyA, adminA, payrollA, BuiltinRole.PAYROLL_ADMIN, ScopeType.COMPANY, List.of());
        a = org(adminA, "A");
        b = org(adminB, "B");
    }

    // ----- document types -----

    @Test
    void everyCompanyStartsWithTheFourteenKindsAndOnlyTheCompanyAdminManagesThem() throws Exception {
        var list = mvcGet(adminA, TYPES);
        assertThat(JsonPath.<List<String>>read(list, "$[*].name")).hasSize(14).startsWith("Qualification certificates",
                "Identity documents", "Address proof").endsWith("Employee policy acknowledgements");
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.hasExpiry==true)].name")).containsExactlyInAnyOrder(
                "Qualification certificates", "Identity documents", "Employment agreements", "Background verification records");
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.confidential==true)].name")).containsExactlyInAnyOrder(
                "Warning letters", "Resignation letters", "Performance evaluation records", "Background verification records");
        // Nothing is mandatory until the company says so.
        assertThat(JsonPath.<List<List<String>>>read(list, "$[*].mandatoryFor")).allMatch(List::isEmpty);
        // The HR executive sees the ten kinds that are not confidential, and cannot change any.
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, TYPES), "$[*].name")).hasSize(10).doesNotContain("Warning letters");
        send(hrA, post(TYPES), "{\"name\":\"Visa\"}").andExpect(status().isForbidden());
        mvc.perform(get(TYPES).cookie(payrollA.session())).andExpect(status().isForbidden());
    }

    @Test
    void aTypeCanBeAddedChangedSwitchedOffAndMadeMandatoryForEmploymentTypes() throws Exception {
        var id = created(adminA, TYPES, "{\"name\":\"Visa copy\",\"hasExpiry\":true,\"mandatoryFor\":[\"" + a.permanent + "\"]}");
        var found = mvcGet(adminA, TYPES);
        assertThat(DocumentsApiTest.<List<String>>first(found, "$[?(@.id=='" + id + "')].mandatoryFor[0]")).containsExactly(a.permanent);
        var version = DocumentsApiTest.<Integer>first(found, "$[?(@.id=='" + id + "')].version[0]");
        send(adminA, put(TYPES + "/" + id), "{\"name\":\"Visa copy\",\"hasExpiry\":true,\"mandatoryFor\":[],\"version\":" + version + "}")
                .andExpect(status().isOk());
        assertThat(DocumentsApiTest.<List<?>>first(mvcGet(adminA, TYPES), "$[?(@.id=='" + id + "')].mandatoryFor[0]")).isEmpty();
        // A name already used (whatever the capitals), a stale version, and another company's employment type.
        send(adminA, post(TYPES), "{\"name\":\"visa COPY\"}").andExpect(status().isConflict());
        send(adminA, put(TYPES + "/" + id), "{\"name\":\"Visa\",\"version\":" + version + "}").andExpect(status().isConflict());
        send(adminA, post(TYPES), "{\"name\":\"Odd\",\"mandatoryFor\":[\"" + b.permanent + "\"]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("documenttype.employment-type"));
        send(adminA, put(TYPES + "/" + id + "/active"), "{\"active\":false}").andExpect(status().isOk());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, TYPES), "$[*].name")).doesNotContain("Visa copy");
        assertThat(JsonPath.<List<String>>read(mvcGet(adminA, TYPES), "$[*].name")).contains("Visa copy");
    }

    // ----- adding and downloading -----

    @Test
    void anExecutiveUploadsAPendingDocumentAndAManagerOnesIsVerifiedAtOnce() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var address = type("Address proof");
        var byExecutive = upload(hrA, person, address, "Rent agreement", null, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var byManager = upload(managerA, person, address, "Electricity bill", null, null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var docs = mvcGet(hrA, API + "/" + person + "/documents");
        assertThat(DocumentsApiTest.<String>first(docs, "$.documents[?(@.id=='" + JsonPath.read(byExecutive, "$.id") + "')].status[0]")).isEqualTo("PENDING");
        assertThat(DocumentsApiTest.<String>first(docs, "$.documents[?(@.id=='" + JsonPath.read(byManager, "$.id") + "')].status[0]")).isEqualTo("VERIFIED");
        assertThat(JsonPath.<Boolean>read(docs, "$.canManage")).isTrue();
        assertThat(JsonPath.<Boolean>read(docs, "$.canVerify")).isFalse();
        assertThat(JsonPath.<Boolean>read(mvcGet(managerA, API + "/" + person + "/documents"), "$.canVerify")).isTrue();
    }

    @Test
    void theFileComesBackExactlyAndEveryDownloadIsInTheAuditLog() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var id = JsonPath.<String>read(upload(hrA, person, type("Address proof"), "Rent agreement", null, null)
                .andReturn().getResponse().getContentAsString(), "$.id");
        var before = audited(companyA, "Viewed document");
        var response = mvc.perform(get(API + "/" + person + "/documents/" + id + "/file").cookie(hrA.session()))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).contains("attachment").contains("rent.pdf");
        assertThat(audited(companyA, "Viewed document")).isEqualTo(before + 1);
        // Payroll has no documents rights.
        mvc.perform(get(API + "/" + person + "/documents/" + id + "/file").cookie(payrollA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + person + "/documents").cookie(payrollA.session())).andExpect(status().isForbidden());
    }

    @Test
    void wrongFilesDatesAndKindsAreRefusedWithAReason() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var address = type("Address proof");
        var identity = type("Identity documents");
        // Not a PDF or an image, however it is named.
        mvc.perform(multipart(API + "/" + person + "/documents").file(new MockMultipartFile("file", "x.pdf", "application/pdf",
                "just text".getBytes())).param("typeId", address).cookie(hrA.session()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("file.type"));
        // Expiry on a kind that never expires; expiry before issue; text too long; unknown kind.
        upload(hrA, person, address, null, null, TODAY.plusDays(100).toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document.no-expiry"));
        upload(hrA, person, identity, null, TODAY.toString(), TODAY.minusDays(1).toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document.expiry-before-issue"));
        upload(hrA, person, identity, "x".repeat(201), null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document.title"));
        upload(hrA, person, UUID.randomUUID().toString(), null, null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document.type"));
        // A switched-off kind cannot be used for a new document.
        send(adminA, put(TYPES + "/" + address + "/active"), "{\"active\":false}").andExpect(status().isOk());
        upload(hrA, person, address, null, null, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("document.type"));
        assertThat(JsonPath.<List<?>>read(mvcGet(hrA, API + "/" + person + "/documents"), "$.documents")).isEmpty();
    }

    // ----- confidential kinds and the person's own file -----

    @Test
    void confidentialKindsAreSeenOnlyByThoseAllowedAndNeverByTheEmployee() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var asha = person(companyA, false);
        link(companyA, person, asha);
        var warning = type("Warning letters");
        var address = type("Address proof");
        upload(managerA, person, warning, "Late arrivals", null, null).andExpect(status().isCreated());
        var open = JsonPath.<String>read(upload(hrA, person, address, "Rent agreement", null, null).andReturn().getResponse().getContentAsString(), "$.id");
        var secret = DocumentsApiTest.<String>first(mvcGet(managerA, API + "/" + person + "/documents"), "$.documents[?(@.typeName=='Warning letters')].id[0]");

        assertThat(JsonPath.<List<String>>read(mvcGet(managerA, API + "/" + person + "/documents"), "$.documents[*].typeName"))
                .containsExactlyInAnyOrder("Warning letters", "Address proof");
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, API + "/" + person + "/documents"), "$.documents[*].typeName"))
                .containsExactly("Address proof");
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, API + "/" + person + "/documents"), "$.documents[*].typeName"))
                .containsExactly("Address proof");
        mvc.perform(get(API + "/" + person + "/documents/" + secret + "/file").cookie(hrA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + person + "/documents/" + secret + "/file").cookie(asha.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + person + "/documents/" + secret + "/file").cookie(managerA.session())).andExpect(status().isOk());
        // The employee can read their own open document but not change anything, and sees no older files.
        mvc.perform(get(API + "/" + person + "/documents/" + open + "/file").cookie(asha.session())).andExpect(status().isOk());
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, API + "/" + person + "/documents"), "$.canManage")).isFalse();
        upload(asha, person, address, "Mine", null, null).andExpect(status().isForbidden());
        send(asha, post(API + "/" + person + "/documents/" + open + "/withdraw"), "").andExpect(status().isForbidden());
        // The executive may not add a confidential kind, nor change one.
        upload(hrA, person, warning, "Sneaky", null, null).andExpect(status().isForbidden());
        send(hrA, post(API + "/" + person + "/documents/" + secret + "/withdraw"), "").andExpect(status().isForbidden());
        // Another employee has no rights over this person's file.
        var other = person(companyA, false);
        mvc.perform(get(API + "/" + person + "/documents").cookie(other.session())).andExpect(status().isForbidden());
    }

    // ----- checking: verify and reject -----

    @Test
    void onlyThoseWhoMayVerifyCanVerifyOrRejectAndARejectionNeedsAReason() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var id = JsonPath.<String>read(upload(hrA, person, type("Address proof"), "Rent agreement", null, null)
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(hrA, post(API + "/" + person + "/documents/" + id + "/verify"), "").andExpect(status().isForbidden());
        send(managerA, post(API + "/" + person + "/documents/" + id + "/reject"), "{\"reason\":\"\"}").andExpect(status().isBadRequest());
        send(managerA, post(API + "/" + person + "/documents/" + id + "/reject"), "{\"reason\":\"Blurred, please send again\"}")
                .andExpect(status().isNoContent());
        var rejected = mvcGet(hrA, API + "/" + person + "/documents");
        assertThat(JsonPath.<String>read(rejected, "$.documents[0].status")).isEqualTo("REJECTED");
        assertThat(JsonPath.<String>read(rejected, "$.documents[0].statusReason")).isEqualTo("Blurred, please send again");
        assertThat(JsonPath.<String>read(rejected, "$.documents[0].statusBy")).isNotBlank();
        send(managerA, post(API + "/" + person + "/documents/" + id + "/verify"), "").andExpect(status().isNoContent());
        var verified = mvcGet(hrA, API + "/" + person + "/documents");
        assertThat(JsonPath.<String>read(verified, "$.documents[0].status")).isEqualTo("VERIFIED");
        assertThat(JsonPath.<String>read(verified, "$.documents[0].statusReason")).isNull();
    }

    // ----- replacing, correcting and withdrawing -----

    @Test
    void replacingAFileKeepsTheOldOneAndSendsTheDocumentBackToPending() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var identity = type("Identity documents");
        var created = upload(managerA, person, identity, "Passport", TODAY.minusYears(5).toString(), TODAY.plusDays(100).toString())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var docs = mvcGet(managerA, API + "/" + person + "/documents");
        var version = JsonPath.<Integer>read(docs, "$.documents[0].version");
        assertThat(JsonPath.<String>read(docs, "$.documents[0].status")).isEqualTo("VERIFIED");

        var newer = "%PDF-1.4 renewed passport".getBytes();
        mvc.perform(multipart(API + "/" + person + "/documents/" + id + "/file")
                .file(new MockMultipartFile("file", "passport-2.pdf", "application/pdf", newer))
                .param("version", String.valueOf(version)).param("title", "Passport").param("issueDate", TODAY.toString())
                .param("expiryDate", TODAY.plusYears(10).toString()).cookie(hrA.session()).with(csrf())).andExpect(status().isNoContent());
        var after = mvcGet(hrA, API + "/" + person + "/documents");
        assertThat(JsonPath.<String>read(after, "$.documents[0].status")).isEqualTo("PENDING"); // an executive's upload waits
        assertThat(JsonPath.<String>read(after, "$.documents[0].fileName")).isEqualTo("passport-2.pdf");
        assertThat(JsonPath.<String>read(after, "$.documents[0].expiryDate")).isEqualTo(TODAY.plusYears(10).toString());
        assertThat(JsonPath.<List<?>>read(after, "$.documents[0].olderFiles")).hasSize(1);
        var olderId = JsonPath.<String>read(after, "$.documents[0].olderFiles[0].id");
        // The current file and the older one both download, each with its own content.
        assertThat(mvc.perform(get(API + "/" + person + "/documents/" + id + "/file").cookie(hrA.session())).andReturn()
                .getResponse().getContentAsByteArray()).isEqualTo(newer);
        assertThat(mvc.perform(get(API + "/" + person + "/documents/" + id + "/file?older=" + olderId).cookie(hrA.session()))
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(PDF);
        // The old version number no longer fits.
        mvc.perform(multipart(API + "/" + person + "/documents/" + id + "/file")
                .file(new MockMultipartFile("file", "again.pdf", "application/pdf", PDF)).param("version", String.valueOf(version))
                .cookie(hrA.session()).with(csrf())).andExpect(status().isConflict());
        assertThat(JsonPath.<List<?>>read(mvcGet(hrA, API + "/" + person + "/documents"), "$.documents[0].olderFiles")).hasSize(1);
    }

    @Test
    void aWithdrawnDocumentStaysInTheListButNoLongerCounts() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var address = type("Address proof");
        mandatory(address, a.permanent);
        job(hrA, person, "ACTIVE", a.kochi);
        var id = JsonPath.<String>read(upload(hrA, person, address, "Rent agreement", null, null).andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(JsonPath.<List<?>>read(mvcGet(hrA, API + "/" + person + "/documents"), "$.missing")).isEmpty();
        send(hrA, post(API + "/" + person + "/documents/" + id + "/withdraw"), "").andExpect(status().isNoContent());
        var docs = mvcGet(hrA, API + "/" + person + "/documents");
        assertThat(JsonPath.<Boolean>read(docs, "$.documents[0].active")).isFalse();
        assertThat(JsonPath.<String>read(docs, "$.documents[0].withdrawnBy")).isNotBlank();
        assertThat(JsonPath.<List<String>>read(docs, "$.missing[*].typeName")).containsExactly("Address proof");
        // A withdrawn document cannot be checked or replaced.
        send(managerA, post(API + "/" + person + "/documents/" + id + "/verify"), "").andExpect(status().isBadRequest());
    }

    // ----- mandatory documents, and the pending list -----

    @Test
    void mandatoryDocumentsAreMissingUntilOneCountsAndThePendingListShowsThem() throws Exception {
        var one = employee(hrA, "Asha", "Nair");
        var two = employee(hrA, "Ravi", "Kumar");
        var gone = employee(hrA, "Gone", "Away");
        for (var id : List.of(one, two)) {
            job(hrA, id, "ACTIVE", a.kochi);
        }
        job(hrA, gone, "EXITED", a.kochi);
        var address = type("Address proof");
        var identity = type("Identity documents");
        mandatory(address, a.permanent);
        mandatory(identity, a.permanent);
        // Both are missing both; the person who has left is not listed.
        var report = "/api/v1/reports/pending-documents/run?size=50";
        var first = mvcGet(hrA, report);
        assertThat(JsonPath.<Integer>read(first, "$.total")).isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(first, "$.rows[*][4]")).containsOnly("Address proof, Identity documents");

        upload(hrA, one, address, "Rent agreement", null, null).andExpect(status().isCreated());
        upload(managerA, one, identity, "Passport", null, null).andExpect(status().isCreated());
        var second = mvcGet(hrA, report);
        // Ravi still misses both; Asha has both (one waiting for verification, so she is still listed for that).
        assertThat(JsonPath.<Integer>read(second, "$.total")).isEqualTo(2);
        var rows = JsonPath.<List<List<Object>>>read(second, "$.rows");
        var asha = rows.stream().filter(r -> r.get(1).equals("Asha Nair")).findFirst().orElseThrow();
        assertThat(asha.get(4)).isEqualTo("");
        assertThat(asha.get(5)).isEqualTo(1);
        // Once the manager verifies it, Asha leaves the list.
        var docs = mvcGet(managerA, API + "/" + one + "/documents");
        var pending = DocumentsApiTest.<String>first(docs, "$.documents[?(@.status=='PENDING')].id[0]");
        send(managerA, post(API + "/" + one + "/documents/" + pending + "/verify"), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, report), "$.rows[*][1]")).containsExactly("Ravi Kumar");
        // The list exports to Excel like any report, and the export is audited.
        mvc.perform(get("/api/v1/reports/pending-documents/export?format=xlsx").cookie(hrA.session())).andExpect(status().isOk());
        mvc.perform(get(report).cookie(payrollA.session())).andExpect(status().isForbidden());
    }

    @Test
    void aBranchLimitedRoleSeesAndChangesDocumentsOnlyForItsOwnBranch() throws Exception {
        var kochiPerson = employee(hrA, "Kochi", "Person");
        var punePerson = employee(hrA, "Pune", "Person");
        job(hrA, kochiPerson, "ACTIVE", a.kochi);
        job(hrA, punePerson, "ACTIVE", a.pune);
        var local = person(companyA, false);
        assign(companyA, adminA, local, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(a.kochi)));
        var address = type("Address proof");
        upload(local, kochiPerson, address, "Mine", null, null).andExpect(status().isCreated());
        upload(local, punePerson, address, "Not mine", null, null).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + punePerson + "/documents").cookie(local.session())).andExpect(status().isForbidden());
        upload(hrA, punePerson, address, "Pune file", null, null).andExpect(status().isCreated());
        var report = "/api/v1/reports/pending-documents/run?size=50";
        assertThat(JsonPath.<List<String>>read(mvcGet(local, report), "$.rows[*][1]")).containsExactly("Kochi Person");
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, report), "$.rows[*][1]")).containsExactlyInAnyOrder("Kochi Person", "Pune Person");
    }

    // ----- expiry reminders -----

    @Test
    void remindersGoOutAt30And7DaysAndOnTheDayEachOnlyOnce() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var asha = person(companyA, false);
        link(companyA, person, asha);
        job(hrA, person, "ACTIVE", a.kochi);
        var identity = type("Identity documents");
        var expiry = TODAY.plusDays(40);
        upload(hrA, person, identity, "Passport", null, expiry.toString()).andExpect(status().isCreated());

        assertThat(remind(TODAY)).isZero();                       // 40 days left
        assertThat(remind(expiry.minusDays(31))).isZero();
        assertThat(remind(expiry.minusDays(30))).isEqualTo(1);   // 30 days left
        assertThat(remind(expiry.minusDays(30))).isZero();       // never twice
        assertThat(remind(expiry.minusDays(20))).isZero();
        assertThat(remind(expiry.minusDays(7))).isEqualTo(1);    // 7 days left
        assertThat(remind(expiry.minusDays(7))).isZero();
        assertThat(remind(expiry.minusDays(1))).isZero();
        assertThat(remind(expiry)).isEqualTo(1);                 // the day itself
        assertThat(remind(expiry)).isZero();
        assertThat(remind(expiry.plusDays(9))).isZero();         // already reminded; no nagging after

        // HR (Company admin, HR manager, HR executive) got three messages each; the employee one, in-app only.
        for (var hr : List.of(adminA, managerA, hrA)) {
            assertThat(JsonPath.<List<String>>read(mvcGet(hr, "/api/v1/notifications"), "$.items[*].type")).hasSize(3);
        }
        var mine = mvcGet(asha, "/api/v1/notifications");
        assertThat(JsonPath.<List<String>>read(mine, "$.items[*].type")).containsExactly("document.expiring.employee");
        assertThat(JsonPath.<String>read(mine, "$.items[0].title")).isEqualTo("Please send a new Identity documents (Passport)");
        assertThat(JsonPath.<List<?>>read(mvcGet(payrollA, "/api/v1/notifications"), "$.items")).isEmpty();
    }

    @Test
    void aLateUploadGetsOnlyTheMostUrgentReminderAndRenewalStartsAgain() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        job(hrA, person, "ACTIVE", a.kochi);
        var identity = type("Identity documents");
        var id = JsonPath.<String>read(upload(managerA, person, identity, "Passport", null, TODAY.plusDays(5).toString())
                .andReturn().getResponse().getContentAsString(), "$.id");
        assertThat(remind(TODAY)).isEqualTo(1);   // 5 days left: one message for the 7-day step, not three
        assertThat(remind(TODAY)).isZero();
        assertThat(remind(TODAY.plusDays(1))).isZero();
        assertThat(JsonPath.<List<?>>read(mvcGet(managerA, "/api/v1/notifications"), "$.items")).hasSize(1);
        // A renewed document with a new date is reminded about again, from its own 30-day mark.
        var version = JsonPath.<Integer>read(mvcGet(managerA, API + "/" + person + "/documents"), "$.documents[0].version");
        mvc.perform(multipart(API + "/" + person + "/documents/" + id + "/file")
                .file(new MockMultipartFile("file", "new.pdf", "application/pdf", PDF)).param("version", String.valueOf(version))
                .param("expiryDate", TODAY.plusDays(60).toString()).cookie(managerA.session()).with(csrf())).andExpect(status().isNoContent());
        assertThat(remind(TODAY)).isZero();
        assertThat(remind(TODAY.plusDays(30))).isEqualTo(1);
    }

    @Test
    void remindersSkipWithdrawnRejectedAndExitedAndKeepConfidentialOnesFromExecutivesAndTheEmployee() throws Exception {
        var gone = employee(hrA, "Gone", "Away");
        job(hrA, gone, "EXITED", a.kochi);
        upload(hrA, gone, type("Identity documents"), "Old passport", null, TODAY.plusDays(3).toString()).andExpect(status().isCreated());
        var person = employee(hrA, "Asha", "Nair");
        var asha = person(companyA, false);
        link(companyA, person, asha);
        job(hrA, person, "ACTIVE", a.kochi);
        var identity = type("Identity documents");
        var withdrawn = JsonPath.<String>read(upload(hrA, person, identity, "Withdrawn", null, TODAY.plusDays(3).toString())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(hrA, post(API + "/" + person + "/documents/" + withdrawn + "/withdraw"), "").andExpect(status().isNoContent());
        var rejected = JsonPath.<String>read(upload(hrA, person, identity, "Rejected", null, TODAY.plusDays(3).toString())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(managerA, post(API + "/" + person + "/documents/" + rejected + "/reject"), "{\"reason\":\"Unreadable\"}").andExpect(status().isNoContent());
        assertThat(remind(TODAY)).isZero();
        // Background verification expires and is confidential: managers and admins only, and never the employee.
        upload(managerA, person, type("Background verification records"), "Check", null, TODAY.plusDays(3).toString()).andExpect(status().isCreated());
        assertThat(remind(TODAY)).isEqualTo(1);
        assertThat(JsonPath.<List<?>>read(mvcGet(managerA, "/api/v1/notifications"), "$.items")).hasSize(1);
        assertThat(JsonPath.<List<?>>read(mvcGet(adminA, "/api/v1/notifications"), "$.items")).hasSize(1);
        assertThat(JsonPath.<List<?>>read(mvcGet(hrA, "/api/v1/notifications"), "$.items")).isEmpty();
        // The employee gets no expiry reminder (only the "not accepted" message for the rejected file).
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/notifications"), "$.items[*].type"))
                .containsExactly("document.rejected.employee");
    }

    // ----- audit -----

    @Test
    void addingCheckingAndWithdrawingAreInTheAuditLog() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var id = JsonPath.<String>read(upload(hrA, person, type("Address proof"), "Rent agreement", null, null)
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(managerA, post(API + "/" + person + "/documents/" + id + "/verify"), "").andExpect(status().isNoContent());
        send(hrA, post(API + "/" + person + "/documents/" + id + "/withdraw"), "").andExpect(status().isNoContent());
        var jdbc = new JdbcTemplate(dataSource);
        var actions = asCompany(companyA, () -> jdbc.queryForList(
                "select action from audit_events where entity_type = 'Employee document' and entity_id = ?::uuid order by at, id",
                String.class, id));
        assertThat(actions).containsExactly("CREATE", "UPDATE", "UPDATE");
    }

    // ----- one company never sees or touches another's -----

    @Test
    void anotherCompanyCannotSeeChangeOrDownloadDocumentsOrTypes() throws Exception {
        var person = employee(hrA, "Asha", "Nair");
        var id = JsonPath.<String>read(upload(hrA, person, type("Address proof"), "Rent agreement", null, null)
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(get(API + "/" + person + "/documents").cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + person + "/documents/" + id + "/file").cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, post(API + "/" + person + "/documents/" + id + "/withdraw"), "").andExpect(status().isNotFound());
        send(adminB, post(API + "/" + person + "/documents/" + id + "/verify"), "").andExpect(status().isNotFound());
        // A type of company A cannot be changed or used by company B.
        var typeA = type("Address proof");
        send(adminB, put(TYPES + "/" + typeA + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        var bob = employee(adminB, "Bob", "Other");
        upload(adminB, bob, typeA, "Wrong kind", null, null).andExpect(status().isBadRequest());
        // Company B has its own fourteen kinds and no documents; the tables hold only each company's own rows.
        assertThat(JsonPath.<List<?>>read(mvcGet(adminB, TYPES), "$[*].name")).hasSize(14);
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(asCompany(companyB, () -> jdbc.queryForObject("select count(*) from employee_documents", Integer.class))).isZero();
        assertThat(asCompany(companyA, () -> jdbc.queryForObject("select count(*) from employee_documents", Integer.class))).isEqualTo(1);
        assertThat(asCompany(companyB, () -> jdbc.queryForObject("select count(*) from document_types", Integer.class))).isEqualTo(14);
        assertThat(asCompany(companyB, () -> jdbc.queryForObject("select count(*) from document_type_mandatory", Integer.class))).isZero();
        // Outside any company nothing is visible at all.
        assertThat(jdbc.queryForObject("select count(*) from employee_documents", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from document_types", Integer.class)).isZero();
    }

    // ----- helpers -----

    /** The first match of a filter path such as {@code $[?(@.id=='x')].name[0]} (JsonPath returns a list for filters). */
    @SuppressWarnings("unchecked")
    private static <T> T first(String json, String path) {
        return ((List<T>) JsonPath.<List<T>>read(json, path.replaceAll("\\[0\\]$", ""))).get(0);
    }

    private String type(String name) throws Exception {
        return JsonPath.<List<String>>read(mvcGet(adminA, TYPES), "$[?(@.name=='" + name + "')].id").get(0);
    }

    /** Makes the type mandatory for an employment type (keeps its other settings). */
    private void mandatory(String typeId, String employmentType) throws Exception {
        var found = mvcGet(adminA, TYPES);
        var name = DocumentsApiTest.<String>first(found, "$[?(@.id=='" + typeId + "')].name[0]");
        var expiry = DocumentsApiTest.<Boolean>first(found, "$[?(@.id=='" + typeId + "')].hasExpiry[0]");
        var version = DocumentsApiTest.<Integer>first(found, "$[?(@.id=='" + typeId + "')].version[0]");
        send(adminA, put(TYPES + "/" + typeId), "{\"name\":\"" + name + "\",\"hasExpiry\":" + expiry + ",\"mandatoryFor\":[\""
                + employmentType + "\"],\"version\":" + version + "}").andExpect(status().isOk());
    }

    private ResultActions upload(Person who, String employeeId, String typeId, String title, String issue, String expiry) throws Exception {
        var request = multipart(API + "/" + employeeId + "/documents")
                .file(new MockMultipartFile("file", "rent.pdf", "application/pdf", PDF)).param("typeId", typeId);
        if (title != null) {
            request.param("title", title);
        }
        if (issue != null) {
            request.param("issueDate", issue);
        }
        if (expiry != null) {
            request.param("expiryDate", expiry);
        }
        return mvc.perform(request.cookie(who.session()).with(csrf()));
    }

    private int remind(LocalDate day) {
        return asCompany(companyA, () -> reminders.remind(day));
    }

    private int audited(UUID company, String text) {
        var jdbc = new JdbcTemplate(dataSource);
        return asCompany(company, () -> jdbc.queryForObject(
                "select count(*) from audit_events where summary like ?", Integer.class, text + "%"));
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

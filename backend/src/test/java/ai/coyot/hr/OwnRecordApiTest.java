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
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The own-record rule: on their own record everyone except a Company admin acts as an ordinary employee, so an HR
 * permission (change details, job, pay, ID numbers, bank accounts, records, documents, punches, shifts) does not apply
 * to it. The same HR person still works on everyone else, a Company admin may change their own record (and the audit
 * log says so), and another company is untouched. Own context.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=ownrecord")
class OwnRecordApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String PUNCHES = "/api/v1/punches";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
    static final byte[] PDF = "%PDF-1.4\n1 0 obj << >> endobj\ntrailer << >>\n%%EOF".getBytes();

    record Person(UUID id, Cookie session) {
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
    TransactionTemplate transaction;
    @Autowired
    EmployeeRepository employees;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrManager;
    Person hrExecutive;
    Person asha; // an ordinary employee
    String entityA;
    String kochi;
    String department;
    String nurse;
    String permanent;
    String adminEmp;
    String managerEmp;
    String executiveEmp;
    String ashaEmp;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrManager = person(companyA, false);
        hrExecutive = person(companyA, false);
        asha = person(companyA, false);
        assign(adminA, hrManager, BuiltinRole.HR_MANAGER);
        assign(adminA, hrExecutive, BuiltinRole.HR_EXECUTIVE);
        entityA = created(adminA, ORG + "/legal-entities", """
                {"name":"Alpha Pvt","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4,"registrations":{"PAN":"AAAAA0000A","TAN":""}}""");
        kochi = created(adminA, ORG + "/branches", "{\"name\":\"Kochi A\",\"legalEntityId\":\"__ENTITY__\",\"timeZone\":\"Asia/Kolkata\",\"weeklyOffs\":[]}");
        department = created(adminA, ORG + "/departments", "{\"name\":\"Care\"}");
        nurse = created(adminA, ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        permanent = JsonPath.<List<String>>read(read(adminA, ORG + "/lists/employment_types"),
                "$.items[?(@.name=='Permanent')].id").get(0);
        adminEmp = employee(adminA, "Alma", "Admin");
        managerEmp = employee(adminA, "Mira", "Manager");
        executiveEmp = employee(adminA, "Eli", "Executive");
        ashaEmp = employee(adminA, "Asha", "Nair");
        for (var id : List.of(adminEmp, managerEmp, executiveEmp, ashaEmp)) {
            job(adminA, id);
        }
        link(adminEmp, adminA);
        link(managerEmp, hrManager);
        link(executiveEmp, hrExecutive);
        link(ashaEmp, asha);
    }

    @Test
    void hrCannotChangeTheirOwnDetailsJobPayIdBankOrRecords() throws Exception {
        for (var who : List.of(hrManager, hrExecutive)) {
            var own = who == hrManager ? managerEmp : executiveEmp;
            var shown = read(who, API + "/" + own);
            var version = JsonPath.<Integer>read(shown, "$.version");
            // Details
            ownRecord(send(who, put(API + "/" + own), details("Changed", "Name", version)));
            // Job
            ownRecord(send(who, post(API + "/" + own + "/job"), jobJson("2026-03-01")));
            // Pay
            ownRecord(send(who, post(API + "/" + own + "/pay"), "{\"annualCtc\":9999999,\"effectiveFrom\":\"2026-03-01\"}"));
            // ID number and bank account
            ownRecord(send(who, put(API + "/" + own + "/identifiers/IN/PAN"), "{\"value\":\"ABCDE1234F\"}"));
            ownRecord(send(who, post(API + "/" + own + "/bank-accounts"),
                    "{\"holderName\":\"Me\",\"bankName\":\"State Bank\",\"accountNumber\":\"12345678901\",\"ifsc\":\"SBIN0001234\"}"));
            // The screen is told: nothing on the own record can be changed
            assertThat(JsonPath.<Boolean>read(read(who, API + "/" + own), "$.canEdit")).isFalse();
            assertThat(JsonPath.<Boolean>read(read(who, API + "/" + own + "/job"), "$.canEdit")).isFalse();
            assertThat(JsonPath.<Boolean>read(read(who, API + "/" + own + "/pay"), "$.canSet")).isFalse();
            // Nothing moved
            assertThat(JsonPath.<String>read(read(adminA, API + "/" + own), "$.name")).isNotEqualTo("Changed Name");
        }
        // Disciplinary and performance records: the HR manager holds that permission, and still not about themself.
        ownRecord(send(hrManager, post(API + "/" + managerEmp + "/records/DISCIPLINARY"),
                "{\"date\":\"" + TODAY + "\",\"title\":\"Warning\"}"));
    }

    @Test
    void hrCannotAddOrCancelTheirOwnPunchOrGiveThemselvesAShiftOrCheckTheirOwnDocuments() throws Exception {
        var day = TODAY.minusDays(3);
        for (var who : List.of(hrManager, hrExecutive)) {
            var own = who == hrManager ? managerEmp : executiveEmp;
            ownRecord(send(who, post(PUNCHES), punch(own, day)));
            ownRecord(send(who, put(API + "/" + own + "/shifts"), "{\"shiftId\":null,\"validFrom\":\"" + TODAY + "\"}"));
            ownRecord(upload(who, own));
        }
        // A punch someone else added for them cannot be cancelled by themself either.
        var id = JsonPath.<String>read(send(adminA, post(PUNCHES), punch(managerEmp, day)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        ownRecord(send(hrManager, post(PUNCHES + "/" + id + "/cancel"), "{\"reason\":\"Not needed\"}"));
        // A file someone else added for them cannot be checked or withdrawn by themself.
        var doc = JsonPath.<String>read(upload(adminA, managerEmp).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        ownRecord(send(hrManager, post(API + "/" + managerEmp + "/documents/" + doc + "/verify"), "{}"));
        ownRecord(send(hrManager, post(API + "/" + managerEmp + "/documents/" + doc + "/withdraw"), "{}"));
    }

    @Test
    void theSameHrPersonStillWorksOnEveryoneElse() throws Exception {
        var day = TODAY.minusDays(3);
        var shown = read(hrManager, API + "/" + ashaEmp);
        assertThat(JsonPath.<Boolean>read(shown, "$.canEdit")).isTrue();
        send(hrManager, put(API + "/" + ashaEmp), details("Asha", "Menon", JsonPath.read(shown, "$.version"))).andExpect(status().isOk());
        send(hrManager, post(API + "/" + ashaEmp + "/job"), jobJson("2026-03-01")).andExpect(status().isNoContent());
        send(hrManager, post(PUNCHES), punch(ashaEmp, day)).andExpect(status().isCreated());
        upload(hrManager, ashaEmp).andExpect(status().isCreated());
        send(hrManager, post(API + "/" + ashaEmp + "/records/DISCIPLINARY"),
                "{\"date\":\"" + TODAY + "\",\"title\":\"Warning\"}").andExpect(status().isCreated());
        send(hrExecutive, put(API + "/" + ashaEmp + "/identifiers/IN/PAN"), "{\"value\":\"ABCDE1234F\"}").andExpect(status().isOk());
        // And they still see their own record, ID numbers and pay as an ordinary employee does.
        send(hrManager, put(API + "/" + managerEmp + "/identifiers/IN/PAN"), "{\"value\":\"ABCDE1234F\"}").andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + managerEmp).cookie(hrManager.session())).andExpect(status().isOk());
        mvc.perform(get(API + "/" + managerEmp + "/pay").cookie(hrManager.session())).andExpect(status().isOk());
    }

    @Test
    void aCompanyAdminMayChangeTheirOwnRecordAndTheAuditLogSaysSo() throws Exception {
        var shown = read(adminA, API + "/" + adminEmp);
        assertThat(JsonPath.<Boolean>read(shown, "$.canEdit")).isTrue();
        send(adminA, put(API + "/" + adminEmp), details("Alma", "Owner", JsonPath.read(shown, "$.version"))).andExpect(status().isOk());
        send(adminA, post(API + "/" + adminEmp + "/job"), jobJson("2026-03-01")).andExpect(status().isNoContent());
        send(adminA, post(API + "/" + adminEmp + "/pay"), "{\"annualCtc\":1200000,\"effectiveFrom\":\"2026-03-01\"}").andExpect(status().isNoContent());
        send(adminA, post(PUNCHES), punch(adminEmp, TODAY.minusDays(3))).andExpect(status().isCreated());
        var log = read(adminA, "/api/v1/audit?entityType=Employee&size=100");
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary")).anyMatch(s -> s != null && s.startsWith("Changed own record (as Company admin): Alma Owner"));
        // A change to someone else carries no such mark.
        var before = JsonPath.<List<String>>read(log, "$.items[?(@.summary =~ /Changed own record.*/)].summary").size();
        send(adminA, post(API + "/" + ashaEmp + "/job"), jobJson("2026-04-01")).andExpect(status().isNoContent());
        var after = JsonPath.<List<String>>read(read(adminA, "/api/v1/audit?entityType=Employee&size=100"),
                "$.items[?(@.summary =~ /Changed own record.*/)].summary").size();
        assertThat(after).isEqualTo(before);
    }

    @Test
    void anOrdinaryEmployeeAndAnotherCompanyAreUnaffected() throws Exception {
        // An ordinary employee still cannot use HR screens, on their own record or any other.
        send(asha, post(API + "/" + ashaEmp + "/job"), jobJson("2026-03-01")).andExpect(status().isForbidden());
        // The other company's admin cannot reach this company's people at all.
        send(adminB, put(API + "/" + managerEmp), details("X", "Y", 0)).andExpect(status().isNotFound());
        send(adminB, post(PUNCHES), punch(managerEmp, TODAY.minusDays(3))).andExpect(status().isNotFound());
    }

    // ----- helpers -----

    private static void ownRecord(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("own.record"));
    }

    private static String details(String first, String last, int version) {
        return "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"1990-04-12\","
                + "\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\",\"version\":" + version + "}";
    }

    private String jobJson(String from) {
        return "{\"effectiveFrom\":\"" + from + "\",\"dateOfJoining\":\"2026-01-01\",\"designationId\":\"" + nurse
                + "\",\"departmentId\":\"" + department + "\",\"locationId\":\"" + kochi + "\",\"employmentTypeId\":\"" + permanent
                + "\",\"employmentStatus\":\"ACTIVE\"}";
    }

    private static String punch(String employeeId, LocalDate day) {
        return "{\"employeeId\":\"" + employeeId + "\",\"kind\":\"IN\",\"date\":\"" + day + "\",\"time\":\"09:05\",\"reason\":\"Phone died\"}";
    }

    private ResultActions upload(Person who, String employeeId) throws Exception {
        var type = JsonPath.<List<String>>read(read(adminA, "/api/v1/document-types"), "$[?(@.name=='Identity documents')].id").get(0);
        return mvc.perform(multipart(API + "/" + employeeId + "/documents")
                .file(new MockMultipartFile("file", "id.pdf", "application/pdf", PDF)).param("typeId", type)
                .cookie(who.session()).with(csrf()));
    }

    private String employee(Person who, String first, String last) throws Exception {
        return created(who, API, "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last
                + "\",\"dateOfBirth\":\"1991-05-05\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}");
    }

    private void job(Person who, String employeeId) throws Exception {
        send(who, post(API + "/" + employeeId + "/job"), jobJson("2026-01-01")).andExpect(status().isNoContent());
    }

    private void link(String employeeId, Person who) {
        TenantContext.runAs(new TenantContext.Scope(null, companyA), () -> transaction.execute(tx -> {
            var employee = employees.findById(UUID.fromString(employeeId)).orElseThrow();
            employee.setUserId(who.id());
            employee.touch(who.id(), Instant.now());
            employees.saveAndFlush(employee);
            return null;
        }));
    }

    private String read(Person who, String path) throws Exception {
        return mvc.perform(get(path).cookie(who.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String created(Person who, String path, String body) throws Exception {
        return JsonPath.read(send(who, post(path), entityA == null ? body : body.replace("__ENTITY__", entityA))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void assign(Person by, Person who, BuiltinRole role) {
        TenantContext.runAs(new TenantContext.Scope(by.id(), companyA, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(role, null, ScopeType.COMPANY, List.of())));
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

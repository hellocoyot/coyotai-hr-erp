package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.employee.infrastructure.BankAccountRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeIdentifierRepository;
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
 * Step 1.1: employee personal details, ID numbers, bank accounts, custom fields, and company isolation.
 *
 * <p>Has its own application context on purpose (the property below): the test helper {@code csrf()} leaves a test
 * token store in the shared security filter, and LoginApiTest's "no token is refused" check must not run after it.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=employees")
class EmployeesApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String PAN = "ABCDE1234F";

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
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EmployeeRepository employees;
    @Autowired
    EmployeeIdentifierRepository identifiers;
    @Autowired
    BankAccountRepository banks;
    @MockitoBean
    MailService mail;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;
    Person payrollA;
    Person plainA;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrA = person(companyA, false);
        payrollA = person(companyA, false);
        plainA = person(companyA, false);
        assign(hrA, BuiltinRole.HR_EXECUTIVE);
        assign(payrollA, BuiltinRole.PAYROLL_ADMIN);
    }

    // --- adding and changing ---

    @Test
    void hrAddsEmployeesWithAutomaticNumbersAndFullName() throws Exception {
        var first = create(hrA, body("Asha", "Nair", null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeNumber").value("EMP-0001")).andExpect(jsonPath("$.invitation").value("NOT_ASKED"))
                .andReturn().getResponse().getContentAsString();
        create(hrA, body("Ravi", "Kumar", null)).andExpect(jsonPath("$.employeeNumber").value("EMP-0002"));
        var id = JsonPath.<String>read(first, "$.id");
        mvc.perform(get(API + "/" + id).cookie(hrA.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Asha Nair")).andExpect(jsonPath("$.canEdit").value(true))
                .andExpect(jsonPath("$.hasLogin").value(false)).andExpect(jsonPath("$.dateOfBirth").value("1990-04-12"));
        mvc.perform(get(API + "?q=nair").cookie(hrA.session())).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].employeeNumber").value("EMP-0001"));
        mvc.perform(get(API).cookie(hrA.session())).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Asha Nair"));
    }

    @Test
    void searchNeedsEveryWordInAnyOrderAndTakesSignsAsTheyAre() throws Exception {
        create(hrA, body("Asha", "K Nair", "asha_nair@example.test")).andExpect(status().isCreated());
        create(hrA, body("Ravi", "Nair", "ravixnair@example.test")).andExpect(status().isCreated());
        for (var found : java.util.Map.of("asha nair", 1, " nair   asha ", 1, "nair", 2, "asha emp-0001", 1,
                "asha_nair@", 1, "i_n", 0, "%", 0, "asha kumar", 0, "\\", 0, "  ", 2).entrySet()) {
            mvc.perform(get(API).param("q", found.getKey()).cookie(hrA.session())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(found.getValue()));
        }
    }

    @Test
    void requiredFieldsAndShapesAreChecked() throws Exception {
        create(hrA, body("", "Nair", null)).andExpect(status().isBadRequest());
        create(hrA, body("Asha", "Nair", null).replace("\"gender\":\"FEMALE\",", "")).andExpect(status().isBadRequest());
        create(hrA, body("Asha", "Nair", null).replace("1990-04-12", "2999-01-01")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.birth-date"));
        create(hrA, body("Asha", "Nair", null).replace("1990-04-12", "1850-01-01")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.birth-date"));
        create(hrA, body("Asha", "Nair", null).replace("+91 98765 43210", "call me")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.contact-number"));
        create(hrA, body("Asha", "Nair", "not-an-email")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.email"));
        create(hrA, body("Asha", "Nair", null).replace("\"bloodGroup\":\"O+\"", "\"bloodGroup\":\"Z+\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("employee.blood-group"));
        mvc.perform(get(API).cookie(hrA.session())).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void aWorkEmailBelongsToOnePersonPerCompany() throws Exception {
        create(hrA, body("Asha", "Nair", "asha@alpha.test")).andExpect(status().isCreated());
        create(hrA, body("Other", "Person", "ASHA@alpha.test")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("employee.work-email-taken"));
        // Another company may use the same address.
        create(adminB, body("Asha", "Nair", "asha@alpha.test")).andExpect(status().isCreated());
    }

    @Test
    void changingNeedsTheVersionTheUserWasLookingAt() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", null));
        var shown = mvc.perform(get(API + "/" + id).cookie(hrA.session())).andReturn().getResponse().getContentAsString();
        var version = JsonPath.<Integer>read(shown, "$.version");
        var changed = body("Asha", "Menon", null).replace("}", ",\"version\":" + version + "}");
        send(hrA, put(API + "/" + id), changed).andExpect(status().isOk());
        send(hrA, put(API + "/" + id), changed).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("record.changed"));
        mvc.perform(get(API + "/" + id).cookie(hrA.session())).andExpect(jsonPath("$.name").value("Asha Menon"));
    }

    @Test
    void thePlanLimitStopsMoreEmployees() throws Exception {
        var limited = companies.createCompany("Limited " + UUID.randomUUID(), CompanyService.PILOT_PLAN, 1, null);
        var admin = person(limited, true);
        create(admin, body("One", "Person", null)).andExpect(status().isCreated());
        create(admin, body("Two", "Person", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("employee.limit-reached"));
    }

    // --- who may do what ---

    @Test
    void permissionsDecideWhoMaySeeAndChange() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", null));
        mvc.perform(get(API).cookie(plainA.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + id).cookie(plainA.session())).andExpect(status().isForbidden());
        create(plainA, body("No", "Rights", null)).andExpect(status().isForbidden());
        create(payrollA, body("No", "Rights", null)).andExpect(status().isForbidden()); // may look, not add
        mvc.perform(get(API + "/" + id).cookie(payrollA.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.canEdit").value(false));
        send(payrollA, put(API + "/" + id), body("Asha", "Nair", null).replace("}", ",\"version\":0}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(API)).andExpect(status().isUnauthorized());
    }

    @Test
    void anInvitationNeedsTheRightToInviteAndAnEmail() throws Exception {
        var asked = body("Asha", "Nair", "asha@alpha.test").replace("}", ",\"sendInvitation\":true}");
        create(hrA, asked).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("employee.invite-forbidden")); // HR cannot manage members
        create(adminA, body("Asha", "Nair", null).replace("}", ",\"sendInvitation\":true}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("employee.invite-needs-email"));
        mvc.perform(get(API).cookie(adminA.session())).andExpect(jsonPath("$.total").value(0)); // nothing half-made
        var done = create(adminA, asked).andExpect(status().isCreated()).andExpect(jsonPath("$.invitation").value("SENT"))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get(API + "/" + JsonPath.<String>read(done, "$.id")).cookie(adminA.session()))
                .andExpect(jsonPath("$.hasLogin").value(true));
    }

    // --- ID numbers ---

    @Test
    void idNumbersAreCheckedEncryptedAndMaskedForHr() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", null));
        send(hrA, put(API + "/" + id + "/identifiers/IN/PAN"), "{\"value\":\"abc123\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("identifier.invalid"));
        send(hrA, put(API + "/" + id + "/identifiers/IN/AADHAAR"), "{\"value\":\"1234 5678\"}").andExpect(status().isBadRequest());
        send(hrA, put(API + "/" + id + "/identifiers/IN/NOPE"), "{\"value\":\"1\"}").andExpect(status().isBadRequest());
        // Spaces, hyphens and small letters are tidied before checking.
        send(hrA, put(API + "/" + id + "/identifiers/IN/PAN"), "{\"value\":\"abcde 1234-f\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.sameAs.length()").value(0));
        send(hrA, put(API + "/" + id + "/identifiers/IN/AADHAAR"), "{\"value\":\"1234 5678 9012\"}").andExpect(status().isOk());

        var masked = mvc.perform(get(API + "/" + id + "/identifiers").cookie(hrA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(masked).doesNotContain(PAN).doesNotContain("123456789012").contains("234F").contains("9012");
        assertThat(JsonPath.<List<Boolean>>read(masked, "$[*].masked")).containsOnly(true);

        var full = mvc.perform(get(API + "/" + id + "/identifiers").cookie(payrollA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(full, "$[*].value")).containsExactlyInAnyOrder(PAN, "123456789012");
        mvc.perform(get(API + "/" + id + "/identifiers").cookie(plainA.session())).andExpect(status().isForbidden());
        send(payrollA, put(API + "/" + id + "/identifiers/IN/PAN"), "{\"value\":\"ABCDE1234F\"}").andExpect(status().isForbidden());

        // In the database the number is locked, and only a fingerprint can be searched.
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForList("select value_encrypted from employee_identifiers where employee_id = ?", String.class,
                UUID.fromString(id))).allSatisfy(text -> assertThat(text).startsWith("v1:").doesNotContain(PAN));
        // Looking at someone else's numbers is logged, and the log never holds the numbers.
        var log = mvc.perform(get("/api/v1/audit?size=100").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        assertThat(log).contains("Employee ID number").contains("\"ACCESS\"").doesNotContain(PAN).doesNotContain("123456789012");
    }

    @Test
    void aNumberAnotherPersonHasIsAWarningNotARefusal() throws Exception {
        var first = createId(hrA, body("Asha", "Nair", null));
        var second = createId(hrA, body("Ravi", "Kumar", null));
        send(hrA, put(API + "/" + first + "/identifiers/IN/PAN"), "{\"value\":\"" + PAN + "\"}").andExpect(status().isOk());
        send(hrA, put(API + "/" + second + "/identifiers/IN/PAN"), "{\"value\":\"" + PAN + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.sameAs.length()").value(1)).andExpect(jsonPath("$.sameAs[0].name").value("Asha Nair"));
        // Another company's person with the same number is not mentioned.
        var other = createId(adminB, body("Someone", "Else", null));
        send(adminB, put(API + "/" + other + "/identifiers/IN/PAN"), "{\"value\":\"" + PAN + "\"}")
                .andExpect(jsonPath("$.sameAs.length()").value(0));
    }

    @Test
    void theIdNumberTypesComeFromTheDatabaseByCountry() throws Exception {
        var india = mvc.perform(get(API + "/identifier-types?country=IN").cookie(hrA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(india, "$[*].code")).containsExactly("PAN", "AADHAAR", "UAN", "PASSPORT");
        mvc.perform(get(API + "/identifier-types?country=AE").cookie(hrA.session())).andExpect(jsonPath("$.length()").value(0));
    }

    // --- bank accounts ---

    @Test
    void bankAccountsKeepOneSalaryAccountAndAreMaskedForHr() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", null));
        var one = JsonPath.<String>read(send(hrA, post(API + "/" + id + "/bank-accounts"), bank("12345678901", "SBIN0001234"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        var two = JsonPath.<String>read(send(hrA, post(API + "/" + id + "/bank-accounts"), bank("99887766554", "hdfc0001234"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        send(hrA, post(API + "/" + id + "/bank-accounts"), bank("12", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("bank.account-number"));
        send(hrA, post(API + "/" + id + "/bank-accounts"), bank("12345678901", "BAD")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("bank.ifsc"));

        var shown = mvc.perform(get(API + "/" + id + "/bank-accounts").cookie(payrollA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(shown, "$[*].salaryAccount")).containsExactly(true, false); // the first one
        assertThat(JsonPath.<List<String>>read(shown, "$[*].accountNumber")).containsExactly("12345678901", "99887766554");
        assertThat(JsonPath.<List<String>>read(shown, "$[*].ifsc")).containsExactly("SBIN0001234", "HDFC0001234");
        var hidden = mvc.perform(get(API + "/" + id + "/bank-accounts").cookie(hrA.session())).andReturn().getResponse().getContentAsString();
        assertThat(hidden).doesNotContain("12345678901").doesNotContain("99887766554").contains("8901");

        mvc.perform(post(API + "/" + id + "/bank-accounts/" + two + "/salary").cookie(hrA.session()).with(csrf()))
                .andExpect(status().isNoContent());
        var moved = mvc.perform(get(API + "/" + id + "/bank-accounts").cookie(hrA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(moved, "$[*].salaryAccount")).containsExactly(false, true);

        // Switching the salary account off leaves none; the old one can be marked again.
        send(hrA, put(API + "/" + id + "/bank-accounts/" + two + "/active"), "{\"active\":false}").andExpect(status().isOk());
        mvc.perform(post(API + "/" + id + "/bank-accounts/" + two + "/salary").cookie(hrA.session()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("bank.inactive"));
        mvc.perform(post(API + "/" + id + "/bank-accounts/" + one + "/salary").cookie(hrA.session()).with(csrf()))
                .andExpect(status().isNoContent());

        // Changing the holder keeps the stored number when the number is left empty.
        var version = JsonPath.<List<Integer>>read(mvc.perform(get(API + "/" + id + "/bank-accounts").cookie(hrA.session()))
                .andReturn().getResponse().getContentAsString(), "$[?(@.id=='" + one + "')].version").get(0);
        send(hrA, put(API + "/" + id + "/bank-accounts/" + one), "{\"holderName\":\"Asha N\",\"bankName\":\"State Bank\",\"accountNumber\":\"\",\"version\":" + version + "}")
                .andExpect(status().isOk());
        var after = mvc.perform(get(API + "/" + id + "/bank-accounts").cookie(payrollA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(after, "$[?(@.id=='" + one + "')].accountNumber")).containsExactly("12345678901");

        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForList("select account_encrypted from employee_bank_accounts where employee_id = ?", String.class,
                UUID.fromString(id))).allSatisfy(text -> assertThat(text).startsWith("v1:").doesNotContain("12345678901"));
        var log = mvc.perform(get("/api/v1/audit?size=100").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        assertThat(log).contains("Employee bank account").doesNotContain("12345678901");
    }

    @Test
    void anEmployeeSeesAllOfTheirOwnRecordAndNothingOfOthers() throws Exception {
        var staff = person(companyA, false);
        var mine = JsonPath.<String>read(create(adminA, body("Mine", "Own", staff.email()).replace("}", ",\"sendInvitation\":true}"))
                .andExpect(jsonPath("$.invitation").value("ALREADY_MEMBER")).andReturn().getResponse().getContentAsString(), "$.id");
        var other = createId(adminA, body("Other", "Person", null));
        send(adminA, put(API + "/" + mine + "/identifiers/IN/PAN"), "{\"value\":\"" + PAN + "\"}").andExpect(status().isOk());
        mvc.perform(get(API + "/me").cookie(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Mine Own"))
                .andExpect(jsonPath("$.own").value(true)).andExpect(jsonPath("$.canEdit").value(false));
        mvc.perform(get(API + "/" + mine + "/identifiers").cookie(staff.session())).andExpect(jsonPath("$[0].value").value(PAN))
                .andExpect(jsonPath("$[0].masked").value(false));
        mvc.perform(get(API + "/" + other).cookie(staff.session())).andExpect(status().isForbidden());
        mvc.perform(get(API).cookie(staff.session())).andExpect(status().isForbidden());
        mvc.perform(get(API + "/me").cookie(plainA.session())).andExpect(status().isNotFound());
    }

    // --- custom fields ---

    @Test
    void companiesAddTheirOwnFields() throws Exception {
        send(hrA, post("/api/v1/custom-fields"), "{\"name\":\"Shirt size\",\"type\":\"TEXT\",\"sortOrder\":1}").andExpect(status().isForbidden());
        var shirt = fieldId(adminA, "{\"name\":\"Shirt size\",\"type\":\"DROPDOWN\",\"choices\":[\"S\",\"M\",\"L\"],\"required\":true,\"sortOrder\":1}");
        var children = fieldId(adminA, "{\"name\":\"Children\",\"type\":\"NUMBER\",\"sortOrder\":2}");
        var joined = fieldId(adminA, "{\"name\":\"Trained\",\"type\":\"YES_NO\",\"sortOrder\":3}");
        send(adminA, post("/api/v1/custom-fields"), "{\"name\":\"shirt SIZE\",\"type\":\"TEXT\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("customfield.name-taken"));
        send(adminA, post("/api/v1/custom-fields"), "{\"name\":\"Pick\",\"type\":\"DROPDOWN\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("customfield.choices"));
        var listed = mvc.perform(get("/api/v1/custom-fields").cookie(hrA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(listed, "$[*].name")).containsExactly("Shirt size", "Children", "Trained");

        // Required: the form cannot be saved without it.
        create(hrA, body("Asha", "Nair", null)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("customfield.required"));
        create(hrA, withValues(body("Asha", "Nair", null), "\"" + shirt + "\":\"XXL\"")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("customfield.value"));
        create(hrA, withValues(body("Asha", "Nair", null), "\"" + shirt + "\":\"M\",\"" + children + "\":\"two\"")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("customfield.value"));
        create(hrA, withValues(body("Asha", "Nair", null), "\"" + shirt + "\":\"M\",\"" + UUID.randomUUID() + "\":\"x\"")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("customfield.unknown"));
        var id = createId(hrA, withValues(body("Asha", "Nair", null), "\"" + shirt + "\":\"M\",\"" + children + "\":\"2\",\"" + joined + "\":\"true\""));
        mvc.perform(get(API + "/" + id).cookie(hrA.session())).andExpect(jsonPath("$.customValues['" + shirt + "']").value("M"))
                .andExpect(jsonPath("$.customValues['" + children + "']").value("2"));

        // Switching a field off hides it for HR and stops it being required; its value stays.
        send(adminA, put("/api/v1/custom-fields/" + shirt + "/active"), "{\"active\":false}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/custom-fields").cookie(hrA.session())).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/v1/custom-fields").cookie(adminA.session())).andExpect(jsonPath("$.length()").value(3));
        createId(hrA, body("Ravi", "Kumar", null));
        mvc.perform(get(API + "/" + id).cookie(hrA.session())).andExpect(jsonPath("$.customValues['" + shirt + "']").value("M"));
        // The kind of a field cannot change once it exists.
        var shown = mvc.perform(get("/api/v1/custom-fields").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        var version = JsonPath.<List<Integer>>read(shown, "$[?(@.id=='" + children + "')].version").get(0);
        send(adminA, put("/api/v1/custom-fields/" + children), "{\"name\":\"Kids\",\"type\":\"TEXT\",\"version\":" + version + "}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("customfield.type-fixed"));
        send(adminA, put("/api/v1/custom-fields/" + children), "{\"name\":\"Kids\",\"type\":\"NUMBER\",\"version\":" + version + "}")
                .andExpect(status().isOk());
    }

    // --- photo ---

    @Test
    void aPhotoMustBeAnImageOfTheRightSize() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", null));
        var png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        mvc.perform(multipart(API + "/" + id + "/photo").file(new MockMultipartFile("file", "me.png", "image/png", png))
                .cookie(hrA.session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/photo").cookie(hrA.session())).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andExpect(content().bytes(png));
        mvc.perform(get(API + "/" + id + "/photo").cookie(plainA.session())).andExpect(status().isForbidden());
        mvc.perform(multipart(API + "/" + id + "/photo").file(new MockMultipartFile("file", "me.pdf", "application/pdf", "%PDF-1.4".getBytes()))
                .cookie(hrA.session()).with(csrf())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("file.type"));
        mvc.perform(delete(API + "/" + id + "/photo").cookie(hrA.session()).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/photo").cookie(hrA.session())).andExpect(status().isNotFound());
    }

    // --- audit ---

    @Test
    void everyChangeIsInTheAuditLog() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", null));
        var log = mvc.perform(get("/api/v1/audit?entityType=Employee&size=50").cookie(adminA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary")).contains("Employee “Asha Nair”");
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].entityId")).contains(id);
    }

    // --- one company never sees another's employees ---

    @Test
    void anotherCompanyCannotReadChangeOrListEmployees() throws Exception {
        var id = createId(hrA, body("Asha", "Nair", "asha@alpha.test"));
        send(hrA, put(API + "/" + id + "/identifiers/IN/PAN"), "{\"value\":\"" + PAN + "\"}").andExpect(status().isOk());
        var account = JsonPath.<String>read(send(hrA, post(API + "/" + id + "/bank-accounts"), bank("12345678901", null))
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(get(API).cookie(adminB.session())).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(API + "?q=asha").cookie(adminB.session())).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(API + "/" + id).cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + id + "/identifiers").cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + id + "/bank-accounts").cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + id + "/photo").cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, put(API + "/" + id), body("Hacked", "Name", null).replace("}", ",\"version\":0}")).andExpect(status().isNotFound());
        send(adminB, put(API + "/" + id + "/identifiers/IN/PAN"), "{\"value\":\"ZZZZZ9999Z\"}").andExpect(status().isNotFound());
        send(adminB, post(API + "/" + id + "/bank-accounts"), bank("55555555", null)).andExpect(status().isNotFound());
        send(adminB, put(API + "/" + id + "/bank-accounts/" + account + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        mvc.perform(post(API + "/" + id + "/bank-accounts/" + account + "/salary").cookie(adminB.session()).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/custom-fields").cookie(adminB.session())).andExpect(jsonPath("$.length()").value(0));

        // Through the repositories (the Hibernate lock) ...
        asCompany(companyB, () -> {
            assertThat(employees.findById(UUID.fromString(id))).isEmpty();
            assertThat(employees.findAll()).isEmpty();
            assertThat(identifiers.findByEmployeeId(UUID.fromString(id))).isEmpty();
            assertThat(banks.findByEmployeeIdOrderByActiveDescCreatedAtAscIdAsc(UUID.fromString(id))).isEmpty();
            return null;
        });
        // ... and through plain SQL (the database lock alone).
        var jdbc = new JdbcTemplate(dataSource);
        asCompany(companyB, () -> {
            for (var table : List.of("employees", "employee_identifiers", "employee_bank_accounts", "custom_fields")) {
                assertThat(jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?", Integer.class, companyA))
                        .as(table).isZero();
                assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyA)).as(table).isZero();
            }
            assertThat(jdbc.update("update employees set first_name = 'x' where tenant_id = ?", companyA)).isZero();
            return null;
        });
        assertThat(employees.count()).isZero(); // no company chosen: nothing is visible
        mvc.perform(get(API + "/" + id).cookie(hrA.session())).andExpect(jsonPath("$.name").value("Asha Nair"));
    }

    // --- helpers ---

    private static String body(String first, String last, String workEmail) {
        return "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"1990-04-12\","
                + "\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\",\"bloodGroup\":\"O+\","
                + "\"workEmail\":" + (workEmail == null ? "null" : "\"" + workEmail + "\"") + "}";
    }

    private static String withValues(String body, String values) {
        return body.replace("}", ",\"customValues\":{" + values + "}}");
    }

    private static String bank(String account, String ifsc) {
        return "{\"holderName\":\"Asha Nair\",\"bankName\":\"State Bank\",\"accountNumber\":\"" + account + "\",\"ifsc\":"
                + (ifsc == null ? "null" : "\"" + ifsc + "\"") + "}";
    }

    private String fieldId(Person who, String body) throws Exception {
        return JsonPath.read(send(who, post("/api/v1/custom-fields"), body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions create(Person who, String body) throws Exception {
        return send(who, post(API), body);
    }

    private String createId(Person who, String body) throws Exception {
        return JsonPath.read(create(who, body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asCompany(UUID company, java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), () -> transaction.execute(tx -> work.get()));
    }

    private void assign(Person who, BuiltinRole role) {
        TenantContext.runAs(new TenantContext.Scope(adminA.id(), companyA, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(role, null, ScopeType.COMPANY, List.of())));
            return null;
        });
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

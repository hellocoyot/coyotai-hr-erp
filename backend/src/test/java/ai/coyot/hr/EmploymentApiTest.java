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
 * Step 1.2: job details with effective dates, agreed pay, roles limited to a part of the company, the manager's team,
 * the plan's employee limit, and company isolation of the two new tables.
 *
 * <p>Has its own application context (see {@link EmployeesApiTest}: the test helper {@code csrf()} must not leak
 * into the shared security filter).
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=employment")
class EmploymentApiTest extends IntegrationTest {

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
    @MockitoBean
    MailService mail;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;
    Person payrollA;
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
        a = org(adminA, "A");
        b = org(adminB, "B");
    }

    // --- job details and their dates ---

    @Test
    void theFirstJobIsSavedAndShownAsToday() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.current").doesNotExist()).andExpect(jsonPath("$.canEdit").value(true));
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session))
                .andExpect(jsonPath("$.dateOfJoining").value(TODAY.minusDays(10).toString()))
                .andExpect(jsonPath("$.current.designation.name").value("Nurse"))
                .andExpect(jsonPath("$.current.branch.name").value("Kochi A"))
                .andExpect(jsonPath("$.current.legalEntity.name").value("Alpha Pvt"))
                .andExpect(jsonPath("$.current.employmentStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.current.validTo").doesNotExist());
    }

    @Test
    void aChangeClosesTheOldRowTheDayBeforeAndKeepsTheHistory() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, id, jobBody2(a, TODAY.minusDays(30), TODAY.minusDays(5), a.pune, a.admin)).andExpect(status().isNoContent());
        var rows = rows(companyA, id);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getValidFrom()).isEqualTo(TODAY.minusDays(30));
        assertThat(rows.get(0).getValidTo()).isEqualTo(TODAY.minusDays(6));
        assertThat(rows.get(1).getValidFrom()).isEqualTo(TODAY.minusDays(5));
        assertThat(rows.get(1).getValidTo()).isNull();
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session)).andExpect(jsonPath("$.current.branch.name").value("Pune A"))
                .andExpect(jsonPath("$.current.department.name").value("Admin"));
    }

    @Test
    void aFutureChangeWaitsForItsDay() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, id, jobBody2(a, TODAY.minusDays(30), TODAY.plusDays(20), a.pune, a.admin)).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session))
                .andExpect(jsonPath("$.current.branch.name").value("Kochi A"))
                .andExpect(jsonPath("$.current.validTo").value(TODAY.plusDays(19).toString()))
                .andExpect(jsonPath("$.upcoming.branch.name").value("Pune A"))
                .andExpect(jsonPath("$.upcoming.validFrom").value(TODAY.plusDays(20).toString()));
    }

    @Test
    void aLateEntryFitsBetweenTwoRows() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(60), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, id, jobBody2(a, TODAY.minusDays(60), TODAY.minusDays(10), a.pune, a.admin)).andExpect(status().isNoContent());
        // Entered late: it started 30 days ago, between the two.
        job(hrA, id, jobBody2(a, TODAY.minusDays(60), TODAY.minusDays(30), a.kochi, a.admin)).andExpect(status().isNoContent());
        var rows = rows(companyA, id);
        assertThat(rows).extracting(EmployeeJob::getValidFrom).containsExactly(TODAY.minusDays(60), TODAY.minusDays(30), TODAY.minusDays(10));
        assertThat(rows).extracting(EmployeeJob::getValidTo)
                .containsExactly(TODAY.minusDays(31), TODAY.minusDays(11), null);
    }

    @Test
    void theSameStartDateCorrectsThatRowInsteadOfAddingOne() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.pune, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        var rows = rows(companyA, id);
        assertThat(rows).hasSize(1);
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session)).andExpect(jsonPath("$.current.branch.name").value("Pune A"));
    }

    @Test
    void probationWorksOutTheConfirmationDateUnlessGiven() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, ",\"probationMonths\":6,\"noticePeriodDays\":30"))
                .andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session))
                .andExpect(jsonPath("$.current.probationMonths").value(6))
                .andExpect(jsonPath("$.current.confirmationDate").value(TODAY.minusDays(10).plusMonths(6).toString()))
                .andExpect(jsonPath("$.current.noticePeriodDays").value(30));
        var typed = TODAY.plusDays(100);
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null,
                ",\"probationMonths\":6,\"confirmationDate\":\"" + typed + "\"")).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session)).andExpect(jsonPath("$.current.confirmationDate").value(typed.toString()));
    }

    @Test
    void wrongDatesAndEntriesAreRefusedWithAReason() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        // The change cannot start before the person joined.
        job(hrA, id, jobBody2(a, TODAY.minusDays(10), TODAY.minusDays(11), a.kochi, a.care)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.effective-before-joining"));
        // Joined before they were born (born 1990-04-12).
        job(hrA, id, jobBody2(a, LocalDate.of(1980, 1, 1), LocalDate.of(1980, 1, 1), a.kochi, a.care)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.joining-before-birth"));
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, ",\"probationMonths\":99").replace(",\"probationMonths\":99", ""))
                .andExpect(status().isNoContent());
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, ",\"probationMonths\":99")).andExpect(status().isBadRequest());
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, ",\"contractEndDate\":\"" + TODAY.minusDays(40) + "\""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("job.contract-end"));
        // The joining date cannot move past the day the first job row started.
        job(hrA, id, jobBody2(a, TODAY.minusDays(5), TODAY.minusDays(5), a.kochi, a.care)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.joining-after-job"));
        // Nothing more than 5 years ahead.
        job(hrA, id, jobBody2(a, TODAY.minusDays(10), TODAY.plusYears(6), a.kochi, a.care)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.date-range"));
        // A required entry missing, or an entry of another company.
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, "").replace("\"designationId\":\"" + a.nurse + "\",", ""))
                .andExpect(status().isBadRequest());
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, b.care, "ACTIVE", null, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.reference"));
        assertThat(rows(companyA, id)).hasSize(1);
    }

    @Test
    void aSwitchedOffEntryCannotBeChosenNewlyButAnExistingJobKeepsIt() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        send(adminA, post(ORG + "/lists/designations/" + a.nurse + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        // Same job saved again (a correction): still allowed.
        job(hrA, id, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        // Another person cannot be given the switched-off job title.
        var other = employee(hrA, "Ravi", "Kumar");
        job(hrA, other, jobBody(a, TODAY.minusDays(10), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.reference"));
    }

    // --- reporting manager ---

    @Test
    void theManagerMustBeAnotherPersonWhoHasNotLeftAndNoLoopIsAllowed() throws Exception {
        var boss = employee(hrA, "Boss", "One");
        var middle = employee(hrA, "Middle", "Two");
        var junior = employee(hrA, "Junior", "Three");
        for (var id : List.of(boss, middle, junior)) {
            job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        }
        job(hrA, boss, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", boss, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.manager-self"));
        job(hrA, middle, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", boss, "")).andExpect(status().isNoContent());
        job(hrA, junior, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", middle, "")).andExpect(status().isNoContent());
        // The boss reporting to the junior would close the circle.
        job(hrA, boss, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", junior, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.manager-loop"));
        job(hrA, boss, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", UUID.randomUUID().toString(), "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.manager"));
        // Someone who has left cannot be given as manager.
        var gone = employee(hrA, "Gone", "Four");
        job(hrA, gone, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "EXITED", null, "")).andExpect(status().isNoContent());
        job(hrA, junior, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", gone, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("job.manager-exited"));
    }

    @Test
    void aManagerSeesOnlyDirectReportsWithAFewFields() throws Exception {
        var manager = person(companyA, false);
        var boss = employee(hrA, "Maya", "Boss");
        var report = employee(hrA, "Ravi", "Report");
        var deeper = employee(hrA, "Deep", "Report");
        var leaver = employee(hrA, "Left", "Report");
        link(companyA, boss, manager);
        job(hrA, boss, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, report, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", boss, "")).andExpect(status().isNoContent());
        job(hrA, deeper, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", report, "")).andExpect(status().isNoContent());
        job(hrA, leaver, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "EXITED", boss, "")).andExpect(status().isNoContent());
        mvc.perform(get(API + "/team").cookie(manager.session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Ravi Report"))
                .andExpect(jsonPath("$[0].designation").value("Nurse"))
                .andExpect(jsonPath("$[0].dateOfBirth").doesNotExist()).andExpect(jsonPath("$[0].personalEmail").doesNotExist());
        // Being a manager gives no right to open the full records or the list.
        mvc.perform(get(API + "/" + report).cookie(manager.session)).andExpect(status().isForbidden());
        mvc.perform(get(API).cookie(manager.session)).andExpect(status().isForbidden());
        // The team view shows photos, so a manager may fetch a direct report's photo (and nobody else's).
        var png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(API + "/" + report + "/photo")
                .file(new org.springframework.mock.web.MockMultipartFile("file", "me.png", "image/png", png))
                .cookie(hrA.session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + report + "/photo").cookie(manager.session)).andExpect(status().isOk());
        mvc.perform(get(API + "/" + deeper + "/photo").cookie(manager.session)).andExpect(status().isForbidden());
        // Someone who manages nobody sees an empty team.
        mvc.perform(get(API + "/team").cookie(hrA.session)).andExpect(jsonPath("$.length()").value(0));
    }

    // --- the list: columns and filters ---

    @Test
    void theListShowsTodaysJobAndFiltersByDepartmentBranchAndStatus() throws Exception {
        var one = employee(hrA, "Asha", "Nair");
        var two = employee(hrA, "Ravi", "Kumar");
        var three = employee(hrA, "Noor", "Jobless");
        job(hrA, one, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, two, jobBody(a, TODAY.minusDays(30), a.pune, a.admin, "ON_NOTICE", null, "")).andExpect(status().isNoContent());
        mvc.perform(get(API).cookie(hrA.session)).andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[?(@.name=='Asha Nair')].department").value("Care"))
                .andExpect(jsonPath("$.items[?(@.name=='Asha Nair')].branch").value("Kochi A"))
                .andExpect(jsonPath("$.items[?(@.name=='Ravi Kumar')].status").value("ON_NOTICE"));
        var jobless = JsonPath.<List<java.util.Map<String, Object>>>read(mvcGet(hrA, API), "$.items[?(@.name=='Noor Jobless')]");
        assertThat(jobless).hasSize(1);
        assertThat(jobless.get(0).get("department")).isNull();
        assertThat(jobless.get(0).get("status")).isNull();
        mvc.perform(get(API + "?department=" + a.admin).cookie(hrA.session)).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Ravi Kumar"));
        mvc.perform(get(API + "?branch=" + a.kochi).cookie(hrA.session)).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Asha Nair"));
        mvc.perform(get(API + "?status=ON_NOTICE&q=kumar").cookie(hrA.session)).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get(API + "?status=EXITED").cookie(hrA.session)).andExpect(jsonPath("$.total").value(0));
        assertThat(three).isNotBlank();
    }

    // --- roles limited to a part of the company ---

    @Test
    void aRoleLimitedToABranchReachesOnlyPeopleWhoseCurrentJobIsThere() throws Exception {
        var kochiPerson = employee(hrA, "Kochi", "Person");
        var punePerson = employee(hrA, "Pune", "Person");
        var noJob = employee(hrA, "No", "Job");
        job(hrA, kochiPerson, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, punePerson, jobBody(a, TODAY.minusDays(30), a.pune, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        var local = person(companyA, false);
        assign(companyA, adminA, local, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(a.kochi)));

        mvc.perform(get(API).cookie(local.session)).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Kochi Person"));
        mvc.perform(get(API + "/" + kochiPerson).cookie(local.session)).andExpect(status().isOk()).andExpect(jsonPath("$.canEdit").value(true));
        mvc.perform(get(API + "/" + punePerson).cookie(local.session)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + noJob).cookie(local.session)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + punePerson + "/job").cookie(local.session)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + punePerson + "/bank-accounts").cookie(local.session)).andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + punePerson + "/pay").cookie(local.session)).andExpect(status().isForbidden());
        job(local, punePerson, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isForbidden());
        pay(local, punePerson, "1200000", TODAY.minusDays(1)).andExpect(status().isForbidden());
        // Adding a person stays a company-wide right.
        send(local, post(API), "{\"firstName\":\"X\",\"lastName\":\"Y\",\"dateOfBirth\":\"1990-04-12\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}")
                .andExpect(status().isForbidden());
        // Moving their own person to Pune takes them out of reach.
        job(local, kochiPerson, jobBody2(a, TODAY.minusDays(30), TODAY.minusDays(1), a.pune, a.care)).andExpect(status().isNoContent());
        mvc.perform(get(API).cookie(local.session)).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void roleLimitsByLegalEntityAndByDepartmentWork() throws Exception {
        var careNurse = employee(hrA, "Care", "Nurse");
        var adminClerk = employee(hrA, "Admin", "Clerk");
        job(hrA, careNurse, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        job(hrA, adminClerk, jobBody(a, TODAY.minusDays(30), a.kochi, a.admin, "ACTIVE", null, "")).andExpect(status().isNoContent());
        var byDepartment = person(companyA, false);
        assign(companyA, adminA, byDepartment, BuiltinRole.HR_EXECUTIVE, ScopeType.DEPARTMENTS, List.of(UUID.fromString(a.admin)));
        mvc.perform(get(API).cookie(byDepartment.session)).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Admin Clerk"));
        var byEntity = person(companyA, false);
        assign(companyA, adminA, byEntity, BuiltinRole.HR_EXECUTIVE, ScopeType.LEGAL_ENTITIES, List.of(UUID.fromString(a.entity)));
        mvc.perform(get(API).cookie(byEntity.session)).andExpect(jsonPath("$.total").value(2));
        // A limited role gives a limit; a company-wide role of the same person lifts it.
        assign(companyA, adminA, byDepartment, BuiltinRole.HR_EXECUTIVE, ScopeType.COMPANY, List.of());
        mvc.perform(get(API).cookie(byDepartment.session)).andExpect(jsonPath("$.total").value(2));
    }

    // --- pay ---

    @Test
    void payIsEncryptedMaskedAndOnlyShownToThoseAllowed() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        pay(hrA, id, "1200000", TODAY.minusDays(1)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("pay.needs-job"));
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        pay(hrA, id, "1200000", TODAY.minusDays(20)).andExpect(status().isNoContent());

        // HR may agree pay but is not allowed to read it back.
        mvc.perform(get(API + "/" + id + "/pay").cookie(hrA.session)).andExpect(jsonPath("$.masked").value(true))
                .andExpect(jsonPath("$.canSet").value(true)).andExpect(jsonPath("$.current.annualCtc").doesNotExist())
                .andExpect(jsonPath("$.current.currency").value("INR"));
        mvc.perform(get(API + "/" + id + "/pay").cookie(payrollA.session)).andExpect(jsonPath("$.masked").value(false))
                .andExpect(jsonPath("$.canSet").value(false)).andExpect(jsonPath("$.current.annualCtc").value("1200000.00"))
                .andExpect(jsonPath("$.current.monthly").value("100000.00"));
        pay(payrollA, id, "1300000", TODAY).andExpect(status().isForbidden());

        // The amount is not in the database as plain text.
        var stored = asCompany(companyA, () -> new JdbcTemplate(dataSource)
                .queryForList("select annual_ctc_encrypted from employee_pay where employee_id = ?", String.class, UUID.fromString(id)));
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0)).doesNotContain("1200000");

        // Looking at someone's pay is logged.
        var log = mvc.perform(get("/api/v1/audit?size=100").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary").toString()).contains("pay of Asha Nair");
    }

    @Test
    void aRaiseKeepsTheOldPayAndRoundsTheMonthlyFigureOnce() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        pay(hrA, id, "1000000", TODAY.minusDays(20)).andExpect(status().isNoContent());
        pay(hrA, id, "1000001.00", TODAY.plusDays(10)).andExpect(status().isNoContent());
        mvc.perform(get(API + "/" + id + "/pay").cookie(payrollA.session))
                .andExpect(jsonPath("$.current.annualCtc").value("1000000.00"))
                .andExpect(jsonPath("$.upcoming.annualCtc").value("1000001.00"))
                .andExpect(jsonPath("$.upcoming.monthly").value("83333.42"));
        var rows = asCompany(companyA, () -> pay.findByEmployeeIdOrderByValidFromAsc(UUID.fromString(id)));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getValidTo()).isEqualTo(TODAY.plusDays(9));
    }

    @Test
    void badAmountsAreRefused() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        for (var amount : List.of("0", "-5", "100.555", "1000000000000")) {
            pay(hrA, id, amount, TODAY).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("pay.amount"));
        }
        pay(hrA, id, "1000", LocalDate.of(1900, 1, 1)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("pay.date"));
    }

    @Test
    void aPersonSeesTheirOwnPay() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        pay(hrA, id, "600000", TODAY.minusDays(1)).andExpect(status().isNoContent());
        var self = person(companyA, false);
        link(companyA, id, self);
        mvc.perform(get(API + "/" + id + "/pay").cookie(self.session)).andExpect(jsonPath("$.masked").value(false))
                .andExpect(jsonPath("$.current.annualCtc").value("600000.00"));
    }

    // --- the plan's employee limit ---

    @Test
    void peopleWhoHaveExitedDoNotCountTowardTheLimit() throws Exception {
        var limited = companies.createCompany("Limited " + UUID.randomUUID(), CompanyService.PILOT_PLAN, 1, null);
        var admin = person(limited, true);
        var o = org(admin, "L");
        var first = employee(admin, "One", "Person");
        employee(admin, "Two", "Person", status().isConflict());
        job(admin, first, jobBody(o, TODAY.minusDays(30), o.kochi, o.care, "EXITED", null, "")).andExpect(status().isNoContent());
        var second = employee(admin, "Two", "Person");
        job(admin, second, jobBody(o, TODAY.minusDays(30), o.kochi, o.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        // Bringing the first back would be one too many.
        job(admin, first, jobBody2(o, TODAY.minusDays(30), TODAY, o.kochi, o.care)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("employee.limit-reached"));
    }

    // --- every change is audited ---

    @Test
    void jobChangesAreInTheAuditLog() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        pay(hrA, id, "900000", TODAY.minusDays(1)).andExpect(status().isNoContent());
        var jobLog = mvc.perform(get("/api/v1/audit?size=50&entityType={type}", "Employee job").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Integer>read(jobLog, "$.items.length()")).isGreaterThanOrEqualTo(1);
        var payLog = mvc.perform(get("/api/v1/audit?size=50&entityType={type}", "Employee pay").cookie(adminA.session)).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Integer>read(payLog, "$.items.length()")).isGreaterThanOrEqualTo(1);
        assertThat(payLog).doesNotContain("900000");
    }

    // --- one company never sees another's jobs or pay ---

    @Test
    void anotherCompanyCannotReadChangeOrSeeJobsAndPay() throws Exception {
        var id = employee(hrA, "Asha", "Nair");
        job(hrA, id, jobBody(a, TODAY.minusDays(30), a.kochi, a.care, "ACTIVE", null, "")).andExpect(status().isNoContent());
        pay(hrA, id, "900000", TODAY.minusDays(1)).andExpect(status().isNoContent());

        mvc.perform(get(API + "/" + id + "/job").cookie(adminB.session)).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + id + "/pay").cookie(adminB.session)).andExpect(status().isNotFound());
        job(adminB, id, jobBody(b, TODAY.minusDays(30), b.kochi, b.care, "ACTIVE", null, "")).andExpect(status().isNotFound());
        pay(adminB, id, "1", TODAY).andExpect(status().isNotFound());
        mvc.perform(get(API + "?department=" + a.care).cookie(adminB.session)).andExpect(jsonPath("$.total").value(0));

        // Through the repositories (the Hibernate lock) ...
        asCompany(companyB, () -> {
            assertThat(jobs.findAll()).isEmpty();
            assertThat(pay.findAll()).isEmpty();
            assertThat(jobs.findByEmployeeIdOrderByValidFromAsc(UUID.fromString(id))).isEmpty();
            return null;
        });
        // ... and through plain SQL (the database lock alone).
        var jdbc = new JdbcTemplate(dataSource);
        asCompany(companyB, () -> {
            for (var table : List.of("employee_jobs", "employee_pay")) {
                assertThat(jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?", Integer.class, companyA))
                        .as(table).isZero();
                assertThat(jdbc.update("delete from " + table + " where tenant_id = ?", companyA)).as(table).isZero();
                assertThat(jdbc.update("update " + table + " set valid_from = valid_from where tenant_id = ?", companyA)).as(table).isZero();
            }
            return null;
        });
        assertThat(jobs.count()).isZero(); // no company chosen: nothing is visible
        mvc.perform(get(API + "/" + id + "/job").cookie(hrA.session)).andExpect(jsonPath("$.current.designation.name").value("Nurse"));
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

package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.notification.MailService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
 * Step 1.5: adding people from an Excel file and exporting the employee list. Own application context, like the
 * other employee tests (the {@code csrf()} helper must not leak into the shared security filter).
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=employee-import")
class EmployeeImportApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String IMPORTS = "/api/v1/imports";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
    static final List<String> HEADERS = List.of("First name", "Middle name", "Last name", "Work email", "Personal email",
            "Date of birth", "Gender", "Phone", "Address", "Blood group", "Emergency contact name",
            "Emergency contact phone", "Date of joining", "Job title", "Department", "Branch", "Employment type",
            "Employment status", "Category", "Grade", "Reporting manager", "Probation months", "Confirmation date");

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
    EmployeeJobRepository jobs;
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

    // ----- the template and who may import -----

    @Test
    void theTemplateListsEveryColumnAndOnlyPeopleWhoMayAddEmployeesSeeIt() throws Exception {
        mvc.perform(get(IMPORTS).cookie(hrA.session())).andExpect(jsonPath("$[?(@.code=='employees')].label").value("Employees"))
                .andExpect(jsonPath("$[?(@.code=='employees')].columns.length()").value(HEADERS.size()));
        mvc.perform(get(IMPORTS).cookie(payrollA.session())).andExpect(jsonPath("$[?(@.code=='employees')]").isEmpty());
        mvc.perform(get(IMPORTS + "/employees/template").cookie(payrollA.session())).andExpect(status().isForbidden());
        upload(payrollA, sheet(row("Asha"))).andExpect(status().isForbidden());
        var bytes = mvc.perform(get(IMPORTS + "/employees/template").cookie(hrA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            var head = book.getSheetAt(0).getRow(0);
            var names = new ArrayList<String>();
            head.forEach(cell -> names.add(cell.getStringCellValue()));
            assertThat(names).containsExactlyElementsOf(HEADERS);
        }
    }

    // ----- the happy path -----

    @Test
    void aGoodFileAddsEveryPersonWithTheirFirstJobAndNothingIsSavedByTheCheck() throws Exception {
        var boss = employee(hrA, "Maya", "Boss");
        var bossNumber = number(companyA, boss);
        var file = sheet(
                row("Asha", "Nair", "ASHA@Example.test", "Female", "Kochi A", bossNumber, "6", ""),
                row("Ravi", "Kumar", "ravi@example.test", "male", "pune a", "", "", ""),
                row("Noor", "Khan", "noor@example.test", "Prefer not to say", "Kochi A", "", "", TODAY.plusMonths(3).toString()));
        var checked = upload(hrA, file).andExpect(status().isOk()).andExpect(jsonPath("$.rows").value(3))
                .andDo(r -> assertThat(problems(r.getResponse().getContentAsString())).isEmpty())
                .andExpect(jsonPath("$.errors").value(0)).andExpect(jsonPath("$.canApply").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(count(companyA)).isEqualTo(1); // checking saves nothing

        var id = JsonPath.<String>read(checked, "$.id");
        mvc.perform(post(IMPORTS + "/batches/" + id + "/apply").cookie(hrA.session()).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED")).andExpect(jsonPath("$.added").value(3));
        assertThat(count(companyA)).isEqualTo(4);

        var list = mvc.perform(get(API + "?q=asha").cookie(hrA.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].name").value("Asha Nair"))
                .andExpect(jsonPath("$.items[0].workEmail").value("asha@example.test"))
                .andExpect(jsonPath("$.items[0].designation").value("Nurse"))
                .andExpect(jsonPath("$.items[0].branch").value("Kochi A"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE")).andReturn().getResponse().getContentAsString();
        var ashaId = JsonPath.<String>read(list, "$.items[0].id");
        mvc.perform(get(API + "/" + ashaId + "/job").cookie(hrA.session()))
                .andExpect(jsonPath("$.dateOfJoining").value(TODAY.minusYears(2).toString()))
                .andExpect(jsonPath("$.current.reportingManager.name").value("Maya Boss (" + bossNumber + ")"))
                .andExpect(jsonPath("$.current.probationMonths").value(6))
                .andExpect(jsonPath("$.current.confirmationDate").value(TODAY.minusYears(2).plusMonths(6).toString()))
                .andExpect(jsonPath("$.current.legalEntity.name").value("Alpha Pvt"));
        mvc.perform(get(API + "?q=noor").cookie(hrA.session()))
                .andExpect(jsonPath("$.items[0].name").value("Noor Khan"));
        mvc.perform(get(API + "/" + JsonPath.<String>read(mvc.perform(get(API + "?q=noor").cookie(hrA.session()))
                .andReturn().getResponse().getContentAsString(), "$.items[0].id") + "/job").cookie(hrA.session()))
                .andExpect(jsonPath("$.current.confirmationDate").value(TODAY.plusMonths(3).toString()));
        // The same file cannot be applied twice, and the same emails are now taken.
        mvc.perform(post(IMPORTS + "/batches/" + id + "/apply").cookie(hrA.session()).with(csrf())).andExpect(status().isConflict());
        upload(hrA, file).andExpect(jsonPath("$.errors").value(3)).andExpect(jsonPath("$.issues[0].code").value("email-taken"));
        // The import is in the audit log.
        assertThat(audited(companyA, "Imported employees")).isGreaterThan(0);
    }

    // ----- problems, row by row -----

    @Test
    void everyProblemIsReportedWithItsRowAndColumnAndNothingIsSaved() throws Exception {
        var gone = employee(hrA, "Gone", "Away");
        job(hrA, gone, "EXITED");
        var goneNumber = number(companyA, gone);
        var kochi = "Kochi A";
        // Row numbers: the header is row 1.
        var file = sheet(
                row("Good", "One", "good@example.test", "Female", kochi, "", "", ""),                                  // 2 fine
                row("Bad", "Gender", "g@example.test", "Robot", kochi, "", "", ""),                                    // 3
                row("Bad", "Branch", "b@example.test", "Female", "Nowhere", "", "", ""),                              // 4
                row("Dup", "Email", "good@example.test", "Female", kochi, "", "", ""),                                 // 5 same email as row 2
                row("Bad", "Manager", "m@example.test", "Female", kochi, "EMP-99999", "", ""),                         // 6
                row("Exited", "Manager", "x@example.test", "Female", kochi, goneNumber, "", ""),                       // 7
                row("Bad", "Probation", "p@example.test", "Female", kochi, "", "99", ""),                              // 8
                row("Bad", "Confirm", "c@example.test", "Female", kochi, "", "", TODAY.minusYears(5).toString()));     // 9
        var body = upload(hrA, file).andExpect(status().isOk()).andExpect(jsonPath("$.canApply").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactlyInAnyOrder("3|Gender|choice", "4|Branch|not-found",
                "5|Work email|duplicate-in-file", "6|Reporting manager|manager-not-found",
                "7|Reporting manager|manager-exited", "8|Probation months|probation", "9|Confirmation date|confirmation");
        var id = JsonPath.<String>read(body, "$.id");
        mvc.perform(post(IMPORTS + "/batches/" + id + "/apply").cookie(hrA.session()).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("import.changed"));
        assertThat(count(companyA)).isEqualTo(1); // only "Gone"
    }

    @Test
    void personalDetailsFollowTheSameRulesAsTheAddEmployeeForm() throws Exception {
        var headers = HEADERS;
        var bad = new ArrayList<String>(row("Asha", "Nair", "asha@example.test", "Female", "Kochi A", "", "", ""));
        bad.set(headers.indexOf("Phone"), "abc");
        bad.set(headers.indexOf("Date of birth"), "1850-01-01");
        var body = upload(hrA, sheet(bad)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Date of birth|employee.birth-date");
        bad.set(headers.indexOf("Date of birth"), "1990-04-12");
        body = upload(hrA, sheet(bad)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Phone|employee.contact-number");
        bad.set(headers.indexOf("Phone"), "+91 98765 43210");
        bad.set(headers.indexOf("Blood group"), "Z+");
        body = upload(hrA, sheet(bad)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Blood group|employee.blood-group");
        bad.set(headers.indexOf("Blood group"), "");
        bad.set(headers.indexOf("Date of birth"), "12/04/1990");
        body = upload(hrA, sheet(bad)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Date of birth|date");
        // Joined before they were born, and a date in the far future.
        bad.set(headers.indexOf("Date of birth"), "1990-04-12");
        bad.set(headers.indexOf("Date of joining"), "1985-01-01");
        body = upload(hrA, sheet(bad)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Date of joining|joining-before-birth");
        bad.set(headers.indexOf("Date of joining"), TODAY.plusYears(9).toString());
        body = upload(hrA, sheet(bad)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Date of joining|date-range");
    }

    @Test
    void aSwitchedOffEntryOrAMissingRequiredCellIsAProblemAndANameMatchesWithoutCapitals() throws Exception {
        send(adminA, post(ORG + "/departments/" + a.admin + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        var one = new ArrayList<String>(row("Asha", "Nair", "asha@example.test", "Female", "Kochi A", "", "", ""));
        one.set(HEADERS.indexOf("Department"), "ADMIN");
        var body = upload(hrA, sheet(one)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Department|switched-off");
        one.set(HEADERS.indexOf("Department"), "CARE");
        one.set(HEADERS.indexOf("Employment type"), "");
        body = upload(hrA, sheet(one)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Employment type|required");
        one.set(HEADERS.indexOf("Employment type"), "permanent");
        one.set(HEADERS.indexOf("Employment status"), "Sleeping");
        body = upload(hrA, sheet(one)).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|Employment status|choice");
        // A name from another company is just "not found".
        one.set(HEADERS.indexOf("Employment status"), "");
        one.set(HEADERS.indexOf("Job title"), "Nurse");
        assertThat(problems(upload(hrA, sheet(one)).andReturn().getResponse().getContentAsString())).isEmpty();
    }

    // ----- the plan's employee limit, for the whole file -----

    @Test
    void theWholeFileMustFitUnderTheEmployeeLimit() throws Exception {
        var limited = companies.createCompany("Limited " + UUID.randomUUID(), CompanyService.PILOT_PLAN, 3, null);
        var admin = person(limited, true);
        var o = org(admin, "L");
        employee(admin, "One", "Person");
        var two = sheet(row("A", "A", "a@example.test", "Female", "Kochi " + "L", "", "", ""),
                row("B", "B", "b@example.test", "Female", "Kochi " + "L", "", "", ""));
        var tooMany = sheet(row("A", "A", "a@example.test", "Female", "Kochi L", "", "", ""),
                row("B", "B", "b@example.test", "Female", "Kochi L", "", "", ""),
                row("C", "C", "c@example.test", "Female", "Kochi L", "", "", ""));
        var body = upload(admin, tooMany).andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|null|limit-reached");
        upload(admin, two).andExpect(jsonPath("$.canApply").value(true));
        assertThat(o.kochi()).isNotNull();
    }

    // ----- who may add people by file -----

    @Test
    void aRoleLimitedToABranchCannotImportAndACustomFieldThatIsRequiredBlocksIt() throws Exception {
        var local = person(companyA, false);
        assign(companyA, adminA, local, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(a.kochi)));
        // Adding people stays a company-wide right, so a branch-limited role is refused outright.
        upload(local, sheet(row("Asha", "Nair", "asha@example.test", "Female", "Kochi A", "", "", ""))).andExpect(status().isForbidden());

        send(adminA, post("/api/v1/custom-fields"), "{\"name\":\"Shirt size\",\"type\":\"TEXT\",\"required\":true}")
                .andExpect(status().isCreated());
        var body = upload(hrA, sheet(row("Asha", "Nair", "asha@example.test", "Female", "Kochi A", "", "", "")))
                .andReturn().getResponse().getContentAsString();
        assertThat(problems(body)).containsExactly("2|null|custom-field-required");
    }

    // ----- one company never sees or touches another's -----

    @Test
    void aManagerOrNameOfAnotherCompanyIsNotFoundAndAnImportOnlyAddsToItsOwnCompany() throws Exception {
        var foreignBoss = employee(adminB, "Other", "Boss");
        var mine = employee(hrA, "Mine", "Boss");
        var body = upload(hrA, sheet(row("Asha", "Nair", "asha@example.test", "Female", "Kochi A", number(companyB, foreignBoss), "", "")))
                .andReturn().getResponse().getContentAsString();
        // The other company's number may coincide with one here; it is only accepted if it names someone of our own company.
        if (number(companyB, foreignBoss).equals(number(companyA, mine))) {
            assertThat(problems(body)).isEmpty();
        } else {
            assertThat(problems(body)).containsExactly("2|Reporting manager|manager-not-found");
        }
        // A branch of the other company is not found either.
        var other = sheet(row("Asha", "Nair", "asha@example.test", "Female", "Kochi B", "", "", ""));
        assertThat(problems(upload(hrA, other).andReturn().getResponse().getContentAsString()))
                .containsExactly("2|Branch|not-found");
        // The same email in two companies is fine.
        var both = sheet(row("Asha", "Nair", "same@example.test", "Female", "Kochi B", "", "", ""));
        var applied = upload(adminB, both).andReturn().getResponse().getContentAsString();
        mvc.perform(post(IMPORTS + "/batches/" + JsonPath.<String>read(applied, "$.id") + "/apply")
                .cookie(adminB.session()).with(csrf())).andExpect(status().isOk());
        var mineToo = sheet(row("Asha", "Nair", "same@example.test", "Female", "Kochi A", "", "", ""));
        assertThat(problems(upload(hrA, mineToo).andReturn().getResponse().getContentAsString())).isEmpty();
        assertThat(count(companyB)).isEqualTo(2);
    }

    // ----- export -----

    @Test
    void theExportHasTheImportColumnsFiltersAndSkipsSensitiveValues() throws Exception {
        var one = employee(hrA, "Asha", "Nair");
        var two = employee(hrA, "Ravi", "Kumar");
        job(hrA, one, "ACTIVE", a.kochi);
        job(hrA, two, "ON_NOTICE", a.pune);
        var file = export(hrA, "");
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(file))) {
            var head = new ArrayList<String>();
            book.getSheetAt(0).getRow(0).forEach(cell -> head.add(cell.getStringCellValue()));
            assertThat(head).containsAll(HEADERS).contains("Employee number");
            assertThat(head).noneMatch(h -> h.toLowerCase().contains("pay") || h.toLowerCase().contains("bank")
                    || h.toLowerCase().contains("aadhaar") || h.toLowerCase().contains("pan") || h.toLowerCase().contains("salary"));
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(2);
        }
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(export(hrA, "&f.branch=" + a.pune)))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(1);
        }
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(export(hrA, "&f.status=ACTIVE&f.search=asha")))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(1);
        }
        assertThat(audited(companyA, "Exported report")).isGreaterThan(0);
    }

    @Test
    void anExportShowsOnlyThePeopleTheRoleReachesAndNeedsTheViewPermission() throws Exception {
        var one = employee(hrA, "Asha", "Nair");
        var two = employee(hrA, "Ravi", "Kumar");
        job(hrA, one, "ACTIVE", a.kochi);
        job(hrA, two, "ACTIVE", a.pune);
        var local = person(companyA, false);
        assign(companyA, adminA, local, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(a.kochi)));
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(export(local, "")))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(1);
        }
        var nobody = person(companyA, false);
        mvc.perform(get("/api/v1/reports/employees/export?format=xlsx").cookie(nobody.session())).andExpect(status().isForbidden());
        // Another company's department id is not an allowed choice.
        mvc.perform(get("/api/v1/reports/employees/export?format=xlsx&f.department=" + b.care).cookie(hrA.session()))
                .andExpect(status().isBadRequest());
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(export(adminB, "")))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(0);
        }
    }

    @Test
    void aDownloadedFileHasEveryColumnTheImportNeeds() throws Exception {
        var one = employee(hrA, "Asha", "Nair");
        job(hrA, one, "ACTIVE", a.kochi);
        var file = export(hrA, "");
        // Every column the import needs is in the export, so the file is read; the only complaint is that this
        // person was added by hand without a work email, which the import requires.
        var body = upload(hrA, file).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Integer>read(body, "$.rows")).isEqualTo(1);
        assertThat(problems(body)).containsExactly("2|Work email|required");
    }

    // ----- helpers -----

    /** A data row with the columns that matter in these tests; the rest are filled so the row is valid. */
    private List<String> row(String first, String last, String email, String gender, String branch, String manager,
            String probation, String confirmation) {
        var values = new ArrayList<String>(java.util.Collections.nCopies(HEADERS.size(), ""));
        values.set(0, first);
        values.set(2, last);
        values.set(3, email);
        values.set(5, "1990-04-12");
        values.set(6, gender);
        values.set(7, "+91 98765 43210");
        values.set(12, TODAY.minusYears(2).toString());
        values.set(13, "Nurse");
        values.set(14, "Care");
        values.set(15, branch);
        values.set(16, "Permanent");
        values.set(20, manager);
        values.set(21, probation);
        values.set(22, confirmation);
        return values;
    }

    private List<String> row(String only) {
        var values = new ArrayList<String>(java.util.Collections.nCopies(HEADERS.size(), ""));
        values.set(0, only);
        return values;
    }

    @SafeVarargs
    private static byte[] sheet(List<String>... rows) {
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            var data = book.createSheet("Data");
            var head = data.createRow(0);
            for (var c = 0; c < HEADERS.size(); c++) {
                head.createCell(c).setCellValue(HEADERS.get(c));
            }
            for (var r = 0; r < rows.length; r++) {
                var line = data.createRow(r + 1);
                for (var c = 0; c < rows[r].size(); c++) {
                    if (!rows[r].get(c).isEmpty()) {
                        line.createCell(c).setCellValue(rows[r].get(c));
                    }
                }
            }
            book.write(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private ResultActions upload(Person who, byte[] bytes) throws Exception {
        return mvc.perform(multipart(IMPORTS + "/employees/check")
                .file(new MockMultipartFile("file", "employees.xlsx", "application/octet-stream", bytes))
                .cookie(who.session()).with(csrf()));
    }

    /** "row|column|code" for each problem found. */
    private static List<String> problems(String body) {
        var out = new ArrayList<String>();
        var rows = JsonPath.<List<Integer>>read(body, "$.issues[*].row");
        var columns = JsonPath.<List<Object>>read(body, "$.issues[*].column");
        var codes = JsonPath.<List<String>>read(body, "$.issues[*].code");
        for (var i = 0; i < rows.size(); i++) {
            out.add(rows.get(i) + "|" + columns.get(i) + "|" + codes.get(i));
        }
        return out;
    }

    private byte[] export(Person who, String query) throws Exception {
        return mvc.perform(get("/api/v1/reports/employees/export?format=xlsx" + query).cookie(who.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    private int count(UUID company) {
        return asCompany(company, () -> (int) employees.count());
    }

    private int audited(UUID company, String text) {
        var jdbc = new JdbcTemplate(dataSource);
        return asCompany(company, () -> jdbc.queryForObject(
                "select count(*) from audit_events where summary like ?", Integer.class, text + "%"));
    }

    private String number(UUID company, String employeeId) {
        return asCompany(company, () -> employees.findById(UUID.fromString(employeeId)).orElseThrow().getEmployeeNumber());
    }

    private String employee(Person who, String first, String last) throws Exception {
        return JsonPath.read(send(who, post(API), "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"1990-04-12\","
                + "\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void job(Person who, String employeeId, String status) throws Exception {
        job(who, employeeId, status, a.kochi);
    }

    private void job(Person who, String employeeId, String status, String branch) throws Exception {
        send(who, post(API + "/" + employeeId + "/job"), "{\"effectiveFrom\":\"" + TODAY.minusDays(30) + "\",\"dateOfJoining\":\""
                + TODAY.minusDays(30) + "\",\"designationId\":\"" + a.nurse + "\",\"departmentId\":\"" + a.care + "\",\"locationId\":\""
                + branch + "\",\"employmentTypeId\":\"" + a.permanent + "\",\"employmentStatus\":\"" + status + "\"}")
                .andExpect(status().isNoContent());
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

package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.sql.DataSource;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Step 1.7: letter templates, signing details, making one letter or many, numbering, the saved document, the
 * download, email, who may do what, and company isolation. Own application context, like the other employee tests.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=letters")
class LettersApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String TEMPLATES = "/api/v1/letter-templates";
    static final String LETTERS = "/api/v1/letters";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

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
    Person managerA;   // HR manager: makes letters and edits the wording
    Person hrA;        // HR executive: makes letters only
    Person payrollA;   // no letter rights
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

    // ----- templates -----

    @Test
    void everyCompanyStartsWithSampleWordingForTheFiveLettersAndOnlyManagersChangeIt() throws Exception {
        var list = mvcGet(hrA, TEMPLATES);
        assertThat(JsonPath.<List<String>>read(list, "$[*].kind")).containsExactly("APPOINTMENT", "AGREEMENT",
                "EXPERIENCE", "NOC", "APPRECIATION");
        assertThat(JsonPath.<List<String>>read(list, "$[*].name")).allMatch(n -> n.contains("SAMPLE"));
        assertThat(JsonPath.<List<Integer>>read(list, "$[*].templateVersion")).containsOnly(1);
        assertThat(JsonPath.<List<Boolean>>read(list, "$[*].canEdit")).containsOnly(false);
        assertThat(JsonPath.<List<Boolean>>read(mvcGet(managerA, TEMPLATES), "$[*].canEdit")).containsOnly(true);
        // Salary is not a field.
        assertThat(JsonPath.<List<String>>read(list, "$[0].fields")).contains("employee.name", "letter.number", "extra.pay")
                .noneMatch(f -> f.contains("salary") || f.contains("pay.") || f.contains("ctc"));
        send(hrA, put(TEMPLATES + "/NOC"), "{\"version\":0,\"name\":\"x\",\"body\":\"x\"}").andExpect(status().isForbidden());
        mvc.perform(get(TEMPLATES).cookie(payrollA.session())).andExpect(status().isForbidden());
    }

    @Test
    void savingWordingMakesANewVersionAndBadFieldsBracesOrScriptsAreRefused() throws Exception {
        var version = JsonPath.<Integer>read(mvcGet(managerA, TEMPLATES), "$[3].version");
        send(managerA, put(TEMPLATES + "/NOC"), body(version, "NOC", "Hello {{employee.salary}}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.field")).andExpect(jsonPath("$.field").value("employee.salary"));
        send(managerA, put(TEMPLATES + "/NOC"), body(version, "NOC", "Hello {{employee.name")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.braces"));
        send(managerA, put(TEMPLATES + "/NOC"), body(version, "NOC", "മലയാളം {{employee.name}}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.script"));
        // The extra of another kind is not allowed here.
        send(managerA, put(TEMPLATES + "/NOC"), body(version, "NOC", "{{extra.message}}")).andExpect(status().isBadRequest());
        send(managerA, put(TEMPLATES + "/NOC"), body(version, "NOC", "# NOC\n\nRef {{letter.number}}\n\nFor {{employee.name}}: {{extra.purpose}}"))
                .andExpect(status().isNoContent());
        var after = mvcGet(managerA, TEMPLATES);
        assertThat(JsonPath.<Integer>read(after, "$[3].templateVersion")).isEqualTo(2);
        assertThat(JsonPath.<String>read(after, "$[3].name")).isEqualTo("NOC");
        // The same (old) version again is a conflict.
        send(managerA, put(TEMPLATES + "/NOC"), body(version, "NOC", "Again {{employee.name}}")).andExpect(status().isConflict());
        // The earlier version is kept.
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(asCompany(companyA, () -> jdbc.queryForObject("select count(*) from letter_template_versions v join letter_templates t on t.id = v.template_id where t.kind = 'NOC'", Integer.class))).isEqualTo(2);
    }

    @Test
    void theWordingCanBePreviewedWithAMadeUpPersonAndNothingIsSaved() throws Exception {
        var pdf = mvc.perform(post(TEMPLATES + "/EXPERIENCE/preview").cookie(managerA.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Hello {{employee.name}} from {{company.name}}\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(text(pdf)).contains("Hello Asha Varma from Sample Company Pvt Ltd");
        assertThat(JsonPath.<Integer>read(mvcGet(managerA, TEMPLATES), "$[2].templateVersion")).isEqualTo(1);
        send(hrA, post(TEMPLATES + "/EXPERIENCE/preview"), "{\"body\":\"x\"}").andExpect(status().isForbidden());
    }

    // ----- making letters -----

    @Test
    void anAppointmentLetterGetsANumberAPdfAndAVerifiedDocumentOnTheEmployeesTab() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", null);
        var made = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\",\"extras\":{\"pay\":\"INR 50,000 a month\"}}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var year = TODAY.getYear();
        assertThat(JsonPath.<String>read(made, "$.reference")).isEqualTo("APT/" + year + "/0001");
        var second = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(second, "$.reference")).isEqualTo("APT/" + year + "/0002");
        // Another kind has its own counter.
        var noc = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"NOC\",\"extras\":{\"purpose\":\"a visa application\"}}")
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(noc, "$.reference")).isEqualTo("NOC/" + year + "/0001");

        // The PDF has the person's data, the number, the company, and the pay only where it was typed.
        var file = mvc.perform(get(LETTERS + "/" + JsonPath.read(made, "$.id") + "/file").cookie(hrA.session()))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(file.getContentType()).isEqualTo("application/pdf");
        assertThat(file.getHeader("Content-Disposition")).contains("attachment");
        var first = text(file.getContentAsByteArray());
        assertThat(first).contains("APPOINTMENT LETTER").contains("Asha Nair").contains("Nurse").contains("Care")
                .contains("Kochi A").contains("Alpha Pvt").contains("APT/" + year + "/0001").contains("Pay: INR 50,000 a month");
        var withoutPay = text(mvc.perform(get(LETTERS + "/" + JsonPath.read(second, "$.id") + "/file").cookie(hrA.session()))
                .andReturn().getResponse().getContentAsByteArray());
        assertThat(withoutPay).doesNotContain("Pay:");

        // It is a verified document of the matching type, titled with the number.
        var docs = mvcGet(hrA, API + "/" + person + "/documents");
        assertThat(JsonPath.<List<String>>read(docs, "$.documents[?(@.typeName=='Appointment letters')].status")).containsOnly("VERIFIED").hasSize(2);
        assertThat(JsonPath.<List<String>>read(docs, "$.documents[?(@.typeName=='Appointment letters')].title")).contains("APT/" + year + "/0001");
        assertThat(JsonPath.<List<String>>read(docs, "$.documents[?(@.typeName=='NOC')].fileName")).containsExactly("NOC-" + year + "-0001.pdf");
        // And it is in the list of letters for the person and for the company.
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, API + "/" + person + "/letters"), "$.items[*].reference")).hasSize(3);
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, LETTERS + "?kind=NOC"), "$.total")).isEqualTo(1);
    }

    @Test
    void everyDownloadAndEveryLetterIsInTheAuditLog() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", null);
        var made = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andReturn().getResponse().getContentAsString();
        assertThat(asCompany(companyA, () -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where entity_type = 'Letter' and action = 'CREATE'", Integer.class))).isEqualTo(1);
        var before = audited(companyA, "Viewed letter");
        mvc.perform(get(LETTERS + "/" + JsonPath.read(made, "$.id") + "/file").cookie(hrA.session())).andExpect(status().isOk());
        assertThat(audited(companyA, "Viewed letter")).isEqualTo(before + 1);
    }

    @Test
    void aPreviewIsNotNumberedAndNothingIsKept() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", null);
        var pdf = mvc.perform(post(API + "/" + person + "/letters/preview").cookie(hrA.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"APPOINTMENT\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(text(pdf)).contains("PREVIEW").contains("Asha Nair");
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, LETTERS), "$.total")).isZero();
        var made = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(made, "$.reference")).endsWith("/0001");
        assertThat(JsonPath.<List<?>>read(mvcGet(hrA, API + "/" + person + "/documents"), "$.documents")).hasSize(1);
    }

    @Test
    void requiredValuesDatesAndLengthsAreCheckedAndNothingIsNumberedOnAFailure() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", null);
        send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"EXPERIENCE\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.extra")).andExpect(jsonPath("$.field").value("lastWorkingDay"));
        send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"EXPERIENCE\",\"extras\":{\"lastWorkingDay\":\"31/03/2027\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("lastWorkingDay"));
        send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"NOC\",\"extras\":{\"purpose\":\"" + "x".repeat(301) + "\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("purpose"));
        send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPRECIATION\",\"extras\":{\"message\":\"പ്രശംസ\"}}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("letter.script"));
        var ok = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"EXPERIENCE\",\"extras\":{\"lastWorkingDay\":\"2027-03-31\"}}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(ok, "$.reference")).isEqualTo("EXP/" + TODAY.getYear() + "/0001");
        var pdf = text(mvc.perform(get(LETTERS + "/" + JsonPath.read(ok, "$.id") + "/file").cookie(hrA.session()))
                .andReturn().getResponse().getContentAsByteArray());
        assertThat(pdf).contains("31/03/2027"); // the company's date format
    }

    @Test
    void aPersonWithoutAJobHasNoLegalCompanyToWriteOnSoNoLetterIsMade() throws Exception {
        var person = employee(hrA, "Asha", "Nair", null);
        send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.no-job"));
    }

    @Test
    void theSignerNameTitleAndPicturesAreSetPerLegalCompanyAndAppearOnTheLetter() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", null);
        var all = mvcGet(managerA, "/api/v1/letter-signing");
        assertThat(JsonPath.<List<String>>read(all, "$[*].legalEntityName")).containsExactly("Alpha Pvt");
        assertThat(JsonPath.<Boolean>read(all, "$[0].hasSignature")).isFalse();
        send(managerA, put("/api/v1/letter-signing/" + a.entity), "{\"signerName\":\"R. Menon\",\"signerTitle\":\"HR Manager\"}")
                .andExpect(status().isNoContent());
        mvc.perform(multipart("/api/v1/letter-signing/" + a.entity + "/signature")
                .file(new MockMultipartFile("file", "sign.png", "image/png", png())).cookie(managerA.session()).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(multipart("/api/v1/letter-signing/" + a.entity + "/stamp")
                .file(new MockMultipartFile("file", "stamp.png", "image/png", png(60))).cookie(managerA.session()).with(csrf()))
                .andExpect(status().isNoContent());
        // Not a picture, and a picture that is a web page in disguise.
        mvc.perform(multipart("/api/v1/letter-signing/" + a.entity + "/stamp")
                .file(new MockMultipartFile("file", "stamp.png", "image/png", "<html>".getBytes())).cookie(managerA.session()).with(csrf()))
                .andExpect(status().isBadRequest());
        var now = mvcGet(managerA, "/api/v1/letter-signing");
        assertThat(JsonPath.<Boolean>read(now, "$[0].hasSignature")).isTrue();
        assertThat(JsonPath.<Boolean>read(now, "$[0].hasStamp")).isTrue();
        assertThat(mvc.perform(get("/api/v1/letter-signing/" + a.entity + "/signature").cookie(managerA.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).isEqualTo(png());
        var made = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andReturn().getResponse().getContentAsString();
        var pdf = mvc.perform(get(LETTERS + "/" + JsonPath.read(made, "$.id") + "/file").cookie(hrA.session()))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(text(pdf)).contains("R. Menon").contains("HR Manager");
        try (var doc = PDDocument.load(pdf)) {
            var images = 0;
            for (var name : doc.getPage(0).getResources().getXObjectNames()) {
                images++;
            }
            assertThat(images).isEqualTo(2); // signature and stamp
        }
        // HR executives cannot change who signs.
        send(hrA, put("/api/v1/letter-signing/" + a.entity), "{\"signerName\":\"x\"}").andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/letter-signing/" + a.entity + "/stamp").cookie(managerA.session()).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(JsonPath.<Boolean>read(mvcGet(managerA, "/api/v1/letter-signing"), "$[0].hasStamp")).isFalse();
    }

    @Test
    void savingTheSignerAndAddingBothPicturesAtTheSameMomentKeepsAllThree() throws Exception {
        // The first time there is no signing record yet, the second time there is; several companies, to meet the bad timing.
        for (var round = 0; round < 6; round++) {
            var entity = created(adminA, ORG + "/legal-entities", "{\"name\":\"Together " + round
                    + "\",\"countryCode\":\"IN\",\"currency\":\"INR\",\"fiscalYearStartMonth\":4,\"registrations\":{\"PAN\":\"AAAAA0000A\",\"TAN\":\"\"}}");
            var url = "/api/v1/letter-signing/" + entity;
            assertThat(together(
                    put(url).contentType(MediaType.APPLICATION_JSON).content("{\"signerName\":\"R. Menon\",\"signerTitle\":\"HR Manager\"}"),
                    pictureOf(url + "/signature"), pictureOf(url + "/stamp"))).as("first time").containsOnly(204);
            var row = "$[?(@.legalEntityId=='" + entity + "')]";
            var now = mvcGet(managerA, "/api/v1/letter-signing");
            assertThat(JsonPath.<List<String>>read(now, row + ".signerName")).containsExactly("R. Menon");
            assertThat(JsonPath.<List<Boolean>>read(now, row + ".hasSignature")).containsExactly(true);
            assertThat(JsonPath.<List<Boolean>>read(now, row + ".hasStamp")).containsExactly(true);
            assertThat(together(pictureOf(url + "/signature"), delete(url + "/stamp"))).as("later").containsOnly(204);
            now = mvcGet(managerA, "/api/v1/letter-signing");
            assertThat(JsonPath.<List<Boolean>>read(now, row + ".hasSignature")).containsExactly(true);
            assertThat(JsonPath.<List<Boolean>>read(now, row + ".hasStamp")).containsExactly(false);
        }
    }

    private static AbstractMockHttpServletRequestBuilder<?> pictureOf(String url) throws Exception {
        return multipart(url).file(new MockMultipartFile("file", "picture.png", "image/png", png()));
    }

    /** Sends the HR manager's requests at the same moment; the status of each, 500 when it broke. */
    private List<Integer> together(AbstractMockHttpServletRequestBuilder<?>... requests) throws Exception {
        var start = new CyclicBarrier(requests.length);
        try (var pool = Executors.newFixedThreadPool(requests.length)) {
            var sent = Stream.of(requests).map(request -> pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                try {
                    return mvc.perform(request.cookie(managerA.session()).with(csrf())).andReturn().getResponse().getStatus();
                } catch (ServletException e) {
                    return 500;
                }
            })).toList();
            var statuses = new ArrayList<Integer>();
            for (var one : sent) {
                statuses.add(one.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        }
    }

    @Test
    void aLetterCanBeEmailedAndAFailedEmailDoesNotLoseTheLetter() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", "asha@example.test");
        var sent = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\",\"email\":true}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(sent, "$.emailed")).isTrue();
        verify(mail).sendWithAttachment(org.mockito.ArgumentMatchers.eq("asha@example.test"), anyString(), anyString(),
                org.mockito.ArgumentMatchers.endsWith(".pdf"), any(), org.mockito.ArgumentMatchers.eq("application/pdf"));
        doThrow(new RuntimeException("mail is down")).when(mail).sendWithAttachment(anyString(), anyString(), anyString(), anyString(), any(), anyString());
        var failed = send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\",\"email\":true}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(failed, "$.emailed")).isFalse();
        assertThat(JsonPath.<Boolean>read(failed, "$.emailFailed")).isTrue();
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, LETTERS), "$.total")).isEqualTo(2);
        // Not asked for: nothing is sent.
        var quiet = employeeWithJob(hrA, "Ben", "Roy", "ben@example.test");
        send(hrA, post(API + "/" + quiet + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andExpect(status().isOk());
        verify(mail, never()).sendWithAttachment(org.mockito.ArgumentMatchers.eq("ben@example.test"), anyString(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void severalLettersAtOnceReportEachPersonAndOneFailureDoesNotStopTheRest() throws Exception {
        var one = employeeWithJob(hrA, "Asha", "Nair", null);
        var two = employeeWithJob(hrA, "Ben", "Roy", null);
        var noJob = employee(hrA, "Cara", "Das", null);
        var result = send(hrA, post(LETTERS + "/bulk"), "{\"kind\":\"APPRECIATION\",\"employeeIds\":[\"" + one + "\",\"" + noJob + "\",\"" + two
                + "\"],\"extras\":{\"message\":\"Thank you for the extra shifts.\"}}").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(result, "$[*].ok")).containsExactly(true, false, true);
        assertThat(JsonPath.<String>read(result, "$[1].code")).isEqualTo("letter.no-job");
        assertThat(JsonPath.<String>read(result, "$[1].employeeName")).isEqualTo("Cara Das");
        assertThat(JsonPath.<List<String>>read(result, "$[?(@.ok==true)].reference")).containsExactly(
                "APR/" + TODAY.getYear() + "/0001", "APR/" + TODAY.getYear() + "/0002");
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, LETTERS + "?kind=APPRECIATION"), "$.total")).isEqualTo(2);
        // A missing required value fails each person with the same field; an empty list and too many are refused.
        send(hrA, post(LETTERS + "/bulk"), "{\"kind\":\"APPRECIATION\",\"employeeIds\":[\"" + one + "\"]}").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("letter.extra")).andExpect(jsonPath("$[0].field").value("message"));
        send(hrA, post(LETTERS + "/bulk"), "{\"kind\":\"NOC\",\"employeeIds\":[]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.bulk-empty"));
        var many = new StringBuilder();
        for (var i = 0; i < 201; i++) {
            many.append(i == 0 ? "" : ",").append("\"").append(UUID.randomUUID()).append("\"");
        }
        send(hrA, post(LETTERS + "/bulk"), "{\"kind\":\"NOC\",\"employeeIds\":[" + many + "]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("letter.bulk-limit"));
    }

    @Test
    void theLetterListCanBeExportedAndOnlyHolderOfTheRightSeesIt() throws Exception {
        var person = employeeWithJob(hrA, "Asha", "Nair", null);
        send(hrA, post(API + "/" + person + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andExpect(status().isOk());
        var run = mvcGet(hrA, "/api/v1/reports/letters/run");
        assertThat(JsonPath.<List<List<Object>>>read(run, "$.rows")).hasSize(1);
        assertThat(JsonPath.<String>read(run, "$.rows[0][0]")).startsWith("APT/");
        mvc.perform(get("/api/v1/reports/letters/run").cookie(payrollA.session())).andExpect(status().isForbidden());
        mvc.perform(get(LETTERS).cookie(payrollA.session())).andExpect(status().isForbidden());
        mvc.perform(post(API + "/" + person + "/letters").cookie(payrollA.session()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"APPOINTMENT\"}")).andExpect(status().isForbidden());
    }

    // ----- other companies -----

    @Test
    void companyBCannotSeeMakeOrDownloadCompanyAsLettersOrTemplates() throws Exception {
        var alice = employeeWithJob(hrA, "Alice", "Rao", null);
        var made = send(hrA, post(API + "/" + alice + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andReturn().getResponse().getContentAsString();
        var letterId = JsonPath.<String>read(made, "$.id");
        // B sees none of A's letters and cannot download, list or make one for A's person.
        assertThat(JsonPath.<Integer>read(mvcGet(adminB, LETTERS), "$.total")).isZero();
        mvc.perform(get(LETTERS + "/" + letterId + "/file").cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + alice + "/letters").cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, post(API + "/" + alice + "/letters"), "{\"kind\":\"APPOINTMENT\"}").andExpect(status().isNotFound());
        // B's wording is B's own, and B cannot sign for A's legal company.
        send(adminB, put(TEMPLATES + "/NOC"), body(0, "Beta NOC", "Hello {{employee.name}}")).andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(mvcGet(adminA, TEMPLATES), "$[3].name")).doesNotContain("Beta");
        send(adminB, put("/api/v1/letter-signing/" + a.entity), "{\"signerName\":\"Spy\"}").andExpect(status().isNotFound());
        // The tables hold only each company's own rows, and nothing shows outside a company.
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(asCompany(companyB, () -> jdbc.queryForObject("select count(*) from letters", Integer.class))).isZero();
        assertThat(asCompany(companyA, () -> jdbc.queryForObject("select count(*) from letters", Integer.class))).isEqualTo(1);
        assertThat(asCompany(companyB, () -> jdbc.queryForObject("select count(*) from letter_counters", Integer.class))).isZero();
        assertThat(asCompany(companyB, () -> jdbc.queryForObject("select count(*) from letter_templates", Integer.class))).isEqualTo(1);
        for (var table : List.of("letters", "letter_templates", "letter_template_versions", "letter_counters", "letter_signing")) {
            assertThat(jdbc.queryForObject("select count(*) from " + table, Integer.class)).as(table).isZero();
        }
    }

    // ----- helpers -----

    private static String body(long version, String name, String text) {
        return "{\"version\":" + version + ",\"name\":\"" + name + "\",\"body\":" + "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"" + "}";
    }

    /** All the words printed on the first page of a PDF. */
    private static String text(byte[] pdf) throws Exception {
        try (var doc = PDDocument.load(pdf)) {
            return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }

    private static byte[] png() throws Exception {
        return png(40);
    }

    private static byte[] png(int width) throws Exception {
        var image = new BufferedImage(width, 20, BufferedImage.TYPE_INT_RGB);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private String employeeWithJob(Person who, String first, String last, String workEmail) throws Exception {
        var id = employee(who, first, last, workEmail);
        job(who, id, "ACTIVE", a.kochi);
        return id;
    }

    private int audited(UUID company, String text) {
        var jdbc = new JdbcTemplate(dataSource);
        return asCompany(company, () -> jdbc.queryForObject(
                "select count(*) from audit_events where summary like ?", Integer.class, text + "%"));
    }

    private String employee(Person who, String first, String last, String workEmail) throws Exception {
        return JsonPath.read(send(who, post(API), "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"dateOfBirth\":\"1990-04-12\","
                + "\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"" + (workEmail == null ? "" : ",\"workEmail\":\"" + workEmail + "\"") + "}").andExpect(status().isCreated())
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

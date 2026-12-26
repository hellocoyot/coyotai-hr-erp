package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.dataio.ImportKind;
import ai.coyot.hr.dataio.SheetWriter;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.organization.application.DepartmentService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@Import(ImportsApiTest.Kinds.class)
class ImportsApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/imports";

    /** A made-up kind whose apply saves one record and then fails, to show that nothing is kept. */
    @TestConfiguration
    static class Kinds {
        @Bean
        ImportKind boom(DepartmentService departments) {
            return new ImportKind() {
                public String code() { return "test.boom"; }
                public String label() { return "Boom"; }
                public Permission permission() { return Permission.ORGANIZATION_EDIT; }
                public List<Column> columns() { return List.of(new Column("Name", true, 50, "")); }
                public Map<String, String> example() { return Map.of(); }
                public void check(List<Row> rows, Issues issues) { }
                public Result apply(List<Row> rows, List<Issue> notes) {
                    departments.save(null, null, "Saved then undone", null, null);
                    throw new IllegalStateException("boom");
                }
            };
        }
    }

    record Person(UUID id, Cookie session) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    DepartmentService departments;
    @Autowired
    ai.coyot.hr.dataio.Imports imports;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminA2;
    Person adminB;
    Person plainA;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminA2 = person(companyA, true);
        adminB = person(companyB, true);
        plainA = person(companyA, false);
    }

    // ----- who may -----

    @Test
    void onlyThoseWhoMayEditCompanySetupSeeAndUseImports() throws Exception {
        mvc.perform(get(API).cookie(adminA.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='departments')].columns[0].name").value("Department"))
                .andExpect(jsonPath("$[?(@.code=='departments')].columns[0].required").value(true));
        mvc.perform(get(API).cookie(plainA.session())).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(API + "/departments/template").cookie(plainA.session())).andExpect(status().isForbidden());
        upload(plainA, "departments", xlsx(List.of("Department"), List.of("A"))).andExpect(status().isForbidden());
        mvc.perform(get(API)).andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/nope/template").cookie(adminA.session())).andExpect(status().isNotFound());
    }

    @Test
    void theTemplateIsAnExcelFileWithTheColumnsAndANotesSheet() throws Exception {
        var bytes = mvc.perform(get(API + "/grades/template").cookie(adminA.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertThat(book.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()).isEqualTo("Grade");
            assertThat(book.getSheetAt(0).getRow(0).getCell(1).getStringCellValue()).isEqualTo("Order");
            assertThat(book.getNumberOfSheets()).isEqualTo(2);
        }
        // A downloaded template can be uploaded as it is, after filling it in.
        upload(adminA, "grades", bytes).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("import.empty"));
    }

    // ----- the happy path -----

    @Test
    void aFileIsCheckedFirstAndOnlyAppliedWhenTheAdminSaysSo() throws Exception {
        var file = xlsx(List.of("Department", "Parent department"),
                List.of("Clinical", ""), List.of("Nursing", "Clinical"), List.of("Pharmacy", "clinical"));
        var checked = upload(adminA, "departments", file).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows").value(3)).andExpect(jsonPath("$.errors").value(0))
                .andExpect(jsonPath("$.canApply").value(true)).andExpect(jsonPath("$.status").value("CHECKED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(departmentNames(companyA)).isEmpty(); // checking saves nothing

        var id = JsonPath.<String>read(checked, "$.id");
        // Someone else cannot apply it.
        mvc.perform(post(API + "/batches/" + id + "/apply").cookie(adminA2.session()).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post(API + "/batches/" + id + "/apply").cookie(adminA.session()).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.added").value(3)).andExpect(jsonPath("$.skipped").value(0));
        assertThat(departmentNames(companyA)).containsExactlyInAnyOrder("Clinical", "Nursing", "Pharmacy");
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(companyA, () -> jdbc.queryForObject("""
                select count(*) from departments c join departments p on p.id = c.parent_id
                where p.name = 'Clinical' and c.name in ('Nursing', 'Pharmacy')""", Integer.class))).isEqualTo(2);

        mvc.perform(post(API + "/batches/" + id + "/apply").cookie(adminA.session()).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("import.already-applied"));
        // The import and each department are in the audit log.
        var log = mvc.perform(get("/api/v1/audit?size=50").cookie(adminA.session())).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].summary")).anyMatch(s -> s != null && s.startsWith("Imported departments from"));
        assertThat(JsonPath.<List<String>>read(log, "$.items[*].entityType")).contains("Department");
    }

    @Test
    void namesThatAlreadyExistAreSkippedAndTheRestIsAdded() throws Exception {
        upload(adminA, "job-titles", xlsx(List.of("Job title"), List.of("Nurse"), List.of("Doctor")));
        var first = upload(adminA, "job-titles", xlsx(List.of("Job title"), List.of("Nurse"), List.of("Doctor"))).andReturn()
                .getResponse().getContentAsString();
        apply(adminA, JsonPath.read(first, "$.id")).andExpect(status().isOk());
        var second = upload(adminA, "job-titles", xlsx(List.of("Job title"), List.of("nurse"), List.of("Pharmacist")))
                .andExpect(jsonPath("$.errors").value(0)).andExpect(jsonPath("$.notes").value(1))
                .andExpect(jsonPath("$.issues[0].code").value("exists")).andExpect(jsonPath("$.issues[0].note").value(true))
                .andExpect(jsonPath("$.issues[0].row").value(2)).andReturn().getResponse().getContentAsString();
        apply(adminA, JsonPath.read(second, "$.id")).andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.skipped").value(1));
    }

    @Test
    void gradesKeepTheirOrderOrGoAtTheEnd() throws Exception {
        var first = upload(adminA, "grades", xlsx(List.of("Grade", "Order"), List.of("G1", "10"), List.of("G2", ""),
                List.of("G3", ""))).andReturn().getResponse().getContentAsString();
        apply(adminA, JsonPath.read(first, "$.id")).andExpect(jsonPath("$.added").value(3));
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(companyA, () -> jdbc.queryForList("select name from grades order by sort_order", String.class)))
                .containsExactly("G2", "G3", "G1"); // blank orders count up from 1, the given 10 stays
        upload(adminA, "grades", xlsx(List.of("Grade", "Order"), List.of("G4", "abc"), List.of("G5", "-1")))
                .andExpect(jsonPath("$.errors").value(2)).andExpect(jsonPath("$.issues[0].code").value("number"))
                .andExpect(jsonPath("$.canApply").value(false));
    }

    // ----- problems, row by row -----

    @Test
    void everyProblemIsReportedWithItsRowAndColumnAndNothingCanBeApplied() throws Exception {
        var long101 = "x".repeat(101);
        var file = xlsx(List.of("Department", "Parent department"),
                List.of("Good", ""),                 // row 2 fine
                List.of("", "Good"),                 // row 3 name missing
                List.of(long101, ""),                // row 4 too long
                List.of("Child", "Nowhere"),         // row 5 parent missing
                List.of("Good", ""));                // row 6 repeated in the file
        var result = upload(adminA, "departments", file).andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").value(4)).andExpect(jsonPath("$.canApply").value(false))
                .andReturn().getResponse().getContentAsString();
        var issues = JsonPath.<List<Map<String, Object>>>read(result, "$.issues");
        assertThat(issues).extracting(i -> i.get("row") + ":" + i.get("column") + ":" + i.get("code")).containsExactly(
                "3:Department:required", "4:Department:too-long", "5:Parent department:parent-missing",
                "6:Department:duplicate-in-file");
        apply(adminA, JsonPath.read(result, "$.id")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("import.changed"));
        assertThat(departmentNames(companyA)).isEmpty();
    }

    @Test
    void aParentMustBeAboveItsChildOrAlreadyExist() throws Exception {
        var file = xlsx(List.of("Department", "Parent department"), List.of("Nursing", "Clinical"), List.of("Clinical", ""));
        upload(adminA, "departments", file).andExpect(jsonPath("$.issues[0].code").value("parent-missing"))
                .andExpect(jsonPath("$.issues[0].row").value(2));
    }

    @Test
    void formulasAreNeverRunAndAreReported() throws Exception {
        var bytes = workbook(sheet -> {
            var head = sheet.createRow(0);
            head.createCell(0).setCellValue("Department");
            var row = sheet.createRow(1);
            row.createCell(0).setCellFormula("1+1");
            sheet.createRow(2).createCell(0).setCellValue("Fine");
        });
        upload(adminA, "departments", bytes).andExpect(jsonPath("$.issues[0].code").value("formula"))
                .andExpect(jsonPath("$.issues[0].row").value(2)).andExpect(jsonPath("$.errors").value(1));
    }

    @Test
    void numbersAndBlankRowsInTheSheetAreHandled() throws Exception {
        var bytes = workbook(sheet -> {
            sheet.createRow(0).createCell(0).setCellValue("Job title");
            sheet.createRow(1).createCell(0).setCellValue(42); // a number where text is expected: read as "42"
            sheet.createRow(2); // empty row: skipped
            sheet.createRow(3).createCell(0).setCellValue("  Padded  ");
        });
        var result = upload(adminA, "job-titles", bytes).andExpect(jsonPath("$.rows").value(2))
                .andReturn().getResponse().getContentAsString();
        apply(adminA, JsonPath.read(result, "$.id")).andExpect(status().isOk());
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(companyA, () -> jdbc.queryForList("select name from designations order by name", String.class)))
                .containsExactly("42", "Padded");
    }

    // ----- whole-file refusals -----

    @Test
    void filesThatAreNotUsableExcelAreRefusedWhole() throws Exception {
        var notExcel = new MockMultipartFile("file", "x.xlsx", "application/octet-stream", "just text".getBytes());
        mvc.perform(multipart(API + "/departments/check").file(notExcel).cookie(adminA.session()).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("file.type"));
        // A zip file that is not a spreadsheet.
        var zip = new ByteArrayOutputStream();
        try (var out = new java.util.zip.ZipOutputStream(zip)) {
            out.putNextEntry(new java.util.zip.ZipEntry("hello.txt"));
            out.write("hello".getBytes());
            out.closeEntry();
        }
        upload(adminA, "departments", zip.toByteArray()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("import.unreadable"));
        // Wrong columns: says which are missing.
        upload(adminA, "departments", xlsx(List.of("Name"), List.of("A"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("import.headers")).andExpect(jsonPath("$.columns").value("Department"));
        // Column names may be in any order and any capitals; extra columns are ignored.
        upload(adminA, "departments", xlsx(List.of("PARENT DEPARTMENT", "extra", "department"), List.of("", "z", "Order test")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.errors").value(0));
        // No unreadable file is kept.
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(companyA, () -> jdbc.queryForObject("select count(*) from stored_files where purpose = 'import' and deleted_at is null",
                Integer.class))).isEqualTo(1);
    }

    @Test
    void tooManyRowsAndTooBigFilesAreRefused() throws Exception {
        var rows = new ArrayList<List<String>>();
        for (var i = 0; i < 5_001; i++) {
            rows.add(List.of("Dept " + i));
        }
        upload(adminA, "job-titles", xlsx(List.of("Job title"), rows.toArray(new List[0])))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("import.too-many-rows"));
        var ok = new ArrayList<List<String>>();
        for (var i = 0; i < 5_000; i++) {
            ok.add(List.of("Title " + i));
        }
        upload(adminA, "job-titles", xlsx(List.of("Job title"), ok.toArray(new List[0]))).andExpect(status().isOk())
                .andExpect(jsonPath("$.rows").value(5000)).andExpect(jsonPath("$.issues.length()").value(0));
        var big = new byte[5 * 1024 * 1024 + 1];
        big[0] = 'P';
        big[1] = 'K';
        big[2] = 3;
        big[3] = 4;
        upload(adminA, "job-titles", big).andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value("file.too-large"));
    }

    @Test
    void onlyTheFirst200ProblemsAreShownButTheCountsAreComplete() throws Exception {
        var rows = new ArrayList<List<String>>();
        for (var i = 0; i < 300; i++) {
            rows.add(List.of(i % 2 == 0 ? "x".repeat(101) : "Name " + i));
        }
        upload(adminA, "job-titles", xlsx(List.of("Job title"), rows.toArray(new List[0])))
                .andExpect(jsonPath("$.errors").value(150)).andExpect(jsonPath("$.rows").value(300));
        var many = new ArrayList<List<String>>();
        for (var i = 0; i < 400; i++) {
            many.add(List.of("y".repeat(101)));
        }
        upload(adminA, "job-titles", xlsx(List.of("Job title"), many.toArray(new List[0])))
                .andExpect(jsonPath("$.errors").value(400)).andExpect(jsonPath("$.issues.length()").value(200));
    }

    // ----- all or nothing, and the data moving underneath -----

    @Test
    void ifApplyFailsHalfwayNothingIsKept() {
        var batch = asUser(adminA, companyA, () -> imports.check("test.boom", "boom.xlsx", xlsx(List.of("Name"), List.of("A"))));
        assertThatThrownBy(() -> asUser(adminA, companyA, () -> imports.apply(batch.id()))).hasMessageContaining("boom");
        assertThat(departmentNames(companyA)).isEmpty();
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(companyA, () -> jdbc.queryForObject("select status from import_batches where id = ?", String.class,
                batch.id()))).isEqualTo("CHECKED");
    }

    @Test
    void theFileIsCheckedAgainWhenAppliedSoChangesInBetweenAreRespected() throws Exception {
        var checked = upload(adminA, "departments", xlsx(List.of("Department"), List.of("Ward"), List.of("Lab"))).andReturn()
                .getResponse().getContentAsString();
        asUser(adminA2, companyA, () -> departments.save(null, null, "Ward", null, null)); // someone adds it meanwhile
        apply(adminA, JsonPath.read(checked, "$.id")).andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.skipped").value(1));
        assertThat(departmentNames(companyA)).containsExactlyInAnyOrder("Ward", "Lab");
    }

    // ----- isolation -----

    @Test
    void importsOfOneCompanyAreInvisibleToAnother() throws Exception {
        var checked = upload(adminA, "job-titles", xlsx(List.of("Job title"), List.of("Secret"))).andReturn().getResponse()
                .getContentAsString();
        var id = JsonPath.<String>read(checked, "$.id");
        mvc.perform(post(API + "/batches/" + id + "/apply").cookie(adminB.session()).with(csrf())).andExpect(status().isNotFound());
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(companyA, () -> jdbc.queryForObject("select count(*) from import_batches where tenant_id = ?",
                Integer.class, companyA))).isPositive();
        inCompany(companyB, () -> {
            assertThat(jdbc.queryForObject("select count(*) from import_batches where tenant_id = ?", Integer.class, companyA)).isZero();
            assertThat(jdbc.update("delete from import_batches where tenant_id = ?", companyA)).isZero();
            return null;
        });
        // The same job title can be imported by both companies.
        var other = upload(adminB, "job-titles", xlsx(List.of("Job title"), List.of("Secret"))).andExpect(jsonPath("$.notes").value(0))
                .andReturn().getResponse().getContentAsString();
        apply(adminB, JsonPath.read(other, "$.id")).andExpect(jsonPath("$.added").value(1));
    }

    // ----- writing files (the export side) -----

    @Test
    void textThatCouldRunAsAFormulaIsMadeSafeInExcelAndCsvFiles() throws Exception {
        for (var danger : List.of("=1+1", "+5", "-5", "@SUM(A1)", "\tx")) {
            assertThat(SheetWriter.safe(danger)).startsWith("'");
        }
        assertThat(SheetWriter.safe("Normal")).isEqualTo("Normal");
        assertThat(SheetWriter.safe("a=b")).isEqualTo("a=b");
        assertThat(SheetWriter.safe(null)).isEmpty();

        var rows = List.<List<Object>>of(List.of("=HYPERLINK(\"http://x\")", 12, "a,b", "say \"hi\""), java.util.Arrays.asList("-", null, true, 1.5));
        var bytes = SheetWriter.xlsx("People", List.of("Name", "Count", "Note", "Quote"), rows);
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Name");
            var first = sheet.getRow(1).getCell(0);
            assertThat(first.getCellType().name()).isEqualTo("STRING"); // text, never a formula
            assertThat(first.getStringCellValue()).startsWith("'=HYPERLINK");
            assertThat(sheet.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(12.0);
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("'-");
            assertThat(sheet.getRow(2).getCell(2).getStringCellValue()).isEqualTo("Yes");
        }
        var csv = new String(SheetWriter.csv(List.of("Name", "Count", "Note", "Quote"), rows), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(csv).startsWith("﻿Name,Count,Note,Quote\r\n");
        assertThat(csv).contains("'=HYPERLINK(\"\"http://x\"\")".replace("\"\"", "\"\"")).contains("12,\"a,b\",\"say \"\"hi\"\"\"");
        assertThat(csv).contains("'-,,Yes,1.5");
    }

    // ----- helpers -----

    private ResultActions upload(Person who, String kind, byte[] bytes) throws Exception {
        return mvc.perform(multipart(API + "/" + kind + "/check")
                .file(new MockMultipartFile("file", "import.xlsx", "application/octet-stream", bytes))
                .cookie(who.session()).with(csrf()));
    }

    private ResultActions apply(Person who, String batchId) throws Exception {
        return mvc.perform(post(API + "/batches/" + batchId + "/apply").cookie(who.session()).with(csrf()));
    }

    @SafeVarargs
    private static byte[] xlsx(List<String> headers, List<String>... rows) {
        return workbook(sheet -> {
            var head = sheet.createRow(0);
            for (var c = 0; c < headers.size(); c++) {
                head.createCell(c).setCellValue(headers.get(c));
            }
            for (var r = 0; r < rows.length; r++) {
                var row = sheet.createRow(r + 1);
                for (var c = 0; c < rows[r].size(); c++) {
                    if (!rows[r].get(c).isEmpty()) {
                        row.createCell(c).setCellValue(rows[r].get(c));
                    }
                }
            }
        });
    }

    private static byte[] workbook(java.util.function.Consumer<org.apache.poi.ss.usermodel.Sheet> fill) {
        try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            fill.accept(book.createSheet("Data"));
            book.write(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private List<String> departmentNames(UUID company) {
        var jdbc = new JdbcTemplate(dataSource);
        return inCompany(company, () -> jdbc.queryForList("select name from departments", String.class));
    }

    private <T> T asUser(Person who, UUID company, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(who.id(), company, Set.of(Permission.ORGANIZATION_EDIT,
                Permission.ORGANIZATION_VIEW), true), work);
    }

    private <T> T inCompany(UUID company, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), () -> transaction.execute(tx -> work.get()));
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "i" + UUID.randomUUID() + "@example.test";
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

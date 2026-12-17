package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.files.MemoryObjectStore;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

class FileStorageTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String LOGO = "/api/v1/company/logo";
    /** The first bytes of a real PNG, then filler. */
    static final byte[] PNG = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4);
    static final byte[] PNG_TWO = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 9, 9, 9, 9);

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
    FileStorage files;
    @Autowired
    MemoryObjectStore store;

    UUID companyA;
    UUID companyB;
    Cookie adminA;
    Cookie adminB;
    Cookie plainA;

    @BeforeEach
    void twoCompanies() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = signedIn(companyA, true);
        adminB = signedIn(companyB, true);
        plainA = signedIn(companyA, false);
    }

    @Test
    void kindsAreDecidedFromTheBytesNotTheName() {
        assertThat(FileKind.detect(PNG)).isEqualTo(FileKind.PNG);
        assertThat(FileKind.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0))).isEqualTo(FileKind.JPEG);
        assertThat(FileKind.detect("RIFF....WEBPxx".getBytes())).isEqualTo(FileKind.WEBP);
        assertThat(FileKind.detect("%PDF-1.7".getBytes())).isEqualTo(FileKind.PDF);
        assertThat(FileKind.detect(bytes('P', 'K', 3, 4, 0))).isEqualTo(FileKind.ZIP);
        assertThat(FileKind.detect("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes())).isNull();
        assertThat(FileKind.detect("MZ program".getBytes())).isNull();
        assertThat(FileKind.detect(new byte[0])).isNull();
    }

    @Test
    void aLogoCanBeUploadedShownReplacedAndRemoved() throws Exception {
        mvc.perform(get(LOGO).cookie(plainA)).andExpect(status().isNotFound());
        upload(adminA, "logo.png", PNG).andExpect(status().isNoContent());
        // Every member can see it, and the settings say so.
        mvc.perform(get(LOGO).cookie(plainA)).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andExpect(content().bytes(PNG));
        var settings = mvc.perform(get("/api/v1/company/settings").cookie(plainA)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(settings).contains("\"logoId\":\"");
        var before = store.count();

        upload(adminA, "new.png", PNG_TWO).andExpect(status().isNoContent());
        mvc.perform(get(LOGO).cookie(plainA)).andExpect(content().bytes(PNG_TWO));
        assertThat(store.count()).as("the old logo's bytes are erased").isEqualTo(before);

        mvc.perform(delete(LOGO).cookie(adminA).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(LOGO).cookie(plainA)).andExpect(status().isNotFound());
        assertThat(store.count()).isEqualTo(before - 1);
        // The record of the file stays, marked removed.
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(asCompany(companyA, () -> jdbc.queryForObject(
                "select count(*) from stored_files where deleted_at is not null", Integer.class))).isEqualTo(2);
    }

    @Test
    void settingsStillSaveAfterTheLogoChanges() throws Exception {
        mvc.perform(post("/api/v1/company/checklist/hidden").cookie(adminA).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":true}")).andExpect(status().isNoContent());
        upload(adminA, "logo.png", PNG).andExpect(status().isNoContent());
        // The logo is not part of the settings form, so its version is untouched.
        mvc.perform(get("/api/v1/company/settings").cookie(adminA)).andExpect(jsonPath("$.logoId").isNotEmpty());
    }

    @Test
    void onlyThoseWhoMayEditCompanySetupCanChangeTheLogo() throws Exception {
        upload(plainA, "logo.png", PNG).andExpect(status().isForbidden());
        upload(adminA, "logo.png", PNG).andExpect(status().isNoContent());
        mvc.perform(delete(LOGO).cookie(plainA).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get(LOGO)).andExpect(status().isUnauthorized());
        mvc.perform(multipart(LOGO).file(new MockMultipartFile("file", "x.png", "image/png", PNG)).with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void badFilesAreRefusedBeforeAnythingIsStored() throws Exception {
        var before = store.count();
        // A program renamed to .png
        upload(adminA, "logo.png", "MZ not an image".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file.type"));
        // SVG can carry scripts
        upload(adminA, "logo.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script/></svg>".getBytes())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("file.type"));
        // A PDF is a real kind of file, but not an allowed logo
        upload(adminA, "logo.pdf", "%PDF-1.7 x".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file.type"));
        upload(adminA, "empty.png", new byte[0]).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file.empty"));
        var big = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        upload(adminA, "big.png", big).andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value("file.too-large"));
        assertThat(store.count()).isEqualTo(before);
    }

    @Test
    void oneCompanyCannotReadChangeOrDeleteAnotherCompaniesFiles() throws Exception {
        upload(adminB, "logo.png", PNG_TWO).andExpect(status().isNoContent());
        upload(adminA, "logo.png", PNG).andExpect(status().isNoContent());
        // Through the API each company sees only its own logo.
        mvc.perform(get(LOGO).cookie(adminA)).andExpect(content().bytes(PNG));
        mvc.perform(get(LOGO).cookie(adminB)).andExpect(content().bytes(PNG_TWO));

        var jdbc = new JdbcTemplate(dataSource);
        var idOfB = asCompany(companyB, () -> jdbc.queryForObject(
                "select id from stored_files where tenant_id = ?", UUID.class, companyB));
        // Through the service: company A cannot read or remove B's file by its id.
        asCompany(companyA, () -> {
            assertThat(files.read(idOfB)).isEmpty();
            files.delete(idOfB);
            assertThat(jdbc.queryForObject("select count(*) from stored_files where tenant_id = ?",
                    Integer.class, companyB)).isZero();
            assertThat(jdbc.update("delete from stored_files where tenant_id = ?", companyB)).isZero();
            assertThat(jdbc.update("update stored_files set purpose = 'x' where tenant_id = ?", companyB)).isZero();
            return null;
        });
        asCompany(companyB, () -> {
            assertThat(files.read(idOfB)).isPresent();
            return null;
        });
        // Files are kept under the company's own folder.
        assertThat(asCompany(companyB, () -> jdbc.queryForObject(
                "select storage_key from stored_files where tenant_id = ?", String.class, companyB)))
                .startsWith("tenants/" + companyB + "/");
    }

    @Test
    void savingAndRemovingFilesIsWrittenToTheAuditLog() throws Exception {
        upload(adminA, "logo.png", PNG).andExpect(status().isNoContent());
        mvc.perform(delete(LOGO).cookie(adminA).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/audit?entityType=File").cookie(adminA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void theServiceChecksTheAllowedKindsAndTheSize() {
        asCompany(companyA, () -> {
            var saved = files.save("test", "../../etc/pass\"wd.pdf", "%PDF-1.7 hello".getBytes(),
                    Set.of(FileKind.PDF), 100);
            assertThat(saved.fileName()).doesNotContain("/").doesNotContain("\"");
            assertThat(saved.contentType()).isEqualTo("application/pdf");
            org.junit.jupiter.api.Assertions.assertThrows(ai.coyot.hr.files.FileException.class,
                    () -> files.save("test", "a.pdf", "%PDF-1.7 hello".getBytes(), Set.of(FileKind.PNG), 100));
            org.junit.jupiter.api.Assertions.assertThrows(ai.coyot.hr.files.FileException.class,
                    () -> files.save("test", "a.pdf", "%PDF-1.7 hello".getBytes(), Set.of(FileKind.PDF), 5));
            return null;
        });
    }

    private org.springframework.test.web.servlet.ResultActions upload(Cookie session, String name, byte[] data)
            throws Exception {
        return mvc.perform(multipart(LOGO).file(new MockMultipartFile("file", name, "image/png", data))
                .cookie(session).with(csrf()));
    }

    private <T> T asCompany(UUID companyId, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, companyId),
                () -> transaction.execute(tx -> work.get()));
    }

    private static byte[] bytes(int... values) {
        var out = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    private Cookie signedIn(UUID company, boolean companyAdmin) throws Exception {
        var email = "f" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        companies.addMember(company, users.save(user).getId(), companyAdmin, null);
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}

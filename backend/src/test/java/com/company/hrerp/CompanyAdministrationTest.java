package com.company.hrerp;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.Date;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

/**
 * Company profile, audit log, settings, documents and custom fields (V39), against a real PostgreSQL with
 * forced row-level security. Two companies are made through the platform screens, as in real use.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@org.springframework.context.annotation.Import(CompanyAdministrationTest.LoginProviderFixture.class)
class CompanyAdministrationTest {
    static final class FakeLoginProvider implements com.company.hrerp.identity.provisioning.LoginProvider {
        final Map<String, String> subjects = new java.util.concurrent.ConcurrentHashMap<>();
        public boolean enabled() { return true; }
        public String create(NewLogin login) {
            String subject = UUID.randomUUID().toString(); subjects.put(login.username(), subject); return subject;
        }
        public void delete(String subject) {}
        public Optional<ExistingLogin> find(String username) { return Optional.empty(); }
    }
    private static final FakeLoginProvider LOGINS = new FakeLoginProvider();
    @org.springframework.boot.test.context.TestConfiguration static class LoginProviderFixture {
        @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary
        com.company.hrerp.identity.provisioning.LoginProvider fakeLoginProvider() { return LOGINS; }
    }

    private static final String ISSUER = "https://identity.example.test/realms/hrerp";
    private static final UUID EXISTING = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("hrerp_test").withUsername("postgres").withPassword("test-admin-only").withInitScript("bootstrap.sql");
    private static final RSAKey KEY;
    private static final HttpServer JWKS;
    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("test-key").generate();
            JWKS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            JWKS.createContext("/jwks", exchange -> {
                byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) { out.write(body); }
            });
            JWKS.start(); POSTGRES.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", () -> "hrerp_app");
        r.add("spring.datasource.password", () -> "test-runtime-only");
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        r.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        r.add("spring.flyway.user", () -> "hrerp_migrator");
        r.add("spring.flyway.password", () -> "test-migration-only");
        r.add("spring.security.oauth2.client.registration.erp.client-secret", () -> "test-client-only");
        r.add("erp.security.issuer", () -> ISSUER);
        r.add("erp.security.jwk-set-uri", () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/jwks");
        r.add("server.servlet.session.cookie.secure", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();

    private UUID a, b;
    private String adminA, adminB;

    @BeforeAll void seed() throws Exception {
        try (Connection c = admin(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-000000000001','" + ISSUER + "','platform-owner','Platform owner','ACTIVE')");
            s.execute("INSERT INTO platform_admins(user_id,status) VALUES('20000000-0000-0000-0000-000000000001','ACTIVE')");
        }
        String[] first = company("ALPHA"), second = company("BETA");
        a = UUID.fromString(first[0]); adminA = first[1];
        b = UUID.fromString(second[0]); adminB = second[1];
        member(a, "nobody", "TENANT");
        member(a, "staff", "OWN", "ess.document.view");
        member(a, "viewer", "TENANT", "employee.profile.view", "document.view");
    }
    @AfterAll static void stop() { JWKS.stop(0); POSTGRES.stop(); }

    // ---- company profile
    @Test void administratorEditsTheProfileAndOthersCannot() throws Exception {
        JsonNode before = ok(get(url(a, "/organization/profile"), token(adminA)));
        var input = profile("Alpha Trading", before.get("version").asLong());
        assertThat(send("PUT", url(a, "/organization/profile"), token("nobody"), input).statusCode()).isEqualTo(403);
        assertThat(send("PUT", url(a, "/organization/profile"), token(adminB), input).statusCode()).isEqualTo(403);
        JsonNode saved = ok(send("PUT", url(a, "/organization/profile"), token(adminA), input));
        assertThat(saved.get("name").asString()).isEqualTo("Alpha Trading");
        assertThat(saved.get("website").asString()).isEqualTo("https://alpha.example.test");
        assertThat(send("PUT", url(a, "/organization/profile"), token(adminA), input).body()).contains("STALE_RECORD");
        var bad = new LinkedHashMap<>(input); bad.put("version", saved.get("version").asLong()); bad.put("timeZone", "Mars/Olympus");
        assertThat(send("PUT", url(a, "/organization/profile"), token(adminA), bad).body()).contains("PROFILE_VALIDATION_FAILED");
        // The other company is untouched, and the change is in this company's log by field name.
        assertThat(get(url(b, "/organization/profile"), token(adminB)).body()).doesNotContain("Alpha Trading");
        assertThat(get(url(a, "/audit-logs?action=organization.profile.updated"), token(adminA)).body()).contains("changed: name");
        // The database itself refuses a write by a member without organization.manage.
        try (Connection c = runtime(); Statement s = c.createStatement()) {
            bind(c, "nobody", a);
            assertThat(s.executeUpdate("UPDATE organization_profiles SET name='stolen'")).isZero();
            c.rollback();
        }
    }

    @Test void logoMustBeARealSmallImage() throws Exception {
        long version = ok(get(url(b, "/organization/profile"), token(adminB))).get("version").asLong();
        String path = url(b, "/organization/profile/logo");
        assertThat(send("PUT", path, token(adminB), Map.of("base64", b64("not an image".getBytes()), "version", version)).statusCode()).isEqualTo(400);
        assertThat(send("PUT", path, token("nobody"), Map.of("base64", b64(png()), "version", version)).statusCode()).isEqualTo(403);
        JsonNode saved = ok(send("PUT", path, token(adminB), Map.of("base64", b64(png()), "version", version)));
        assertThat(saved.get("logoType").asString()).isEqualTo("image/png");
        var removed = send("DELETE", path + "?version=" + saved.get("version").asLong(), token(adminB), Map.of());
        assertThat(removed.statusCode()).as(removed.body()).isEqualTo(200);
        assertThat(json.readTree(removed.body()).get("logoType").isNull()).isTrue();
    }

    // ---- audit log
    @Test void auditLogIsReadableOnlyWithPermissionAndOnlyForTheOwnCompany() throws Exception {
        ok(send("PUT", url(b, "/configuration/settings"), token(adminB), Map.of("values", Map.of("general.date_format", "YYYY-MM-DD"))));
        JsonNode log = ok(get(url(b, "/audit-logs"), token(adminB)));
        assertThat(log.get("total").asLong()).isPositive();
        assertThat(log.get("items").get(0).get("actor").asString()).isEqualTo("First Admin");
        assertThat(log.get("dateFormat").asString()).isEqualTo("YYYY-MM-DD");
        assertThat(get(url(b, "/audit-logs?from=2000-01-01&to=2000-01-02"), token(adminB)).body()).contains("\"total\":0");
        assertThat(get(url(b, "/audit-logs"), token(adminA)).statusCode()).isEqualTo(403);
        assertThat(get(url(a, "/audit-logs"), token("nobody")).statusCode()).isEqualTo(403);
        try (Connection c = runtime(); Statement s = c.createStatement()) {
            bind(c, "nobody", a);
            assertThat(count(s, "SELECT count(*) FROM audit_logs")).isZero();
            c.rollback();
            bind(c, adminA, a);
            assertThat(count(s, "SELECT count(*) FROM audit_logs WHERE tenant_id='" + b + "'")).isZero();
            assertThatThrownBy(() -> s.executeUpdate("DELETE FROM audit_logs")).isInstanceOf(SQLException.class);
            c.rollback();
            bind(c, adminA, a);
            assertThatThrownBy(() -> s.executeQuery("SELECT * FROM audit_actor_names('" + b + "')")).isInstanceOf(SQLException.class);
            c.rollback();
        }
    }

    // ---- settings
    @Test void settingsAreValidatedEnforcedAndSeparatePerCompany() throws Exception {
        String path = url(a, "/configuration/settings");
        assertThat(get(path, token("nobody")).statusCode()).isEqualTo(403);
        assertThat(send("PUT", path, token(adminA), Map.of("values", Map.of("documents.max_file_kb", "999999"))).body()).contains("SETTING_VALIDATION_FAILED");
        assertThat(send("PUT", path, token(adminA), Map.of("values", Map.of("made.up", "1"))).body()).contains("SETTING_VALIDATION_FAILED");
        ok(send("PUT", path, token(adminA), Map.of("values", Map.of("documents.allowed_types", "png", "documents.max_file_kb", "100"))));
        var refused = send("POST", url(a, "/documents"), token(adminA), upload("Policy", "ADMINS", "policy.pdf", pdf()));
        assertThat(refused.body()).contains("does not allow pdf");
        assertThat(send("POST", url(a, "/documents"), token(adminA), upload("Big", "ADMINS", "big.png", new byte[102401])).body()).contains("at most 100 KB");
        assertThat(ok(get(url(b, "/configuration/settings"), token(adminB))).toString()).doesNotContain("\"value\":\"png\"");
        // Null goes back to the platform default.
        var reset = new HashMap<String, Object>(); reset.put("documents.allowed_types", null); reset.put("documents.max_file_kb", null);
        assertThat(ok(send("PUT", path, token(adminA), Map.of("values", reset))).toString()).contains("pdf,png,jpg", "2048");
    }

    // ---- documents
    @Test void documentsReachOnlyTheRightPeople() throws Exception {
        var shared = ok201(send("POST", url(b, "/documents"), token(adminB), upload("Beta handbook", "EMPLOYEES", "handbook.pdf", pdf())));
        assertThat(shared.get("mediaType").asString()).isEqualTo("application/pdf");
        var forStaff = ok201(send("POST", url(a, "/documents"), token(adminA), upload("Holiday list", "EMPLOYEES", "holidays.png", png())));
        var secret = ok201(send("POST", url(a, "/documents"), token(adminA), upload("Salary bands", "ADMINS", "bands.png", png())));
        String staffId = forStaff.get("id").asString(), secretId = secret.get("id").asString();

        String mine = get(url(a, "/self-service/documents"), token("staff")).body();
        assertThat(mine).contains("Holiday list").doesNotContain("Salary bands", "Beta handbook");
        var file = bytes(url(a, "/self-service/documents/" + staffId + "/file"), token("staff"));
        assertThat(file.statusCode()).isEqualTo(200);
        assertThat(file.body()).isEqualTo(png());
        assertThat(file.headers().firstValue("Content-Disposition").orElse("")).startsWith("attachment");
        assertThat(get(url(a, "/self-service/documents/" + secretId + "/file"), token("staff")).statusCode()).isEqualTo(404);
        assertThat(get(url(a, "/documents"), token("staff")).statusCode()).isEqualTo(403);
        assertThat(get(url(a, "/documents"), token("nobody")).statusCode()).isEqualTo(403);
        assertThat(get(url(a, "/documents"), token("viewer")).body()).contains("Salary bands");
        assertThat(send("POST", url(a, "/documents"), token("viewer"), upload("X", "ADMINS", "x.png", png())).statusCode()).isEqualTo(403);
        // Another company: neither through its own address nor with the other company's document id.
        assertThat(get(url(a, "/documents"), token(adminB)).statusCode()).isEqualTo(403);
        assertThat(get(url(b, "/documents/" + secretId + "/file"), token(adminB)).statusCode()).isEqualTo(404);

        // Archiving removes it from employees but keeps it for administrators.
        ok(send("PUT", url(a, "/documents/" + staffId), token(adminA), Map.of("title", "Holiday list", "category", "HR", "visibility", "EMPLOYEES", "status", "ARCHIVED", "version", 0)));
        assertThat(get(url(a, "/self-service/documents"), token("staff")).body()).doesNotContain("Holiday list");
        assertThat(get(url(a, "/documents"), token(adminA)).body()).contains("Holiday list");

        try (Connection c = runtime(); Statement s = c.createStatement()) {
            bind(c, "staff", a);
            assertThat(count(s, "SELECT count(*) FROM company_documents")).isZero(); // the only shared one is archived
            assertThat(count(s, "SELECT count(*) FROM private_generated_documents WHERE purpose='COMPANY_DOCUMENT'")).isZero();
            c.rollback();
            bind(c, "nobody", a);
            assertThat(count(s, "SELECT count(*) FROM private_generated_documents")).isZero();
            c.rollback();
        }
    }

    @Test void disguisedOrActiveFilesAreRefused() throws Exception {
        for (var bad : List.of(upload("t", "ADMINS", "page.pdf", "<html></html>".getBytes()), upload("t", "ADMINS", "page.html", png()),
                upload("t", "ADMINS", "photo.jpg", png()), upload("t", "ADMINS", "../x.png", png())))
            assertThat(send("POST", url(b, "/documents"), token(adminB), bad).body()).contains("DOCUMENT_INVALID");
    }

    // ---- custom fields
    @Test void customFieldsAreDefinedValidatedAndKeptInsideTheCompany() throws Exception {
        String defs = url(a, "/configuration/custom-fields");
        assertThat(send("POST", defs, token("nobody"), field("tshirt", "DROPDOWN", true, List.of("S", "M"))).statusCode()).isEqualTo(403);
        assertThat(send("POST", defs, token(adminA), field("empty", "DROPDOWN", false, List.of())).statusCode()).isEqualTo(400);
        var size = ok201(send("POST", defs, token(adminA), field("tshirt", "DROPDOWN", true, List.of("S", "M"))));
        ok201(send("POST", defs, token(adminA), field("seat_number", "NUMBER", false, List.of())));
        assertThat(send("POST", defs, token(adminA), field("tshirt", "TEXT", false, List.of())).body()).contains("CUSTOM_FIELD_EXISTS");
        assertThat(send("PUT", defs + "/" + size.get("id").asString(), token(adminA), field("tshirt", "TEXT", false, List.of())).statusCode()).isEqualTo(400);

        var draft = Map.of("requestKey", UUID.randomUUID(), "draft", true, "basic", Map.of("firstName", "Custom", "lastName", "Person"));
        var created = send("POST", url(a, "/employees"), token(adminA), draft);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        String employee = json.readTree(created.body()).get("id").asString();
        String values = url(a, "/employees/" + employee + "/custom-fields");

        assertThat(send("PUT", values, token(adminA), Map.of("values", Map.of("seat_number", "4"))).body()).contains("is required");
        assertThat(send("PUT", values, token(adminA), Map.of("values", Map.of("tshirt", "XXL"))).statusCode()).isEqualTo(400);
        assertThat(send("PUT", values, token(adminA), Map.of("values", Map.of("tshirt", "M", "seat_number", "abc"))).statusCode()).isEqualTo(400);
        assertThat(send("PUT", values, token(adminA), Map.of("values", Map.of("tshirt", "M", "other", "1"))).statusCode()).isEqualTo(400);
        ok(send("PUT", values, token(adminA), Map.of("values", Map.of("tshirt", "M", "seat_number", "42"))));
        assertThat(ok(get(values, token("viewer"))).get("values").get("seat_number").asString()).isEqualTo("42");
        assertThat(send("PUT", values, token("viewer"), Map.of("values", Map.of("tshirt", "S"))).statusCode()).isEqualTo(403);
        assertThat(get(values, token("nobody")).statusCode()).isEqualTo(403);
        assertThat(get(url(b, "/employees/" + employee + "/custom-fields"), token(adminB)).statusCode()).isEqualTo(404);
        assertThat(get(values, token(adminB)).statusCode()).isEqualTo(403);
        assertThat(get(url(b, "/configuration/custom-fields"), token(adminB)).body()).isEqualTo("[]");
        // The log names the fields, never the values.
        assertThat(get(url(a, "/audit-logs?action=employee.custom_fields.updated"), token(adminA)).body()).contains("tshirt").doesNotContain("42\"");
        try (Connection c = runtime(); Statement s = c.createStatement()) {
            bind(c, adminB, b);
            assertThat(count(s, "SELECT count(*) FROM custom_fields")).isZero();
            assertThat(count(s, "SELECT count(*) FROM employee_custom_values")).isZero();
            assertThatThrownBy(() -> s.executeUpdate("INSERT INTO employee_custom_values(tenant_id,employee_id,field_id,value) VALUES('" + a + "','" + employee + "','" + size.get("id").asString() + "','S')")).isInstanceOf(SQLException.class);
            c.rollback();
        }
    }

    // ---- helpers
    private String[] company(String code) throws Exception {
        String email = code.toLowerCase(Locale.ROOT) + ".admin@example.test";
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), Map.of("code", code, "name", code + " Ltd",
                "status", "ACTIVE", "country", "IN", "currency", "INR", "timeZone", "Asia/Kolkata", "adminLogin", "NEW",
                "adminEmail", email, "adminFirstName", "First", "adminLastName", "Admin"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return new String[]{json.readTree(response.body()).get("tenant").get("id").asString(), LOGINS.subjects.get(email)};
    }
    private void member(UUID tenant, String subject, String scope, String... permissions) throws SQLException {
        try (Connection c = admin(); Statement s = c.createStatement()) {
            UUID user = UUID.randomUUID(), membership = UUID.randomUUID(), role = UUID.randomUUID();
            s.execute("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('" + user + "','" + ISSUER + "','" + subject + "','" + subject + "','ACTIVE')");
            s.execute("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('" + membership + "','" + tenant + "','" + user + "','ACTIVE','" + scope + "')");
            if (permissions.length == 0) return;
            s.execute("INSERT INTO roles(id,tenant_id,code,name) VALUES('" + role + "','" + tenant + "','T_" + subject.toUpperCase(Locale.ROOT) + "','" + subject + "')");
            for (String p : permissions) s.execute("INSERT INTO role_permissions(tenant_id,role_id,permission_code) VALUES('" + tenant + "','" + role + "','" + p + "')");
            s.execute("INSERT INTO user_role_assignments(tenant_id,membership_id,role_id) VALUES('" + tenant + "','" + membership + "','" + role + "')");
        }
    }
    private Map<String, Object> profile(String name, long version) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name); body.put("country", "IN"); body.put("currency", "INR"); body.put("timeZone", "Asia/Kolkata");
        body.put("industry", "Trading"); body.put("state", "Kerala"); body.put("address", "1 Test Road"); body.put("email", "office@alpha.example.test");
        body.put("phone", "+91 484 000000"); body.put("website", "https://alpha.example.test"); body.put("defaultLanguage", "en"); body.put("version", version);
        return body;
    }
    private static Map<String, Object> upload(String title, String visibility, String filename, byte[] content) {
        return Map.of("title", title, "category", "HR", "visibility", visibility, "filename", filename, "base64", b64(content));
    }
    private static Map<String, Object> field(String key, String type, boolean required, List<String> options) {
        return Map.of("key", key, "label", key, "type", type, "required", required, "status", "ACTIVE", "options", options,
                "displayOrder", 1, "version", 0);
    }
    private static String b64(byte[] bytes) { return Base64.getEncoder().encodeToString(bytes); }
    private static byte[] png() throws Exception {
        var out = new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
    private static byte[] pdf() throws Exception {
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument(); var out = new ByteArrayOutputStream()) {
            document.addPage(new org.apache.pdfbox.pdmodel.PDPage()); document.save(out); return out.toByteArray();
        }
    }
    private static String url(UUID tenant, String path) { return "/api/v1/tenant/" + tenant + path; }
    private JsonNode ok(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200); return json.readTree(response.body());
    }
    private JsonNode ok201(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201); return json.readTree(response.body());
    }
    private Connection admin() throws SQLException { return DriverManager.getConnection(POSTGRES.getJdbcUrl(), "postgres", "test-admin-only"); }
    private Connection runtime() throws SQLException {
        Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "hrerp_app", "test-runtime-only"); c.setAutoCommit(false); return c;
    }
    private void bind(Connection c, String subject, UUID tenant) throws SQLException {
        try (var s = c.prepareStatement("SELECT set_config('app.issuer',?,true),set_config('app.subject',?,true),set_config('app.tenant_id',?,true)")) {
            s.setString(1, ISSUER); s.setString(2, subject); s.setString(3, tenant.toString()); s.execute();
        }
    }
    private static long count(Statement s, String sql) throws SQLException {
        try (var rows = s.executeQuery(sql)) { rows.next(); return rows.getLong(1); }
    }
    private String base() { return "http://127.0.0.1:" + port; }
    private HttpResponse<byte[]> bytes(String path, String token) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base() + path)).header("Authorization", "Bearer " + token).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }
    private HttpResponse<String> get(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base() + path)).timeout(java.time.Duration.ofSeconds(60));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> send(String method, String path, String token, Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base() + path)).timeout(java.time.Duration.ofSeconds(60)).header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
    private String token(String subject) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(ISSUER).subject(subject).audience("hrerp-api")
                .issueTime(Date.from(Instant.now().minusSeconds(600))).expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(KEY));
        return jwt.serialize();
    }
}

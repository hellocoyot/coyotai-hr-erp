package com.company.hrerp;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import com.company.hrerp.platform.admin.PlatformTenantService;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.Date;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

/** Platform administration and company provisioning (V36), against a real PostgreSQL with forced row-level security. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@org.springframework.context.annotation.Import(PlatformAdministrationTest.LoginProviderFixture.class)
class PlatformAdministrationTest {
    static final class FakeLoginProvider implements com.company.hrerp.identity.provisioning.LoginProvider {
        volatile boolean enabled = true; volatile String forcedSubject = null;
        final List<NewLogin> created = new java.util.concurrent.CopyOnWriteArrayList<>();
        final List<String> deleted = new java.util.concurrent.CopyOnWriteArrayList<>();
        final Set<String> existing = java.util.concurrent.ConcurrentHashMap.newKeySet();
        final Map<String, String> subjects = new java.util.concurrent.ConcurrentHashMap<>();
        public boolean enabled() { return enabled; }
        public String create(NewLogin login) {
            if (!existing.add(login.username())) throw new LoginExistsException();
            String subject = forcedSubject != null ? forcedSubject : UUID.randomUUID().toString();
            created.add(login); subjects.put(login.username(), subject); return subject;
        }
        public void delete(String subject) { deleted.add(subject); }
        /** Logins registered by hand stand for people who already sign in to the system but were created elsewhere. */
        final Map<String, ExistingLogin> preexisting = new java.util.concurrent.ConcurrentHashMap<>();
        final Set<String> disabled = java.util.concurrent.ConcurrentHashMap.newKeySet();
        public Optional<ExistingLogin> find(String username) {
            if (preexisting.containsKey(username)) return Optional.of(preexisting.get(username));
            String subject = subjects.get(username);
            return subject == null ? Optional.empty() : Optional.of(new ExistingLogin(subject, "First", "Admin", !disabled.contains(username)));
        }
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

    @BeforeAll void seed() throws Exception {
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "postgres", "test-admin-only"); Statement s = c.createStatement()) {
            s.execute("INSERT INTO tenants(id,code,name,status,deployment_type) VALUES('" + EXISTING + "','CLIENT_A','Client A','ACTIVE','SHARED')");
            s.execute("INSERT INTO organization_profiles(tenant_id,id,name) VALUES('" + EXISTING + "','30000000-0000-0000-0000-000000000001','Client A private profile')");
            for (String[] u : new String[][]{{"1", "platform-owner", "Platform owner", "ACTIVE"}, {"2", "ordinary", "Ordinary member", "ACTIVE"},
                    {"3", "ex-platform", "Former platform admin", "ACTIVE"}, {"4", "dormant-platform", "Disabled login", "DISABLED"}})
                s.execute("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-00000000000" + u[0] + "','" + ISSUER + "','" + u[1] + "','" + u[2] + "','" + u[3] + "')");
            s.execute("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES(gen_random_uuid(),'" + EXISTING + "','20000000-0000-0000-0000-000000000002','ACTIVE','TENANT')");
            s.execute("INSERT INTO platform_admins(user_id,status) VALUES('20000000-0000-0000-0000-000000000001','ACTIVE'),('20000000-0000-0000-0000-000000000003','DISABLED'),('20000000-0000-0000-0000-000000000004','ACTIVE')");
        }
    }
    @AfterAll static void stop() { JWKS.stop(0); POSTGRES.stop(); }

    // ---- who may use the platform screens
    @Test void everyPlatformRouteNeedsSignIn() throws Exception {
        assertThat(get("/api/v1/platform/me", null).statusCode()).isEqualTo(401);
        assertThat(get("/api/v1/platform/tenants", null).statusCode()).isEqualTo(401);
    }
    @Test void ordinaryMembersAndDisabledPlatformAccountsAreRefusedButMeSaysFalse() throws Exception {
        for (String who : List.of("ordinary", "ex-platform", "dormant-platform", "stranger")) {
            assertThat(get("/api/v1/platform/me", token(who)).body()).as(who).contains("\"platformAdmin\":false");
            var list = get("/api/v1/platform/tenants", token(who));
            assertThat(list.statusCode()).as(who).isEqualTo(403);
            assertThat(list.body()).contains("PLATFORM_ACCESS_DENIED").doesNotContain("CLIENT_A");
            assertThat(send("POST", "/api/v1/platform/tenants", token(who), createBody(newCode())).statusCode()).as(who).isEqualTo(403);
            assertThat(send("PUT", "/api/v1/platform/tenants/" + EXISTING, token(who), updateBody("CLIENT_A", "Hacked", "SUSPENDED", "x", 0)).statusCode()).as(who).isEqualTo(403);
        }
        assertThat(get("/api/v1/platform/me", token("platform-owner")).body()).contains("\"platformAdmin\":true");
    }
    @Test void platformAdministratorIsNotACompanyMember() throws Exception {
        assertThat(get("/api/v1/me/tenants", token("platform-owner")).body()).isEqualTo("[]");
        var profile = get("/api/v1/tenant/" + EXISTING + "/organization/profile", token("platform-owner"));
        assertThat(profile.statusCode()).isEqualTo(403);
        assertThat(profile.body()).doesNotContain("private profile");
    }

    // ---- creating a company
    @Test void platformAdministratorCreatesACompanyWithAWorkingFirstAdministrator() throws Exception {
        String code = newCode(); String email = "Boss." + code.toLowerCase(Locale.ROOT) + "@Example.test";
        int before = LOGINS.created.size();
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), createBody(code, email));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        var created = json.readValue(response.body(), PlatformTenantService.Created.class);
        assertThat(created.tenant().code()).isEqualTo(code);
        assertThat(created.tenant().status()).isEqualTo("TRIAL");
        assertThat(created.tenant().deploymentType()).isEqualTo("SHARED");
        assertThat(created.tenant().country()).isEqualTo("IN");
        assertThat(created.adminLoginName()).isEqualTo(email.toLowerCase(Locale.ROOT));
        assertThat(created.temporaryPassword()).matches("[A-Za-z0-9]{4}(-[A-Za-z0-9]{4}){3}");
        assertThat(LOGINS.created).hasSize(before + 1);
        assertThat(LOGINS.created.getLast().temporaryPassword()).isEqualTo(created.temporaryPassword());
        UUID id = created.tenant().id();
        String subject = LOGINS.subjects.get(created.adminLoginName());

        // The first administrator can sign in, sees only this company, and holds every permission that exists.
        var tenants = get("/api/v1/me/tenants", token(subject));
        assertThat(tenants.body()).contains(code).doesNotContain("CLIENT_A");
        var permissions = get("/api/v1/tenant/" + id + "/access/permissions", token(subject));
        assertThat(permissions.statusCode()).as(permissions.body()).isEqualTo(200);
        assertThat(permissions.body()).contains("access.manage", "employee.account.manage", "organization.manage");
        try (Connection c = admin(); Statement s = c.createStatement()) {
            var all = s.executeQuery("SELECT (SELECT count(*) FROM permissions),(SELECT count(*) FROM role_permissions WHERE tenant_id='" + id + "')");
            all.next(); assertThat(all.getInt(2)).isEqualTo(all.getInt(1)).isPositive();
            var members = s.executeQuery("SELECT count(*) FROM tenant_memberships WHERE tenant_id='" + id + "' AND status='ACTIVE' AND access_scope='TENANT'");
            members.next(); assertThat(members.getInt(1)).isEqualTo(1);
            var role = s.executeQuery("SELECT count(*) FROM user_role_assignments a JOIN roles r ON r.tenant_id=a.tenant_id AND r.id=a.role_id WHERE a.tenant_id='" + id + "' AND r.code='HR_ADMIN'");
            role.next(); assertThat(role.getInt(1)).isEqualTo(1);
        }
        // Company data stays unreachable to the platform administrator and to other companies' people.
        assertThat(get("/api/v1/tenant/" + id + "/access/permissions", token("platform-owner")).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/tenant/" + id + "/organization/profile", token("ordinary")).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/tenant/" + EXISTING + "/organization/profile", token(subject)).statusCode()).isEqualTo(403);
        var profile = get("/api/v1/tenant/" + id + "/organization/profile", token(subject));
        assertThat(profile.statusCode()).as(profile.body()).isEqualTo(200);

        // It appears in the platform list and its history records who created it.
        assertThat(get("/api/v1/platform/tenants", token("platform-owner")).body()).contains(code);
        var detail = json.readValue(get("/api/v1/platform/tenants/" + id, token("platform-owner")).body(), PlatformTenantService.Detail.class);
        assertThat(detail.history()).extracting(PlatformTenantService.Event::action).containsExactly("platform.tenant.created");
        assertThat(detail.history().getFirst().actorName()).isEqualTo("Platform owner");
    }
    @Test void duplicateCodeIsRefusedBeforeAnyLoginIsCreated() throws Exception {
        int before = LOGINS.created.size();
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), createBody("CLIENT_A"));
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(response.body()).contains("TENANT_CODE_EXISTS");
        assertThat(LOGINS.created).hasSize(before);
    }
    @Test void existingLoginEmailIsRefusedAndNothingIsCreated() throws Exception {
        String email = "taken." + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        LOGINS.existing.add(email);
        String code = newCode();
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), createBody(code, email));
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(response.body()).contains("LOGIN_EXISTS");
        assertThat(tenantRows(code)).isZero();
    }
    @Test void databaseFailureRemovesTheLoginAndLeavesNoCompanyBehind() throws Exception {
        String code = newCode();
        LOGINS.forcedSubject = "ordinary"; // a subject that already exists makes the database step fail
        try {
            var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), createBody(code));
            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(response.body()).contains("DATA_CONFLICT").doesNotContain("TENANT_CODE_EXISTS");
        } finally { LOGINS.forcedSubject = null; }
        assertThat(LOGINS.deleted).contains("ordinary");
        assertThat(tenantRows(code)).isZero();
        try (Connection c = admin(); Statement s = c.createStatement()) {
            var rows = s.executeQuery("SELECT count(*) FROM platform_audit_logs WHERE detail LIKE '" + code + "%'");
            rows.next(); assertThat(rows.getInt(1)).isZero();
        }
    }
    @Test void creationNeedsTheSignInSystemToBeConfigured() throws Exception {
        LOGINS.enabled = false;
        try {
            var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), createBody(newCode()));
            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(response.body()).contains("LOGIN_PROVIDER_NOT_CONFIGURED");
        } finally { LOGINS.enabled = true; }
    }
    @Test void invalidCompanyDetailsAreRefused() throws Exception {
        int before = LOGINS.created.size();
        for (Map<String, Object> bad : List.of(
                with(createBody(newCode()), "code", "lower"), with(createBody(newCode()), "code", "1ABC"),
                with(createBody(newCode()), "status", "SUSPENDED"), with(createBody(newCode()), "status", "PROVISIONING"),
                with(createBody(newCode()), "country", "ZZ"), with(createBody(newCode()), "currency", "XQZ"),
                with(createBody(newCode()), "timeZone", "Mars/Olympus"), with(createBody(newCode()), "adminEmail", "not-an-email"),
                with(createBody(newCode()), "name", " "))) {
            var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), bad);
            assertThat(response.statusCode()).as(bad.toString()).isEqualTo(400);
        }
        assertThat(LOGINS.created).hasSize(before);
    }

    // ---- changing a company
    @Test void suspendingNeedsAReasonLocksOutThePeopleAndCanBeUndone() throws Exception {
        String code = newCode(); var created = create(code);
        UUID id = created.tenant().id(); String subject = LOGINS.subjects.get(created.adminLoginName());
        long version = created.tenant().version();
        assertThat(send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(code, "Renamed Co", "SUSPENDED", "", version)).statusCode()).isEqualTo(400);
        assertThat(get("/api/v1/tenant/" + id + "/organization/profile", token(subject)).statusCode()).isEqualTo(200);

        var suspended = send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(code, "Renamed Co", "SUSPENDED", "Unpaid invoice", version));
        assertThat(suspended.statusCode()).as(suspended.body()).isEqualTo(200);
        var detail = json.readValue(suspended.body(), PlatformTenantService.Detail.class);
        assertThat(detail.tenant().status()).isEqualTo("SUSPENDED"); assertThat(detail.tenant().name()).isEqualTo("Renamed Co");
        assertThat(detail.tenant().version()).isEqualTo(version + 1);
        assertThat(detail.history()).extracting(PlatformTenantService.Event::action).contains("platform.tenant.status_changed", "platform.tenant.renamed");
        assertThat(detail.history().stream().map(PlatformTenantService.Event::detail)).anyMatch(d -> d != null && d.contains("Unpaid invoice"));
        // Its people are refused at once; nothing was deleted.
        assertThat(get("/api/v1/tenant/" + id + "/organization/profile", token(subject)).statusCode()).isEqualTo(403);

        var stale = send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(code, "Renamed Co", "ACTIVE", null, version));
        assertThat(stale.statusCode()).isEqualTo(409); assertThat(stale.body()).contains("STALE_RECORD");
        var back = send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(code, "Renamed Co", "ACTIVE", null, version + 1));
        assertThat(back.statusCode()).as(back.body()).isEqualTo(200);
        assertThat(get("/api/v1/tenant/" + id + "/organization/profile", token(subject)).statusCode()).isEqualTo(200);
        assertThat(send("PUT", "/api/v1/platform/tenants/" + UUID.randomUUID(), token("platform-owner"), updateBody("NOBODY", "Nobody", "ACTIVE", null, 0)).statusCode()).isEqualTo(404);
    }
    @Test void provisioningStatusCannotBeSetThroughTheApi() throws Exception {
        var created = create(newCode());
        var response = send("PUT", "/api/v1/platform/tenants/" + created.tenant().id(), token("platform-owner"),
                updateBody(created.tenant().code(), "Any name", "PROVISIONING", null, created.tenant().version()));
        assertThat(response.statusCode()).isEqualTo(400);
    }

    // ---- the database itself refuses what the application would never ask for
    @Test void runtimeAccountCannotWritePlatformTablesOrCallFunctionsAsAnOrdinaryUser() throws Exception {
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "hrerp_app", "test-runtime-only"); Statement s = c.createStatement()) {
            c.setAutoCommit(false);
            bind(c, "ordinary");
            assertThatThrownBy(() -> s.executeQuery("SELECT * FROM platform_tenants()")).hasMessageContaining("Platform access denied");
            c.rollback(); bind(c, "ordinary");
            assertThatThrownBy(() -> s.executeQuery("SELECT platform_create_tenant('HACK','Hack','ACTIVE','IN','INR','Asia/Kolkata','x','X Y',false,gen_random_uuid())")).hasMessageContaining("Platform access denied");
            c.rollback(); bind(c, "ordinary");
            assertThatThrownBy(() -> s.executeQuery("SELECT platform_update_tenant('" + EXISTING + "','CLIENT_A','Hacked','SUSPENDED','x',0,gen_random_uuid())")).hasMessageContaining("Platform access denied");
            c.rollback(); bind(c, "ordinary");
            assertThatThrownBy(() -> s.executeUpdate("INSERT INTO platform_admins(user_id) VALUES('20000000-0000-0000-0000-000000000002')")).hasMessageContaining("permission denied");
            c.rollback(); bind(c, "platform-owner");
            assertThatThrownBy(() -> s.executeUpdate("INSERT INTO tenants(id,code,name,status,deployment_type) VALUES(gen_random_uuid(),'DIRECT','Direct','ACTIVE','SHARED')")).hasMessageContaining("permission denied");
            c.rollback(); bind(c, "platform-owner");
            assertThatThrownBy(() -> s.executeQuery("SELECT * FROM platform_audit_logs")).hasMessageContaining("permission denied");
            c.rollback(); bind(c, "platform-owner");
            assertThatThrownBy(() -> s.executeUpdate("UPDATE tenants SET status='SUSPENDED'")).hasMessageContaining("permission denied");
            c.rollback();
        }
    }
    @Test void anAccountCannotMakeItselfAPlatformAdministratorThroughTheirOwnToken() throws Exception {
        // The sign-in token carries no platform rights: only a platform_admins row does.
        var claims = new JWTClaimsSet.Builder().issuer(ISSUER).subject("ordinary").audience("hrerp-api").claim("roles", List.of("platform-admin"))
                .claim("realm_access", Map.of("roles", List.of("platform-admin"))).claim("platform_admin", true)
                .issueTime(Date.from(Instant.now().minusSeconds(600))).expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(KEY));
        assertThat(get("/api/v1/platform/tenants", jwt.serialize()).statusCode()).isEqualTo(403);
    }

    // ---- 1. HR_ADMIN follows the permission catalog
    @Test void aNewPermissionReachesCompaniesMadeByThePlatformButNotHandMadeRoles() throws Exception {
        var created = create(newCode());
        UUID id = created.tenant().id(); String subject = LOGINS.subjects.get(created.adminLoginName());
        String perm = "zz.future." + UUID.randomUUID().toString().substring(0, 8);
        try (Connection c = admin(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO roles(id,tenant_id,code,name) VALUES('60000000-0000-0000-0000-0000000000a1','" + EXISTING + "','HAND_MADE','Hand made') ON CONFLICT DO NOTHING");
            s.execute("INSERT INTO roles(id,tenant_id,code,name) VALUES('" + java.util.UUID.nameUUIDFromBytes((EXISTING + "hr").getBytes()) + "','" + EXISTING + "','HR_ADMIN','Fixture HR admin') ON CONFLICT DO NOTHING");
            s.execute("INSERT INTO permissions(code,module) VALUES('" + perm + "','future')");
            var tracked = s.executeQuery("SELECT tracks_all_permissions FROM roles WHERE tenant_id='" + id + "' AND code='HR_ADMIN'");
            tracked.next(); assertThat(tracked.getBoolean(1)).isTrue();
            var got = s.executeQuery("SELECT count(*) FROM role_permissions WHERE tenant_id='" + id + "' AND permission_code='" + perm + "'");
            got.next(); assertThat(got.getInt(1)).as("platform-made HR_ADMIN gets the new permission").isEqualTo(1);
            var other = s.executeQuery("SELECT count(*) FROM role_permissions WHERE tenant_id='" + EXISTING + "' AND permission_code='" + perm + "'");
            other.next(); assertThat(other.getInt(1)).as("roles that did not opt in are left alone").isZero();
            var every = s.executeQuery("SELECT (SELECT count(*) FROM permissions),(SELECT count(*) FROM role_permissions WHERE tenant_id='" + id + "')");
            every.next(); assertThat(every.getInt(2)).isEqualTo(every.getInt(1));
        }
        assertThat(get("/api/v1/tenant/" + id + "/access/permissions", token(subject)).body()).contains(perm);
    }

    // ---- 2. an existing person as first administrator
    @Test void aPersonWhoAlreadySignsInCanAdministerASecondCompanyWithOneLogin() throws Exception {
        var first = create(newCode());
        String email = first.adminLoginName(); String subject = LOGINS.subjects.get(email);
        int createdBefore = LOGINS.created.size(), deletedBefore = LOGINS.deleted.size();
        String code = newCode();
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody(code, email), "adminLogin", "EXISTING"), "adminFirstName", null));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        var second = json.readValue(response.body(), PlatformTenantService.Created.class);
        assertThat(second.adminLoginExisted()).isTrue();
        assertThat(second.temporaryPassword()).isNull();
        assertThat(LOGINS.created).as("no new login").hasSize(createdBefore);
        // One identity, two companies, each with full rights in its own company only.
        var tenants = get("/api/v1/me/tenants", token(subject)).body();
        assertThat(tenants).contains(first.tenant().code(), code);
        assertThat(get("/api/v1/tenant/" + second.tenant().id() + "/access/permissions", token(subject)).body()).contains("access.manage");
        assertThat(get("/api/v1/tenant/" + first.tenant().id() + "/access/permissions", token(subject)).body()).contains("access.manage");
        try (Connection c = admin(); Statement s = c.createStatement()) {
            var accounts = s.executeQuery("SELECT count(*) FROM user_accounts WHERE subject='" + subject + "'");
            accounts.next(); assertThat(accounts.getInt(1)).isEqualTo(1);
        }
        var detail = json.readValue(get("/api/v1/platform/tenants/" + second.tenant().id(), token("platform-owner")).body(), PlatformTenantService.Detail.class);
        assertThat(detail.history().getFirst().detail()).contains("existing login");
        // A failure on this path must never delete the person's login.
        assertThat(LOGINS.deleted).hasSize(deletedBefore);
        assertThat(send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody("CLIENT_A", email), "adminLogin", "EXISTING"), "adminFirstName", null)).statusCode()).isEqualTo(409);
        assertThat(LOGINS.deleted).hasSize(deletedBefore);
    }
    @Test void anExistingLoginKnownOnlyToTheSignInSystemGetsAnAccountAndAMembership() throws Exception {
        String email = "veteran." + UUID.randomUUID().toString().substring(0, 8) + "@example.test"; String subject = UUID.randomUUID().toString();
        LOGINS.preexisting.put(email, new com.company.hrerp.identity.provisioning.LoginProvider.ExistingLogin(subject, "Vera", "Tran", true));
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(with(createBody(newCode(), email), "adminLogin", "EXISTING"), "adminFirstName", null), "adminLastName", null));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(json.readValue(response.body(), PlatformTenantService.Created.class).adminDisplayName()).isEqualTo("Vera Tran");
        try (Connection c = admin(); Statement s = c.createStatement()) {
            var row = s.executeQuery("SELECT display_name,status FROM user_accounts WHERE subject='" + subject + "'");
            assertThat(row.next()).isTrue(); assertThat(row.getString(1)).isEqualTo("Vera Tran"); assertThat(row.getString(2)).isEqualTo("ACTIVE");
        }
        assertThat(get("/api/v1/me/tenants", token(subject)).body()).contains("Company CO_");
    }
    @Test void unknownAndDisabledLoginsCannotBecomeFirstAdministrators() throws Exception {
        String code = newCode(); int deletedBefore = LOGINS.deleted.size();
        var none = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody(code, "nobody." + code + "@example.test"), "adminLogin", "EXISTING"), "adminFirstName", null));
        assertThat(none.statusCode()).isEqualTo(404); assertThat(none.body()).contains("LOGIN_NOT_FOUND");
        // disabled in the sign-in system
        var first = create(newCode()); LOGINS.disabled.add(first.adminLoginName());
        var off = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody(code, first.adminLoginName()), "adminLogin", "EXISTING"), "adminFirstName", null));
        assertThat(off.statusCode()).isEqualTo(409); assertThat(off.body()).contains("LOGIN_DISABLED");
        // disabled in the application's own account table
        String email = "dormant." + code.toLowerCase(Locale.ROOT) + "@example.test";
        LOGINS.preexisting.put(email, new com.company.hrerp.identity.provisioning.LoginProvider.ExistingLogin("dormant-platform", "D", "P", true));
        var local = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody(code, email), "adminLogin", "EXISTING"), "adminFirstName", null));
        assertThat(local.statusCode()).isEqualTo(409); assertThat(local.body()).contains("LOGIN_DISABLED");
        assertThat(tenantRows(code)).isZero();
        assertThat(LOGINS.deleted).as("a failure after finding an existing login must not delete it").hasSize(deletedBefore);
        // a new login still needs names
        var noNames = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(createBody(code), "adminLastName", ""));
        assertThat(noNames.statusCode()).isEqualTo(400);
        assertThat(tenantRows(code)).isZero();
    }

    // ---- 3. the company code can be changed
    @Test void companyCodeCanBeChangedAndIsRecordedAndStaysUnique() throws Exception {
        var created = create(newCode()); UUID id = created.tenant().id(); String subject = LOGINS.subjects.get(created.adminLoginName());
        String fresh = newCode(); long version = created.tenant().version();
        var changed = send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(fresh, created.tenant().name(), "TRIAL", null, version));
        assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
        var detail = json.readValue(changed.body(), PlatformTenantService.Detail.class);
        assertThat(detail.tenant().code()).isEqualTo(fresh); assertThat(detail.tenant().version()).isEqualTo(version + 1);
        assertThat(detail.history()).extracting(PlatformTenantService.Event::action).contains("platform.tenant.code_changed");
        assertThat(detail.history().getFirst().detail()).contains(created.tenant().code() + " to " + fresh);
        assertThat(get("/api/v1/me/tenants", token(subject)).body()).contains("\"code\":\"" + fresh + "\"").doesNotContain("\"code\":\"" + created.tenant().code() + "\"");
        // the company still works under its new code
        assertThat(get("/api/v1/tenant/" + id + "/organization/profile", token(subject)).statusCode()).isEqualTo(200);
        // another company's code is refused; so are malformed codes and stale versions
        var clash = send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody("CLIENT_A", created.tenant().name(), "TRIAL", null, version + 1));
        assertThat(clash.statusCode()).isEqualTo(409); assertThat(clash.body()).contains("TENANT_CODE_EXISTS");
        for (String bad : List.of("lower", "1ABC", "A", "HAS SPACE"))
            assertThat(send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(bad, created.tenant().name(), "TRIAL", null, version + 1)).statusCode()).as(bad).isEqualTo(400);
        assertThat(send("PUT", "/api/v1/platform/tenants/" + id, token("platform-owner"), updateBody(newCode(), created.tenant().name(), "TRIAL", null, version)).statusCode()).isEqualTo(409);
        var unchanged = get("/api/v1/platform/tenants/" + id, token("platform-owner"));
        assertThat(unchanged.body()).contains(fresh);
    }

    // ---- a platform administrator is not a company administrator
    @Test void aPlatformAdministratorCannotBeNamedFirstAdministratorOfACompany() throws Exception {
        String code = newCode(); int deletedBefore = LOGINS.deleted.size();
        String email = "owner." + code.toLowerCase(Locale.ROOT) + "@example.test";
        LOGINS.preexisting.put(email, new com.company.hrerp.identity.provisioning.LoginProvider.ExistingLogin("platform-owner", "Platform", "Owner", true));
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody(code, email), "adminLogin", "EXISTING"), "adminFirstName", null));
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(response.body()).contains("LOGIN_IS_PLATFORM_ADMIN");
        assertThat(tenantRows(code)).isZero();
        assertThat(LOGINS.deleted).hasSize(deletedBefore);
        // a platform administrator whose right is switched off may still be chosen
        try (Connection c = admin(); Statement s = c.createStatement()) {
            LOGINS.preexisting.put(email + ".2", new com.company.hrerp.identity.provisioning.LoginProvider.ExistingLogin("ex-platform", "Former", "Admin", true));
        }
        var former = send("POST", "/api/v1/platform/tenants", token("platform-owner"), with(with(createBody(newCode(), email + ".2"), "adminLogin", "EXISTING"), "adminFirstName", null));
        assertThat(former.statusCode()).as(former.body()).isEqualTo(201);
    }

    // ---- helpers
    private PlatformTenantService.Created create(String code) throws Exception {
        var response = send("POST", "/api/v1/platform/tenants", token("platform-owner"), createBody(code));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json.readValue(response.body(), PlatformTenantService.Created.class);
    }
    private static String newCode() { return "CO_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT); }
    private Map<String, Object> createBody(String code) { return createBody(code, "admin." + code.toLowerCase(Locale.ROOT) + "@example.test"); }
    private Map<String, Object> createBody(String code, String email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code); body.put("name", "Company " + code); body.put("status", "TRIAL"); body.put("country", "IN");
        body.put("currency", "INR"); body.put("timeZone", "Asia/Kolkata"); body.put("adminLogin", "NEW"); body.put("adminEmail", email);
        body.put("adminFirstName", "First"); body.put("adminLastName", "Admin");
        return body;
    }
    private Map<String, Object> updateBody(String code, String name, String status, String reason, long version) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code); body.put("name", name); body.put("status", status); body.put("reason", reason); body.put("version", version);
        return body;
    }
    private static Map<String, Object> with(Map<String, Object> body, String key, Object value) { body.put(key, value); return body; }
    private int tenantRows(String code) throws SQLException {
        try (Connection c = admin(); Statement s = c.createStatement()) {
            var rows = s.executeQuery("SELECT count(*) FROM tenants WHERE code='" + code + "'"); rows.next(); return rows.getInt(1);
        }
    }
    private Connection admin() throws SQLException { return DriverManager.getConnection(POSTGRES.getJdbcUrl(), "postgres", "test-admin-only"); }
    private void bind(Connection c, String subject) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT set_config('app.issuer',?,true), set_config('app.subject',?,true), set_config('app.tenant_id','',true)")) {
            p.setString(1, ISSUER); p.setString(2, subject); p.execute();
        }
    }
    private String base() { return "http://127.0.0.1:" + port; }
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

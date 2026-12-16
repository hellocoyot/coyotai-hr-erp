package com.company.hrerp;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import com.company.hrerp.infrastructure.security.CurrentIdentity;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository;
import com.company.hrerp.employee.EmployeeDtos.*;
import com.company.hrerp.onboarding.OnboardingDtos;
import com.company.hrerp.time.TimeDtos;
import com.company.hrerp.time.OvertimeService;
import com.company.hrerp.leave.LeaveDtos;
import com.company.hrerp.shared.workflow.WorkflowService;
import com.company.hrerp.payroll.PayrollDtos;
import com.company.hrerp.payroll.SalaryCalculator;
import com.company.hrerp.payroll.PayrollRunDtos;
import com.company.hrerp.recruitment.RecruitmentDtos;
import com.company.hrerp.recruitment.CandidateDtos;
import com.company.hrerp.recruitment.InterviewDtos;
import com.company.hrerp.recruitment.AssessmentDtos;
import com.company.hrerp.recruitment.SelectionDtos;
import com.company.hrerp.shared.notification.EmailService;
import java.math.BigDecimal;
import tools.jackson.databind.json.JsonMapper;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.Date;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@org.springframework.context.annotation.Import({TenantIsolationTest.OfferClockFixture.class,TenantIsolationTest.LoginProviderFixture.class})
class TenantIsolationTest {
    private static final OfferTestClock OFFER_CLOCK=new OfferTestClock();
    static final class OfferTestClock extends java.time.Clock {
        volatile Instant now=Instant.now();
        public java.time.ZoneId getZone(){return ZoneOffset.UTC;}
        public java.time.Clock withZone(java.time.ZoneId zone){return java.time.Clock.fixed(now,zone);}
        public Instant instant(){return now;}
    }
    @org.springframework.boot.test.context.TestConfiguration static class OfferClockFixture {
        @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary java.time.Clock offerTestClock(){return OFFER_CLOCK;}
    }
    static final class FakeLoginProvider implements com.company.hrerp.identity.provisioning.LoginProvider {
        volatile boolean enabled=true;volatile String forcedSubject=null;
        final java.util.List<NewLogin> created=new java.util.concurrent.CopyOnWriteArrayList<>();
        final java.util.List<String> deleted=new java.util.concurrent.CopyOnWriteArrayList<>();
        final java.util.Set<String> existing=java.util.concurrent.ConcurrentHashMap.newKeySet();
        final java.util.Map<String,String> subjects=new java.util.concurrent.ConcurrentHashMap<>();
        public boolean enabled(){return enabled;}
        public String create(NewLogin login){
            if(!existing.add(login.username()))throw new LoginExistsException();
            String subject=forcedSubject!=null?forcedSubject:UUID.randomUUID().toString();created.add(login);subjects.put(login.username(),subject);return subject;
        }
        public void delete(String subject){deleted.add(subject);}
        public java.util.Optional<ExistingLogin> find(String username){return java.util.Optional.empty();}
    }
    private static final FakeLoginProvider LOGINS=new FakeLoginProvider();
    @org.springframework.boot.test.context.TestConfiguration static class LoginProviderFixture {
        @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary com.company.hrerp.identity.provisioning.LoginProvider fakeLoginProvider(){return LOGINS;}
    }
    private static final String ISSUER = "https://identity.example.test/realms/hrerp";
    private static final CaptureSmtp SMTP = new CaptureSmtp();
    private static final UUID A = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID SUSPENDED = UUID.fromString("10000000-0000-0000-0000-000000000003");
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("hrerp_test").withUsername("postgres").withPassword("test-admin-only")
            .withInitScript("bootstrap.sql");
    private static final RSAKey KEY;
    private static final HttpServer JWKS;
    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("test-key").generate();
            JWKS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            JWKS.createContext("/jwks", exchange -> {
                byte[] json = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, json.length);
                try (var out = exchange.getResponseBody()) { out.write(json); }
            });
            JWKS.start();
            POSTGRES.start();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    @DynamicPropertySource static void configure(DynamicPropertyRegistry r) {
        r.add("erp.mail.enabled",()->"true");r.add("erp.mail.from",()->"recruitment@example.test");r.add("erp.mail.allow-insecure-local",()->"true");
        r.add("spring.mail.host",()->"127.0.0.1");r.add("spring.mail.port",SMTP::port);r.add("spring.mail.properties[mail.smtp.auth]",()->"false");r.add("spring.mail.properties[mail.smtp.starttls.enable]",()->"false");r.add("spring.mail.properties[mail.smtp.starttls.required]",()->"false");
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
    @Autowired DataSource dataSource;
    @Autowired CurrentIdentity identity;
    @Autowired TenantMembershipRepository memberships;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JsonMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NEVER).build();

    @BeforeAll void seed() throws Exception {
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), "postgres", "test-admin-only");
             Statement s = c.createStatement()) {
            s.execute("""
                INSERT INTO tenants(id,code,name,status,deployment_type) VALUES
                ('10000000-0000-0000-0000-000000000001','CLIENT_A','Client A','ACTIVE','SHARED'),
                ('10000000-0000-0000-0000-000000000002','CLIENT_B','Client B','ACTIVE','SHARED'),
                ('10000000-0000-0000-0000-000000000003','SUSPENDED','Suspended','SUSPENDED','DEDICATED');
                """
            );
            try (PreparedStatement p = c.prepareStatement("""
                INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES
                ('20000000-0000-0000-0000-000000000001',?,'alice','Alice','ACTIVE'),
                ('20000000-0000-0000-0000-000000000002',?,'bob','Bob','ACTIVE'),
                ('20000000-0000-0000-0000-000000000003',?,'multi','Multi tenant','ACTIVE'),
                ('20000000-0000-0000-0000-000000000004',?,'branch','Branch member','ACTIVE'),
                ('20000000-0000-0000-0000-000000000005',?,'disabled','Disabled','DISABLED'),
                ('20000000-0000-0000-0000-000000000006',?,'revoked','Revoked','ACTIVE')
                """)) {
                for (int i = 1; i <= 6; i++) p.setString(i, ISSUER);
                p.executeUpdate();
            }
            s.execute("""
                INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000001','ACTIVE','TENANT'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000002','20000000-0000-0000-0000-000000000002','ACTIVE','TENANT'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000003','ACTIVE','TENANT'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000002','20000000-0000-0000-0000-000000000003','ACTIVE','TENANT'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000003','20000000-0000-0000-0000-000000000003','ACTIVE','TENANT'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000004','ACTIVE','ASSIGNED_BRANCHES'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000005','ACTIVE','TENANT'),
                (gen_random_uuid(),'10000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000006','DISABLED','TENANT');
                INSERT INTO organization_profiles(tenant_id,id,name) VALUES
                ('10000000-0000-0000-0000-000000000001','30000000-0000-0000-0000-000000000001','Client A private profile'),
                ('10000000-0000-0000-0000-000000000002','30000000-0000-0000-0000-000000000002','Client B private profile');
                """
            );
            seedEmployeeFoundation(c);
            seedSelfServiceAccounts(c);
            s.executeUpdate("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-000000000020','"+ISSUER+"','payroll-officer','Synthetic payroll officer','ACTIVE')");
            s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('40000000-0000-0000-0000-000000000020','"+A+"','20000000-0000-0000-0000-000000000020','ACTIVE','TENANT')");
            s.executeUpdate("INSERT INTO user_role_assignments(tenant_id,membership_id,role_id) VALUES('"+A+"','40000000-0000-0000-0000-000000000020','"+masterId(1,9,1)+"')");
            s.executeUpdate("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-000000000021','"+ISSUER+"','payroll-reviewer','Synthetic payroll reviewer','ACTIVE')");
            s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('40000000-0000-0000-0000-000000000021','"+A+"','20000000-0000-0000-0000-000000000021','ACTIVE','TENANT')");
            s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('60000000-0000-0000-0000-000000000021','"+A+"','PAYROLL_REVIEWER_TEST','Disposable payroll reviewer')");
            s.executeUpdate("INSERT INTO role_permissions SELECT '"+A+"','60000000-0000-0000-0000-000000000021',code FROM permissions");
            s.executeUpdate("INSERT INTO user_role_assignments(tenant_id,membership_id,role_id) VALUES('"+A+"','40000000-0000-0000-0000-000000000021','60000000-0000-0000-0000-000000000021')");
            s.executeUpdate("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-000000000031','"+ISSUER+"','recruiter','Synthetic recruiter','ACTIVE')");
            s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('40000000-0000-0000-0000-000000000031','"+A+"','20000000-0000-0000-0000-000000000031','ACTIVE','TENANT')");
            s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('60000000-0000-0000-0000-000000000031','"+A+"','RECRUITER_TEST','Disposable recruiter')");
            s.executeUpdate("INSERT INTO role_permissions SELECT '"+A+"','60000000-0000-0000-0000-000000000031',code FROM permissions WHERE code IN('recruitment.configuration.view','recruitment.configuration.manage','recruitment.pipeline.manage','recruitment.requisition.view','recruitment.requisition.create','recruitment.requisition.manage','recruitment.job.view','recruitment.job.manage','recruitment.candidate.view','recruitment.candidate.manage','organization.view','workflow.view','workflow.act')");
            s.executeUpdate("INSERT INTO user_role_assignments(tenant_id,membership_id,role_id) VALUES('"+A+"','40000000-0000-0000-0000-000000000031','60000000-0000-0000-0000-000000000031')");
            s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','60000000-0000-0000-0000-000000000031','recruitment.interview.schedule')");
            s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','60000000-0000-0000-0000-000000000031','recruitment.assessment.manage')");
            s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','60000000-0000-0000-0000-000000000031','recruitment.selection.view')");
            s.executeUpdate("INSERT INTO role_permissions SELECT '"+A+"','60000000-0000-0000-0000-000000000031',code FROM permissions WHERE code IN('hr.letter.template.view','hr.letter.template.create','hr.letter.template.update')");
            s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','60000000-0000-0000-0000-000000000031','recruitment.offer.view')");
            s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('60000000-0000-0000-0000-000000000032','"+A+"','INTERVIEWER_TEST','Assigned evaluator only')");
            s.executeUpdate("INSERT INTO role_permissions SELECT '"+A+"','60000000-0000-0000-0000-000000000032',code FROM permissions WHERE code IN('recruitment.interview.evaluate','notification.view')");
            s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','60000000-0000-0000-0000-000000000032','recruitment.assessment.evaluate')");
            for(int evaluator=32;evaluator<=33;evaluator++){
                String suffix=String.format("%012d",evaluator);s.executeUpdate("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-"+suffix+"','"+ISSUER+"','interviewer-"+evaluator+"','Synthetic interviewer "+evaluator+"','ACTIVE')");
                s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('40000000-0000-0000-0000-"+suffix+"','"+A+"','20000000-0000-0000-0000-"+suffix+"','ACTIVE','TENANT')");s.executeUpdate("INSERT INTO user_role_assignments VALUES('"+A+"','40000000-0000-0000-0000-"+suffix+"','60000000-0000-0000-0000-000000000032')");
            }
        }
    }

    @AfterAll static void stop() { JWKS.stop(0); POSTGRES.stop(); SMTP.close(); }

    @Test void healthIsPublicAndDoesNotExposeDatabaseDetails() throws Exception {
        var response = get("/actuator/health", null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("UP").doesNotContain("jdbc", "components", "postgresql");
    }
    @Test void unauthenticatedRequestsReturn401RatherThanLoginHtml() throws Exception {
        assertThat(get("/api/v1/me/tenants", null).statusCode()).isEqualTo(401);
    }
    @Test void publicSessionBootstrapsCsrfWithoutExposingTokens() throws Exception {
        var response = get("/api/v1/auth/session", null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"authenticated\":false", "csrfToken").doesNotContain("access_token", "client-secret");
    }
    @Test void membershipsAreLimitedToVerifiedIdentity() throws Exception {
        var response = get("/api/v1/me/tenants", token("alice"));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Client A").doesNotContain("Client B", "Suspended", "userId");
    }
    @Test void unregisteredIdentityHasNoMemberships() throws Exception {
        assertThat(get("/api/v1/me/tenants", token("unknown")).body()).isEqualTo("[]");
    }
    @Test void ownOrganizationProfileIsAccessible() throws Exception {
        var response = get(profile(A), token("alice"));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Client A private profile").doesNotContain("Client B");
    }
    @Test void changingTenantIdCannotReadOtherCompany() throws Exception {
        var response = get(profile(B), token("alice"));
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("TENANT_ACCESS_DENIED").doesNotContain("Client B");
        assertThat(response.headers().firstValue("X-Correlation-ID")).isPresent();
    }
    @Test void multiMembershipUserCanSwitchAuthorizedTenantsWithoutPoolLeak() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(get(profile(A), token("multi")).body()).contains("Client A private profile");
            assertThat(get(profile(B), token("multi")).body()).contains("Client B private profile");
            assertThat(get(profile(B), token("alice")).statusCode()).isEqualTo(403);
        }
    }
    @Test void suspendedTenantIsDeniedEvenWithActiveMembership() throws Exception {
        var response = get(profile(SUSPENDED), token("multi"));
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("TENANT_INACTIVE");
    }
    @Test void disabledIdentityAndMembershipAreDenied() throws Exception {
        assertThat(get(profile(A), token("disabled")).statusCode()).isEqualTo(403);
        assertThat(get(profile(A), token("revoked")).statusCode()).isEqualTo(403);
    }
    @Test void branchScopedUserFailsClosedUntilBranchResolverExists() throws Exception {
        var response = get(profile(A), token("branch"));
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("SCOPE_NOT_SUPPORTED");
    }
    @Test void platformApisDenyTenantUsers() throws Exception {
        assertThat(get("/api/v1/platform/tenants", token("alice")).statusCode()).isEqualTo(403);
    }
    @Test void malformedTenantIdentifierReturnsStableValidationError() throws Exception {
        var response = get("/api/v1/tenant/not-a-uuid/organization/profile", token("alice"));
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("VALIDATION_FAILED");
    }
    @Test void jwtIssuerAudienceExpiryAndSignatureAreVerified() throws Exception {
        assertThat(get(profile(A), signed("alice", "https://wrong.example", "hrerp-api", Instant.now().plusSeconds(300), KEY)).statusCode()).isEqualTo(401);
        assertThat(get(profile(A), signed("alice", ISSUER, "wrong-api", Instant.now().plusSeconds(300), KEY)).statusCode()).isEqualTo(401);
        assertThat(get(profile(A), signed("alice", ISSUER, "hrerp-api", Instant.now().minusSeconds(300), KEY)).statusCode()).isEqualTo(401);
        assertThat(get(profile(A), signed("alice", ISSUER, "hrerp-api", Instant.now().plusSeconds(300), new RSAKeyGenerator(2048).keyID("test-key").generate())).statusCode()).isEqualTo(401);
    }
    @Test void cookieWritesRequireCsrfEvenWithUnrelatedAuthorizationHeader() throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base() + "/api/v1/auth/logout"))
                .header("Authorization", "unrelated-header").POST(HttpRequest.BodyPublishers.noBody()).build();
        assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
    }
    @Test void rawQueriesFailClosedWithoutTenantOrIdentityContext() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            assertThat(count(c, "SELECT count(*) FROM organization_profiles")).isZero();
            assertThat(count(c, "SELECT count(*) FROM tenant_memberships")).isZero();
            bind(c, "alice", B);
            assertThat(count(c, "SELECT count(*) FROM organization_profiles")).isZero();
            c.rollback();
        }
    }
    @Test void rlsBlocksCrossTenantReadsUpdatesDeletesAndInserts() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            bind(c, "alice", A);
            assertThat(count(c, "SELECT count(*) FROM organization_profiles")).isEqualTo(1);
            assertThat(count(c, "SELECT count(*) FROM organization_profiles WHERE id='30000000-0000-0000-0000-000000000002'")).isZero();
            assertThat(s.executeUpdate("UPDATE organization_profiles SET name='stolen' WHERE tenant_id='" + B + "'")).isZero();
            assertThat(s.executeUpdate("DELETE FROM organization_profiles WHERE tenant_id='" + B + "'")).isZero();
            assertThatThrownBy(() -> s.executeUpdate("INSERT INTO organization_profiles(id,tenant_id,name) VALUES(gen_random_uuid(),'" + SUSPENDED + "','unauthorized')"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("row-level security");
            c.rollback();
        }
    }
    @Test void contextClearsOnCommitAndRollbackWithSamePooledConnection() throws Exception {
        for (boolean commit : List.of(true, false)) {
            try (Connection c = dataSource.getConnection()) {
                bind(c, "alice", A);
                assertThat(count(c, "SELECT count(*) FROM organization_profiles")).isEqualTo(1);
                if (commit) c.commit(); else c.rollback();
            }
            try (Connection c = dataSource.getConnection()) {
                assertThat(count(c, "SELECT count(*) FROM organization_profiles")).isZero();
                c.rollback();
            }
        }
    }
    @Test void runtimeCannotDisablePoliciesOrModifyGlobalMemberships() throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            assertThatThrownBy(() -> s.execute("ALTER TABLE organization_profiles DISABLE ROW LEVEL SECURITY"))
                    .isInstanceOf(SQLException.class);
            c.rollback();
            assertThatThrownBy(() -> s.execute("UPDATE tenant_memberships SET status='ACTIVE'"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
            c.rollback();
        }
    }

    @Test void dedicatedDeploymentRestrictsEvenMultiTenantMemberships() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new JwtAuthenticationToken(Jwt.withTokenValue("service-test")
                .header("alg", "RS256").issuer(ISSUER).subject("multi").build(), List.of()));
        SecurityContextHolder.setContext(context);
        try {
            var dedicated = new TenantTransactions(identity, memberships, jdbc, transactionManager, "DEDICATED", A.toString());
            assertThat(dedicated.memberships()).extracting(TenantMembershipRepository.Membership::tenantId).containsExactly(A);
            String selectedName = dedicated.inTenant(A, member -> member.name());
            assertThat(selectedName).isEqualTo("Client A");
            assertThatThrownBy(() -> dedicated.inTenant(B, member -> member.name()))
                    .isInstanceOf(com.company.hrerp.shared.exception.ApiException.class);
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Test void invalidDeploymentConfigurationFailsImmediately() {
        assertThatThrownBy(() -> new TenantTransactions(identity, memberships, jdbc, transactionManager, "DEDICATED", ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TenantTransactions(identity, memberships, jdbc, transactionManager, "UNKNOWN", ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void seedEmployeeFoundation(Connection c) throws SQLException {
        try(Statement s=c.createStatement()) {
            for(UUID tenant:List.of(A,B)) {
                int t=tenant.equals(A)?1:2;
                UUID role=masterId(t,9,1);
                s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('"+role+"','"+tenant+"','HR_ADMIN','HR administrator')");
                s.executeUpdate("INSERT INTO role_permissions SELECT '"+tenant+"','"+role+"',code FROM permissions");
                s.executeUpdate("INSERT INTO user_role_assignments SELECT tenant_id,id,'"+role+"' FROM tenant_memberships WHERE tenant_id='"+tenant+"' AND user_id IN ('20000000-0000-0000-0000-000000000001','20000000-0000-0000-0000-000000000002','20000000-0000-0000-0000-000000000004')");
                s.executeUpdate("INSERT INTO legal_entities(id,tenant_id,code,name) VALUES('"+masterId(t,1,1)+"','"+tenant+"','LEGAL','Legal entity')");
                for(int branch=1;branch<=2;branch++) {
                    s.executeUpdate("INSERT INTO branches(id,tenant_id,code,name,legal_entity_id) VALUES('"+masterId(t,2,branch)+"','"+tenant+"','BRANCH"+branch+"','Branch "+branch+"','"+masterId(t,1,1)+"')");
                    s.executeUpdate("INSERT INTO work_locations(id,tenant_id,code,name,branch_id) VALUES('"+masterId(t,5,branch)+"','"+tenant+"','OFFICE"+branch+"','Office "+branch+"','"+masterId(t,2,branch)+"')");
                }
                s.executeUpdate("INSERT INTO departments(id,tenant_id,code,name) VALUES('"+masterId(t,3,1)+"','"+tenant+"','ENG','Engineering')");
                s.executeUpdate("INSERT INTO designations(id,tenant_id,code,name) VALUES('"+masterId(t,4,1)+"','"+tenant+"','DEV','Developer')");
                s.executeUpdate("INSERT INTO employment_types(id,tenant_id,code,name) VALUES('"+masterId(t,6,1)+"','"+tenant+"','PERM','Permanent')");
            }
            UUID reader=masterId(1,9,2);
            s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('"+reader+"','"+A+"','READER','Directory reader')");
            s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','"+reader+"','employee.profile.view')");
            s.executeUpdate("INSERT INTO user_role_assignments SELECT tenant_id,id,'"+reader+"' FROM tenant_memberships WHERE tenant_id='"+A+"' AND user_id='20000000-0000-0000-0000-000000000003'");
            s.executeUpdate("INSERT INTO user_access_scopes(tenant_id,membership_id,branch_id) SELECT tenant_id,id,'"+masterId(1,2,1)+"' FROM tenant_memberships WHERE tenant_id='"+A+"' AND user_id='20000000-0000-0000-0000-000000000004'");
            try(PreparedStatement p=c.prepareStatement("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-000000000007',?,'entity','Entity HR','ACTIVE')")){
                p.setString(1,ISSUER);p.executeUpdate();
            }
            s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('40000000-0000-0000-0000-000000000007','"+A+"','20000000-0000-0000-0000-000000000007','ACTIVE','LEGAL_ENTITY')");
            s.executeUpdate("INSERT INTO user_role_assignments VALUES('"+A+"','40000000-0000-0000-0000-000000000007','"+masterId(1,9,1)+"')");
            s.executeUpdate("INSERT INTO user_access_scopes(tenant_id,membership_id,legal_entity_id) VALUES('"+A+"','40000000-0000-0000-0000-000000000007','"+masterId(1,1,1)+"')");
            s.executeUpdate("INSERT INTO legal_entities(id,tenant_id,code,name) VALUES('"+masterId(1,1,2)+"','"+A+"','SECOND_LEGAL','Second legal entity')");
            s.executeUpdate("INSERT INTO branches(id,tenant_id,code,name,legal_entity_id) VALUES('"+masterId(1,2,3)+"','"+A+"','BRANCH3','Other entity branch','"+masterId(1,1,2)+"')");
            s.executeUpdate("INSERT INTO work_locations(id,tenant_id,code,name,branch_id) VALUES('"+masterId(1,5,3)+"','"+A+"','OFFICE3','Other entity office','"+masterId(1,2,3)+"')");
        }
    }

    @Test void employeeCreationIsAuditedAndKeepsPersonalDataOutOfDirectory() throws Exception {
        Employee created=createEmployee(A,"alice",1,1,"Private");
        assertThat(created.employeeCode()).startsWith("EMP");
        assertThat(created.employmentStatus()).isEqualTo("ACTIVE");
        var list=get(people(A)+"?search="+created.employeeCode(),token("alice"));
        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.body()).contains(created.displayName()).doesNotContain("personalEmail","dateOfBirth","private@example.test");
        assertThat(get(people(A)+"/"+created.id()+"/personal",token("alice")).body()).contains("private@example.test");
        assertThat(get(people(A)+"/"+created.id()+"/history",token("alice")).body()).contains("JOINED");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")) {
            assertThat(count(c,"SELECT count(*) FROM audit_logs WHERE target_id='"+created.id()+"'")).isGreaterThanOrEqualTo(1);
        }
    }
    @Test void employeePermissionsAreExplicitAndPersonalAccessIsSeparate() throws Exception {
        Employee e=createEmployee(A,"alice",1,1,"Protected");
        assertThat(get(people(A),token("unknown")).statusCode()).isEqualTo(403);
        assertThat(get(people(A),token("multi")).statusCode()).isEqualTo(200);
        assertThat(get(people(A)+"/"+e.id()+"/personal",token("multi")).statusCode()).isEqualTo(403);
        assertThat(get(people(A)+"/"+e.id()+"/employment",token("multi")).statusCode()).isEqualTo(403);
        Employee directoryView=json.readValue(get(people(A)+"/"+e.id(),token("multi")).body(),Employee.class);
        assertThat(directoryView.probationStatus()).isNull();
        assertThat(directoryView.effectiveFrom()).isNull();
        assertThat(send("POST",people(A),token("multi"),registration(1,1,"Forbidden",false,null)).statusCode()).isEqualTo(403);
    }
    @Test void employeeAndPrivateObjectReferencesAreTenantIsolated() throws Exception {
        Employee b=createEmployee(B,"bob",2,1,"OtherTenant");
        assertThat(get(people(A)+"/"+b.id(),token("alice")).statusCode()).isEqualTo(404);
        assertThat(get(people(A)+"/"+b.id()+"/personal",token("alice")).statusCode()).isEqualTo(404);
        assertThat(get(people(B)+"/"+b.id(),token("alice")).statusCode()).isEqualTo(403);
        assertThat(send("PATCH",people(A)+"/"+b.id(),token("alice"),new BasicChange(new Basic("Wrong",null,"Tenant",null,null,null),b.version())).statusCode()).isEqualTo(404);
    }
    @Test void branchScopeAppliesToDirectoryDetailsCreationAndExport() throws Exception {
        Employee in=createEmployee(A,"alice",1,1,"InsideBranch");
        Employee out=createEmployee(A,"alice",1,2,"OutsideBranch");
        assertThat(get(people(A)+"/"+in.id(),token("branch")).statusCode()).isEqualTo(200);
        assertThat(get(people(A)+"/"+out.id(),token("branch")).statusCode()).isEqualTo(404);
        assertThat(get(people(A)+"?search="+out.employeeCode(),token("branch")).body()).contains("\"total\":0");
        assertThat(get(people(A)+"/export?search="+out.employeeCode(),token("branch")).body()).doesNotContain(out.employeeCode());
        assertThat(send("POST",people(A),token("branch"),registration(1,2,"WrongBranch",false,null)).statusCode()).isEqualTo(404);
    }
    @Test void employeeRegistrationRejectsMissingFieldsAndForeignMasters() throws Exception {
        assertThat(send("POST",people(A),token("alice"),Map.of("requestKey",UUID.randomUUID(),"basic",Map.of("firstName",""))).statusCode()).isEqualTo(400);
        assertThat(send("POST",people(A),token("alice"),registration(2,1,"WrongMasters",false,null)).statusCode()).isEqualTo(400);
        Registration base=registration(1,1,"WrongLocation",false,null);
        Employment em=base.employment();
        Employment wrong=new Employment(em.legalEntityId(),em.branchId(),em.departmentId(),em.designationId(),null,masterId(1,5,2),em.employmentTypeId(),null,null,em.joiningDate(),em.status(),em.probationStatus(),null,null);
        assertThat(send("POST",people(A),token("alice"),new Registration(base.requestKey(),false,base.basic(),base.personal(),List.of(),List.of(),wrong,null)).statusCode()).isEqualTo(400);
    }
    @Test void savedDraftIsNotActiveAndCanBePublished() throws Exception {
        Registration input=registration(1,1,"DraftEmployee",true,null);
        input=new Registration(input.requestKey(),true,input.basic(),input.personal(),input.addresses(),input.contacts(),null,null,
                Map.of("legalEntityId",masterId(1,1,1).toString(),"branchId",masterId(1,2,1).toString(),"status","ACTIVE"));
        var response=send("POST",people(A),token("alice"),input);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        Employee e=json.readValue(response.body(),Employee.class);
        assertThat(e.recordStatus()).isEqualTo("DRAFT");
        assertThat(e.employmentStatus()).isNull();
        var recovery=get(people(A)+"/"+e.id()+"/draft-employment",token("alice"));
        assertThat(recovery.statusCode()).isEqualTo(200);
        assertThat(recovery.body()).contains(masterId(1,2,1).toString());
        var published=send("POST",people(A)+"/"+e.id()+"/publish",token("alice"),new Publish(registration(1,1,"Published",false,null).employment(),e.version()));
        assertThat(published.statusCode()).as(published.body()).isEqualTo(200);
        assertThat(json.readValue(published.body(),Employee.class).recordStatus()).isEqualTo("ACTIVE");
        assertThat(get(people(A)+"/"+e.id()+"/draft-employment",token("alice")).statusCode()).isEqualTo(400);
    }
    @Test void createRetriesAreIdempotentAndManualCodesRequireConfiguration() throws Exception {
        Registration input=registration(1,1,"Idempotent",false,null);
        var first=send("POST",people(A),token("alice"),input);
        var second=send("POST",people(A),token("alice"),input);
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        assertThat(json.readValue(first.body(),Employee.class).id()).isEqualTo(json.readValue(second.body(),Employee.class).id());
        assertThat(send("POST",people(A),token("alice"),registration(1,1,"ManualDisabled",false,"MANUAL-TEST")).statusCode()).isEqualTo(400);
    }
    @Test void concurrentEmployeeCodesAreUnique() throws Exception {
        var futures=new ArrayList<java.util.concurrent.CompletableFuture<HttpResponse<String>>>();
        String token=token("alice");
        for(int i=0;i<6;i++){
            HttpRequest request=HttpRequest.newBuilder(URI.create(base()+people(A))).header("Authorization","Bearer "+token)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(registration(1,1,"Concurrent"+i,false,null)))).build();
            futures.add(http.sendAsync(request,HttpResponse.BodyHandlers.ofString()));
        }
        Set<String> codes=new HashSet<>();
        for(var future:futures){var response=future.get();assertThat(response.statusCode()).as(response.body()).isEqualTo(201);codes.add(json.readValue(response.body(),Employee.class).employeeCode());}
        assertThat(codes).hasSize(6);
    }
    @Test void employmentChangePreservesOldAssignmentAndRejectsStaleVersions() throws Exception {
        Employee e=createEmployee(A,"alice",1,1,"Transfer");
        Employment changed=registration(1,2,"Transfer",false,null).employment();
        var response=send("PATCH",people(A)+"/"+e.id()+"/employment",token("alice"),new EmploymentChange(changed,LocalDate.now(ZoneOffset.UTC),"Branch transfer",e.version()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(json.readValue(response.body(),Employee.class).branchId()).isEqualTo(masterId(1,2,2));
        assertThat(send("PATCH",people(A)+"/"+e.id(),token("alice"),new BasicChange(new Basic("Stale",null,"Save",null,null,null),e.version())).statusCode()).isEqualTo(409);
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            assertThat(count(c,"SELECT count(*) FROM employee_assignments WHERE employee_id='"+e.id()+"'")).isEqualTo(2);
            assertThat(count(c,"SELECT count(*) FROM employee_assignments WHERE employee_id='"+e.id()+"' AND effective_to IS NULL")).isEqualTo(1);
        }
    }
    @Test void managerCyclesSelfReportingAndInvalidDatesAreRejected() throws Exception {
        Employee manager=createEmployee(A,"alice",1,1,"Manager");
        Registration base=registration(1,1,"Report",false,null);Employment em=base.employment();
        Employment report=new Employment(em.legalEntityId(),em.branchId(),em.departmentId(),em.designationId(),null,em.workLocationId(),em.employmentTypeId(),null,manager.id(),em.joiningDate(),em.status(),em.probationStatus(),null,null);
        var created=send("POST",people(A),token("alice"),new Registration(base.requestKey(),false,base.basic(),base.personal(),List.of(),List.of(),report,null));
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        UUID reportId=json.readValue(created.body(),Employee.class).id();
        Employment cycle=new Employment(em.legalEntityId(),em.branchId(),em.departmentId(),em.designationId(),null,em.workLocationId(),em.employmentTypeId(),null,reportId,em.joiningDate(),em.status(),em.probationStatus(),null,null);
        assertThat(send("PATCH",people(A)+"/"+manager.id()+"/employment",token("alice"),new EmploymentChange(cycle,LocalDate.now(ZoneOffset.UTC),"Invalid cycle",0)).statusCode()).isEqualTo(400);
        Employment self=new Employment(em.legalEntityId(),em.branchId(),em.departmentId(),em.designationId(),null,em.workLocationId(),em.employmentTypeId(),null,manager.id(),em.joiningDate(),em.status(),em.probationStatus(),null,null);
        assertThat(send("PATCH",people(A)+"/"+manager.id()+"/employment",token("alice"),new EmploymentChange(self,LocalDate.now(ZoneOffset.UTC),"Self",0)).statusCode()).isEqualTo(400);
        assertThat(send("PATCH",people(A)+"/"+manager.id()+"/employment",token("alice"),new EmploymentChange(em,LocalDate.now(ZoneOffset.UTC).plusDays(1),"Future",0)).statusCode()).isEqualTo(400);
    }
    @Test void employeeRlsAndImmutableHistoryHoldForRawSql() throws Exception {
        createEmployee(A,"alice",1,1,"RawA");Employee other=createEmployee(B,"bob",2,1,"RawB");
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){
            bind(c,"alice",A);
            assertThat(count(c,"SELECT count(*) FROM employees WHERE id='"+other.id()+"'")).isZero();
            assertThat(s.executeUpdate("UPDATE employees SET first_name='stolen' WHERE id='"+other.id()+"'")).isZero();
            assertThatThrownBy(()->s.executeUpdate("DELETE FROM employee_history")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");c.rollback();
        }
    }
    @Test void searchSortingPaginationAndCsvSafetyWork() throws Exception {
        Employee e=createEmployee(A,"alice",1,1,"=FORMULA");
        var response=get(people(A)+"?search="+e.employeeCode()+"&size=1&sort=code&direction=desc",token("alice"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.body()).contains("\"total\":1",e.employeeCode());
        assertThat(get(people(A)+"/export?search="+e.employeeCode(),token("alice")).body()).contains("'=FORMULA").doesNotContain("private@example.test");
        assertThat(get(people(A)+"/summary",token("branch")).statusCode()).isEqualTo(200);
    }

    @Test void duplicateManualCodesAreRejectedAndSettingsAreTenantSpecific() throws Exception {
        var setting=send("PUT",people(A)+"/code-settings",token("alice"),new CodeSettings("EMP",5,true));
        assertThat(setting.statusCode()).as(setting.body()).isEqualTo(200);
        try {
            var first=send("POST",people(A),token("alice"),registration(1,1,"ManualOne",false,"DUPLICATE-CODE"));
            assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
            assertThat(send("POST",people(A),token("alice"),registration(1,1,"ManualTwo",false,"DUPLICATE-CODE")).statusCode()).isEqualTo(409);
            assertThat(send("POST",people(B),token("bob"),registration(2,1,"NoSharedConfig",false,"DUPLICATE-CODE")).statusCode()).isEqualTo(400);
        } finally {send("PUT",people(A)+"/code-settings",token("alice"),new CodeSettings("EMP",5,false));}
    }

    @Test void recordStatusAndEmploymentRemainIndependent() throws Exception {
        Employee e=createEmployee(A,"alice",1,1,"RecordStatus");
        var response=send("PATCH",people(A)+"/"+e.id()+"/record-status",token("alice"),new RecordStatus("INACTIVE","Record disabled",e.version()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        Employee changed=json.readValue(response.body(),Employee.class);
        assertThat(changed.recordStatus()).isEqualTo("INACTIVE");
        assertThat(changed.employmentStatus()).isEqualTo("ACTIVE");
        assertThat(get(people(A)+"/"+e.id()+"/history",token("alice")).body()).contains("RECORD_STATUS_CHANGED");
    }

    @Test void organizationMasterCyclesDuplicatesAndActiveDependenciesAreBlocked() throws Exception {
        String route="/api/v1/tenant/"+A+"/organization/masters/departments";
        var first=send("POST",route,token("alice"),Map.of("code","PARENT","name","Parent department","details",Map.of()));
        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        UUID parent=UUID.fromString((String)json.readValue(first.body(),Map.class).get("id"));
        var second=send("POST",route,token("alice"),Map.of("code","CHILD","name","Child department","details",Map.of("parent_id",parent.toString())));
        assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
        UUID child=UUID.fromString((String)json.readValue(second.body(),Map.class).get("id"));
        assertThat(send("PUT",route+"/"+parent,token("alice"),Map.of("code","PARENT","name","Parent","version",0,"details",Map.of("parent_id",child.toString()))).statusCode()).isEqualTo(400);
        assertThat(send("POST",route,token("alice"),Map.of("code","PARENT","name","Duplicate","details",Map.of())).statusCode()).isEqualTo(409);
        createEmployee(A,"alice",1,1,"Dependent");
        assertThat(send("PUT",route+"/"+masterId(1,3,1),token("alice"),Map.of("code","ENG","name","Engineering","status","INACTIVE","version",0,"details",Map.of())).statusCode()).isEqualTo(400);
    }

    @Test void legalEntityScopeDoesNotIncludeAnotherEntityInSameTenant() throws Exception {
        Employee allowed=createEmployee(A,"alice",1,1,"AllowedEntity");
        assertThat(get(people(A)+"/"+allowed.id(),token("entity")).statusCode()).isEqualTo(200);
        Registration base=registration(1,1,"DifferentEntity",false,null);Employment old=base.employment();
        Employment em=new Employment(masterId(1,1,2),masterId(1,2,3),old.departmentId(),old.designationId(),null,masterId(1,5,3),old.employmentTypeId(),null,null,old.joiningDate(),old.status(),old.probationStatus(),null,null);
        var response=send("POST",people(A),token("alice"),new Registration(base.requestKey(),false,base.basic(),base.personal(),List.of(),List.of(),em,null));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        Employee other=json.readValue(response.body(),Employee.class);
        assertThat(get(people(A)+"/"+other.id(),token("entity")).statusCode()).isEqualTo(404);
        assertThat(get(people(A)+"/export?search="+other.employeeCode(),token("entity")).body()).doesNotContain(other.employeeCode());
    }

    private void seedSelfServiceAccounts(Connection c)throws SQLException{
        try(Statement s=c.createStatement()){
            UUID role=masterId(1,9,3);
            s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('"+role+"','"+A+"','ESS','Employee self-service')");
            s.executeUpdate("INSERT INTO role_permissions SELECT '"+A+"','"+role+"',code FROM permissions WHERE code LIKE 'ess.%' OR code='notification.view'");
            for(int i=1;i<=2;i++){
                String user=String.format("20000000-0000-0000-0000-%012d",10+i);
                String member=String.format("40000000-0000-0000-0000-%012d",10+i);
                try(PreparedStatement p=c.prepareStatement("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES(?::uuid,?,?,'ESS test employee','ACTIVE')")){
                    p.setString(1,user);p.setString(2,ISSUER);p.setString(3,"ess"+i);p.executeUpdate();
                }
                s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('"+member+"','"+A+"','"+user+"','ACTIVE','OWN')");
                s.executeUpdate("INSERT INTO user_role_assignments VALUES('"+A+"','"+member+"','"+role+"')");
            }
        }
    }
    @Test void essOnlyUserSeesLinkedOwnProfileWithoutHrPermissions()throws Exception{
        Employee self=createEmployee(A,"alice",1,1,"SelfOnly");link(self.id(),essMembership(1));
        Employee other=createEmployee(A,"alice",1,1,"HiddenEmployee");
        var response=get(ess()+"/employee-profile?employeeId="+other.id(),token("ess1"));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(response.body()).contains(self.displayName()).doesNotContain(other.displayName());
        assertThat(get(people(A),token("ess1")).statusCode()).isEqualTo(403);
        assertThat(get(people(A)+"/"+other.id()+"/personal",token("ess1")).statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/tenant/"+B+"/me/employee-profile",token("ess1")).statusCode()).isEqualTo(403);
    }
    @Test void essDirectEditHonorsTenantFieldPoliciesAndVersion()throws Exception{
        Employee self=linkedEmployee("PolicyOwn",1);
        setPolicies(Map.of("mobileNumber","DIRECT_EDIT","personalEmail","READ_ONLY","addresses","APPROVAL_REQUIRED"));
        var ok=send("PATCH",ess()+"/employee-profile/contact",token("ess1"),Map.of("fields",List.of("mobileNumber"),"mobileNumber","9000000001","version",self.version()));
        assertThat(ok.statusCode()).as(ok.body()).isEqualTo(200);
        assertThat(ok.body()).contains("9000000001");
        var denied=send("PATCH",ess()+"/employee-profile/contact",token("ess1"),Map.of("fields",List.of("personalEmail"),"personalEmail","blocked@example.test","version",1));
        assertThat(denied.statusCode()).isEqualTo(403);
        var approval=send("PATCH",ess()+"/employee-profile/contact",token("ess1"),Map.of("fields",List.of("addresses"),"addresses",List.of(),"version",1));
        assertThat(approval.statusCode()).isEqualTo(409);
        assertThat(approval.body()).contains("APPROVAL_SERVICE_REQUIRED");
        assertThat(get(ess()+"/employee-profile",token("ess1")).body()).doesNotContain("blocked@example.test");
        assertThat(send("PATCH",ess()+"/employee-profile/contact",token("ess1"),Map.of("fields",List.of("branchId"),"version",1)).statusCode()).isEqualTo(400);
        assertThat(send("PATCH",ess()+"/employee-profile/contact",token("ess1"),Map.of("fields",List.of("mobileNumber"),"mobileNumber","9000000002","version",0)).statusCode()).isEqualTo(409);
    }
    @Test void employeeLinksAreTenantBoundUniqueAndRevocable()throws Exception{
        Employee first=linkedEmployee("LinkFirst",1);Employee second=createEmployee(A,"alice",1,1,"LinkSecond");
        assertThat(send("POST",people(A)+"/"+second.id()+"/account-links",token("alice"),Map.of("membershipId",essMembership(1))).statusCode()).isEqualTo(409);
        Employee foreign=createEmployee(B,"bob",2,1,"ForeignLink");
        assertThat(send("POST",people(B)+"/"+foreign.id()+"/account-links",token("bob"),Map.of("membershipId",essMembership(1))).statusCode()).isEqualTo(400);
        var links=get(people(A)+"/"+first.id()+"/account-links",token("alice"));
        @SuppressWarnings("unchecked") List<Map<String,Object>> rows=json.readValue(links.body(),List.class);
        UUID link=UUID.fromString((String)rows.getFirst().get("id"));
        assertThat(send("POST",people(A)+"/"+first.id()+"/account-links/"+link+"/revoke",token("alice"),Map.of()).statusCode()).isEqualTo(200);
        assertThat(get(ess()+"/employee-profile",token("ess1")).statusCode()).isEqualTo(404);
    }
    @Test void essRawSqlIsOwnOnlyAndCannotCallPrivilegedDirectory()throws Exception{
        Employee own=linkedEmployee("RawOwn",1);Employee other=createEmployee(A,"alice",1,1,"RawNotOwn");
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){
            bind(c,"ess1",A);
            assertThat(count(c,"SELECT count(*) FROM employees WHERE id='"+own.id()+"'")).isEqualTo(1);
            assertThat(count(c,"SELECT count(*) FROM employees WHERE id='"+other.id()+"'")).isZero();
            assertThat(count(c,"SELECT count(*) FROM employee_personal_details WHERE employee_id='"+other.id()+"'")).isZero();
            assertThatThrownBy(()->s.executeQuery("SELECT * FROM authorized_membership_directory('"+A+"')")).isInstanceOf(SQLException.class).hasMessageContaining("access denied");c.rollback();
        }
    }
    @Test void publishedChecklistChangesDoNotAlterExistingOnboarding()throws Exception{
        Employee e=linkedEmployee("VersionedJoiner",1);
        OnboardingDtos.Template template=createChecklist("Versioned checklist",List.of(task("Original task",false,false)));
        OnboardingDtos.Detail before=startOnboarding(e.id(),template.versionId());
        var updated=send("POST",onboarding()+"/templates/"+template.id()+"/versions",token("alice"),templateInput(template.code(),"New checklist name",1,List.of(task("Changed task",false,false),task("Additional task",false,false))));
        assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
        OnboardingDtos.Detail after=json.readValue(get(onboarding()+"/"+before.onboarding().id(),token("alice")).body(),OnboardingDtos.Detail.class);
        assertThat(after.tasks()).hasSize(1);
        assertThat(after.tasks().getFirst().title()).isEqualTo("Original task");
        assertThat(after.onboarding().templateVersionId()).isEqualTo(template.versionId());
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){
            bind(c,"alice",A);assertThatThrownBy(()->s.executeUpdate("UPDATE onboarding_template_versions SET name='overwrite'")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");c.rollback();
        }
    }
    @Test void mandatoryAcknowledgementVerificationAndHistoryGateCompletion()throws Exception{
        Employee e=linkedEmployee("VerifiedJoiner",1);OnboardingDtos.Template template=createChecklist("Verify required",List.of(task("Read joining guidance",true,true)));
        OnboardingDtos.Detail instance=startOnboarding(e.id(),template.versionId());UUID id=instance.onboarding().id();OnboardingDtos.Task task=instance.tasks().getFirst();
        assertThat(send("POST",onboarding()+"/"+id+"/complete",token("alice"),new OnboardingDtos.Complete(0L,null)).statusCode()).isEqualTo(400);
        assertThat(send("POST",onboarding()+"/tasks/"+task.id()+"/actions",token("ess1"),new OnboardingDtos.Action("SUBMIT",null,false,0L)).statusCode()).isEqualTo(400);
        var submitted=send("POST",onboarding()+"/tasks/"+task.id()+"/actions",token("ess1"),new OnboardingDtos.Action("SUBMIT","Acknowledged",true,0L));
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        assertThat(submitted.body()).contains("PENDING_VERIFICATION");
        assertThat(send("POST",onboarding()+"/"+id+"/complete",token("alice"),new OnboardingDtos.Complete(1L,null)).statusCode()).isEqualTo(400);
        assertThat(send("POST",onboarding()+"/tasks/"+task.id()+"/actions",token("ess2"),new OnboardingDtos.Action("VERIFY",null,false,1L)).statusCode()).isEqualTo(404);
        var verified=send("POST",onboarding()+"/tasks/"+task.id()+"/actions",token("alice"),new OnboardingDtos.Action("VERIFY","Reviewed",false,1L));
        assertThat(verified.statusCode()).as(verified.body()).isEqualTo(200);
        var complete=send("POST",onboarding()+"/"+id+"/complete",token("alice"),new OnboardingDtos.Complete(2L,"Complete"));
        assertThat(complete.statusCode()).as(complete.body()).isEqualTo(200);
        OnboardingDtos.Detail result=json.readValue(complete.body(),OnboardingDtos.Detail.class);
        assertThat(result.onboarding().status()).isEqualTo("COMPLETED");assertThat(result.onboarding().percentage()).isEqualTo(100);
        assertThat(result.history()).extracting(OnboardingDtos.Event::action).contains("STARTED","SUBMIT","VERIFY","COMPLETE");
        Employee unchanged=json.readValue(get(people(A)+"/"+e.id(),token("alice")).body(),Employee.class);
        assertThat(unchanged.employmentStatus()).isEqualTo("ACTIVE");assertThat(unchanged.recordStatus()).isEqualTo("ACTIVE");
    }
    @Test void onboardingAndTasksDenyOtherEmployeesBranchesAndTenants()throws Exception{
        Employee one=linkedEmployee("ScopedOnboarding",1);linkedEmployee("OtherEssEmployee",2);
        OnboardingDtos.Template template=createChecklist("Scoped checklist",List.of(task("Private task",false,false)));
        OnboardingDtos.Detail detail=startOnboarding(one.id(),template.versionId());
        assertThat(get(ess()+"/onboarding/"+detail.onboarding().id(),token("ess2")).statusCode()).isEqualTo(404);
        assertThat(send("POST",onboarding()+"/tasks/"+detail.tasks().getFirst().id()+"/actions",token("ess2"),new OnboardingDtos.Action("COMPLETE",null,true,0L)).statusCode()).isEqualTo(404);
        assertThat(get("/api/v1/tenant/"+B+"/onboarding/"+detail.onboarding().id(),token("bob")).statusCode()).isEqualTo(404);
        Employee remote=createEmployee(A,"alice",1,2,"BranchRestricted");
        OnboardingDtos.Template hr=createChecklist("Branch HR checklist",List.of(new OnboardingDtos.TaskInput("HR task",null,"HR","HR",null,true,false,false,"START_DATE",0)));
        OnboardingDtos.Detail other=startOnboarding(remote.id(),hr.versionId());
        assertThat(get(onboarding()+"/"+other.onboarding().id(),token("branch")).statusCode()).isEqualTo(404);
    }
    @Test void onboardingStartRetriesAndOptionalTaskRulesAreSafe()throws Exception{
        Employee e=linkedEmployee("RetryJoiner",1);OnboardingDtos.Template template=createChecklist("Retry checklist",List.of(task("Required item",false,false)));
        OnboardingDtos.Start start=new OnboardingDtos.Start(UUID.randomUUID(),e.id(),template.versionId(),aliceMembership(),LocalDate.now(ZoneOffset.UTC),LocalDate.now(ZoneOffset.UTC).plusDays(7));
        var a=send("POST",onboarding(),token("alice"),start);var b=send("POST",onboarding(),token("alice"),start);
        assertThat(a.statusCode()).as(a.body()).isEqualTo(200);assertThat(b.statusCode()).as(b.body()).isEqualTo(200);
        OnboardingDtos.Detail detail=json.readValue(a.body(),OnboardingDtos.Detail.class);
        assertThat(detail.onboarding().id()).isEqualTo(json.readValue(b.body(),OnboardingDtos.Detail.class).onboarding().id());
        assertThat(send("POST",onboarding()+"/tasks/"+detail.tasks().getFirst().id()+"/actions",token("ess1"),new OnboardingDtos.Action("SKIP",null,false,0L)).statusCode()).isEqualTo(400);
    }
    @Test void notificationsAreRecipientBoundReadAndDeduplicated()throws Exception{
        Employee e=linkedEmployee("NoticeRecipient",1);OnboardingDtos.Template template=createChecklist("Notify checklist",List.of(task("Notification task",false,false)));
        OnboardingDtos.Detail detail=startOnboarding(e.id(),template.versionId());
        String path=ess()+"/notifications";var notices=get(path,token("ess1"));
        assertThat(notices.statusCode()).as(notices.body()).isEqualTo(200);
        @SuppressWarnings("unchecked") Map<String,Object> result=json.readValue(notices.body(),Map.class);
        @SuppressWarnings("unchecked") List<Map<String,Object>> items=(List<Map<String,Object>>)result.get("items");
        assertThat(items).isNotEmpty();String id=(String)items.getFirst().get("id");
        assertThat(send("POST",path+"/"+id+"/read",token("ess2"),Map.of()).statusCode()).isEqualTo(404);
        assertThat(send("POST",path+"/"+id+"/read",token("ess1"),Map.of()).statusCode()).isEqualTo(200);
        assertThat(get(path,token("ess2")).body()).doesNotContain("Notification task");
        assertThat(get(ess()+"/dashboard",token("ess1")).statusCode()).isEqualTo(200);
    }
    @Test void absentDocumentServicesAndForeignTemplateReferencesFailClosed()throws Exception{
        OnboardingDtos.TaskInput document=new OnboardingDtos.TaskInput("Identity verification",null,"DOCUMENT","EMPLOYEE",null,true,true,false,"START_DATE",0);
        assertThat(send("POST",onboarding()+"/templates",token("alice"),templateInput("NO_DOCUMENT","No placeholder",0,List.of(document))).statusCode()).isEqualTo(409);
        OnboardingDtos.TemplateInput foreign=new OnboardingDtos.TemplateInput("FOREIGN_SCOPE","Invalid scope",null,masterId(2,1,1),null,null,null,null,0,List.of(task("Scoped",false,false)));
        assertThat(send("POST",onboarding()+"/templates",token("alice"),foreign).statusCode()).isEqualTo(400);
        @SuppressWarnings("unchecked") Map<String,Object> unsupported=json.readValue(json.writeValueAsString(templateInput("UNSUPPORTED","Unsupported document configuration",0,List.of(task("Document requirement",false,false)))),Map.class);
        @SuppressWarnings("unchecked") List<Map<String,Object>> unsupportedTasks=(List<Map<String,Object>>)unsupported.get("tasks");
        unsupportedTasks.getFirst().put("documentRequired",true);
        assertThat(send("POST",onboarding()+"/templates",token("alice"),unsupported).statusCode()).isEqualTo(400);
    }
    @Test void hrCannotVerifyOwnSubmissionAndOptionalTasksDoNotBlockFinalization()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"HrReviewSeparation");
        OnboardingDtos.TaskInput required=new OnboardingDtos.TaskInput("HR confirmation",null,"HR","HR",null,true,true,false,"START_DATE",0);
        OnboardingDtos.TaskInput optional=new OnboardingDtos.TaskInput("Optional orientation",null,"GENERAL","HR",null,false,false,false,"START_DATE",1);
        OnboardingDtos.Template template=createChecklist("Separation checklist",List.of(required,optional));
        OnboardingDtos.Detail detail=startOnboarding(e.id(),template.versionId());UUID task=detail.tasks().getFirst().id();
        assertThat(send("POST",onboarding()+"/tasks/"+task+"/actions",token("alice"),new OnboardingDtos.Action("SUBMIT",null,false,0L)).statusCode()).isEqualTo(200);
        var self=send("POST",onboarding()+"/tasks/"+task+"/actions",token("alice"),new OnboardingDtos.Action("VERIFY",null,false,1L));
        assertThat(self.statusCode()).as(self.body()).isEqualTo(403);assertThat(self.body()).contains("SELF_VERIFICATION_DENIED");
        assertThat(send("POST",onboarding()+"/tasks/"+task+"/actions",token("branch"),new OnboardingDtos.Action("VERIFY","Independent review",false,1L)).statusCode()).isEqualTo(200);
        var complete=send("POST",onboarding()+"/"+detail.onboarding().id()+"/complete",token("alice"),new OnboardingDtos.Complete(2L,null));
        assertThat(complete.statusCode()).as(complete.body()).isEqualTo(200);
        OnboardingDtos.Detail result=json.readValue(complete.body(),OnboardingDtos.Detail.class);
        assertThat(result.tasks().get(1).status()).isEqualTo("SKIPPED");assertThat(result.onboarding().percentage()).isEqualTo(100);
    }
    @Test void templateDeactivationAndOnboardingCancellationAreExplicit()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"CancelledJoining");
        OnboardingDtos.TaskInput task=new OnboardingDtos.TaskInput("Manual HR task",null,"HR","HR",null,true,false,false,"START_DATE",0);
        OnboardingDtos.Template template=createChecklist("Cancellable checklist",List.of(task));
        assertThat(send("PATCH",onboarding()+"/templates/"+template.id()+"/status",token("alice"),new OnboardingDtos.TemplateStatus("INACTIVE",1)).statusCode()).isEqualTo(200);
        OnboardingDtos.Start start=new OnboardingDtos.Start(UUID.randomUUID(),e.id(),template.versionId(),aliceMembership(),LocalDate.now(ZoneOffset.UTC),LocalDate.now(ZoneOffset.UTC).plusDays(7));
        assertThat(send("POST",onboarding(),token("alice"),start).statusCode()).isEqualTo(400);
        send("PATCH",onboarding()+"/templates/"+template.id()+"/status",token("alice"),new OnboardingDtos.TemplateStatus("ACTIVE",1));
        OnboardingDtos.Detail detail=startOnboarding(e.id(),template.versionId());
        var cancelled=send("POST",onboarding()+"/"+detail.onboarding().id()+"/cancel",token("alice"),new OnboardingDtos.Complete(0L,"Joining postponed"));
        assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(200);
        assertThat(json.readValue(cancelled.body(),OnboardingDtos.Detail.class).onboarding().status()).isEqualTo("CANCELLED");
        assertThat(send("POST",onboarding()+"/tasks/"+detail.tasks().getFirst().id()+"/actions",token("alice"),new OnboardingDtos.Action("COMPLETE",null,false,1L)).statusCode()).isEqualTo(400);
    }

    private String ess(){return "/api/v1/tenant/"+A+"/me";}
    private String onboarding(){return "/api/v1/tenant/"+A+"/onboarding";}
    private UUID essMembership(int number){return UUID.fromString(String.format("40000000-0000-0000-0000-%012d",10+number));}
    private UUID aliceMembership()throws SQLException{
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");Statement s=c.createStatement();ResultSet r=s.executeQuery("SELECT id FROM tenant_memberships WHERE tenant_id='"+A+"' AND user_id='20000000-0000-0000-0000-000000000001'")){r.next();return r.getObject(1,UUID.class);}
    }
    private void link(UUID employee,UUID membership)throws Exception{
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");PreparedStatement p=c.prepareStatement("UPDATE employee_user_links SET status='INACTIVE' WHERE tenant_id=? AND membership_id=? AND status='ACTIVE'")){p.setObject(1,A);p.setObject(2,membership);p.executeUpdate();}
        var response=send("POST",people(A)+"/"+employee+"/account-links",token("alice"),Map.of("membershipId",membership));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }
    private Employee linkedEmployee(String name,int account)throws Exception{Employee e=createEmployee(A,"alice",1,1,name);link(e.id(),essMembership(account));return e;}
    private void setPolicies(Map<String,String> policies)throws Exception{var response=send("PUT","/api/v1/tenant/"+A+"/configuration/ess-field-policies",token("alice"),Map.of("policies",policies));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);}
    private OnboardingDtos.TaskInput task(String name,boolean verify,boolean acknowledge){return new OnboardingDtos.TaskInput(name,null,"GENERAL","EMPLOYEE",null,true,verify,acknowledge,"START_DATE",0);}
    private OnboardingDtos.TemplateInput templateInput(String code,String name,int version,List<OnboardingDtos.TaskInput> tasks){return new OnboardingDtos.TemplateInput(code,name,null,null,null,null,null,null,version,tasks);}
    private OnboardingDtos.Template createChecklist(String name,List<OnboardingDtos.TaskInput> tasks)throws Exception{
        var response=send("POST",onboarding()+"/templates",token("alice"),templateInput("T"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),name,0,tasks));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),OnboardingDtos.Template.class);
    }
    private OnboardingDtos.Detail startOnboarding(UUID employee,UUID template)throws Exception{
        var response=send("POST",onboarding(),token("alice"),new OnboardingDtos.Start(UUID.randomUUID(),employee,template,aliceMembership(),LocalDate.now(ZoneOffset.UTC),LocalDate.now(ZoneOffset.UTC).plusDays(7)));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),OnboardingDtos.Detail.class);
    }

    @Test void timeDefinitionsAreVersionedAndTenantBounded()throws Exception{
        TimeDtos.Definition shift=timeDefinition("SHIFT",new TimeDtos.Configuration(null,null,dayShift(),null));
        assertThat(get(time(B)+"/time/definitions",token("bob")).body()).doesNotContain(shift.id().toString());
        var input=new TimeDtos.DefinitionInput("SHIFT",shift.code(),"Changed shift",LocalDate.now(ZoneOffset.UTC).minusDays(90),1,new TimeDtos.Configuration(null,null,new TimeDtos.Shift("FIXED",java.time.LocalTime.of(8,0),java.time.LocalTime.of(17,0),480,60,120,120,600),null));
        var revised=send("POST",time(A)+"/time/definitions/"+shift.id()+"/versions",token("alice"),input);assertThat(revised.statusCode()).as(revised.body()).isEqualTo(200);
        assertThat(json.readValue(revised.body(),TimeDtos.Definition.class).version()).isEqualTo(2);
        assertThat(send("POST",time(A)+"/time/definitions/"+shift.id()+"/versions",token("alice"),input).statusCode()).isEqualTo(409);
        assertThat(get(time(A)+"/time/definitions",token("ess1")).statusCode()).isEqualTo(403);
    }
    @Test void schedulesRespectDatedBranchesAndRejectConflicts()throws Exception{
        Employee e=createEmployee(A,"alice",1,2,"TimeOutsideBranch");var defs=timeSetup();LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);
        var input=timeAssignment(e.id(),day,defs);assertThat(send("POST",time(A)+"/shift-assignments",token("branch"),input).statusCode()).isEqualTo(404);
        var schedule=assignTime(input);assertThat(schedule.branchId()).isEqualTo(masterId(1,2,2));
        assertThat(send("POST",time(A)+"/shift-assignments",token("alice"),input).statusCode()).isEqualTo(200);
        assertThat(send("POST",time(A)+"/shift-assignments",token("alice"),timeAssignment(e.id(),day,defs)).statusCode()).isEqualTo(409);
        assertThat(get(time(A)+"/shift-schedules?from="+day+"&to="+day,token("branch")).body()).doesNotContain(schedule.id().toString());
        assertThat(get(time(B)+"/attendance/schedules/"+schedule.id(),token("bob")).statusCode()).isEqualTo(404);
    }
    @Test void attendancePairsAreReproducibleAndSourceRetriesAreSafe()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"PunchIntervals");var schedule=assignTime(timeAssignment(e.id(),LocalDate.now(ZoneOffset.UTC).minusDays(2),timeSetup()));
        TimeDtos.PunchInput in=new TimeDtos.PunchInput(schedule.id(),"BIOMETRIC","reader","in","IN",schedule.startAt());
        var first=send("POST",time(A)+"/attendance/punches",token("alice"),in);assertThat(first.statusCode()).as(first.body()).isEqualTo(200);
        assertThat(send("POST",time(A)+"/attendance/punches",token("alice"),in).body()).isEqualTo(first.body());
        timePunch(schedule,"OUT",240,"out1");timePunch(schedule,"IN",300,"in2");timePunch(schedule,"OUT",540,"out2");
        var processed=send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));assertThat(processed.statusCode()).as(processed.body()).isEqualTo(200);
        var detail=json.readValue(get(time(A)+"/attendance/schedules/"+schedule.id(),token("alice")).body(),TimeDtos.Detail.class);
        assertThat(detail.calculation().pairs()).hasSize(2);assertThat(detail.calculation().netMinutes()).isEqualTo(480);assertThat(detail.revisions()).hasSize(1);
        send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));
        assertThat(json.readValue(get(time(A)+"/attendance/schedules/"+schedule.id(),token("alice")).body(),TimeDtos.Detail.class).revisions()).hasSize(1);
        assertThat(send("POST",time(A)+"/attendance/punches",token("alice"),new TimeDtos.PunchInput(schedule.id(),"BIOMETRIC","reader","in","IN",schedule.startAt().plusSeconds(60))).statusCode()).isEqualTo(409);
    }
    @Test void essTimeAccessUsesEmployeeLinkAndServerClock()throws Exception{
        Employee e=linkedEmployee("OwnTime",1);linkedEmployee("OtherOwnTime",2);LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);
        var schedule=assignTime(timeAssignment(e.id(),day,timeSetup()));
        assertThat(get(time(A)+"/me/shifts?from="+day+"&to="+day,token("ess1")).body()).contains(schedule.id().toString());
        assertThat(get(time(A)+"/me/attendance/schedules/"+schedule.id(),token("ess2")).statusCode()).isEqualTo(404);
        assertThat(send("POST",time(A)+"/me/attendance/punches",token("ess1"),new TimeDtos.WebPunch(schedule.id(),UUID.randomUUID(),"IN")).statusCode()).isEqualTo(409);
        assertThat(send("POST",time(A)+"/attendance/punches",token("ess1"),new TimeDtos.PunchInput(schedule.id(),"MANUAL","browser","forged","IN",schedule.startAt())).statusCode()).isEqualTo(403);
    }
    @Test void calendarOffDaysAndHolidaysAreFrozen()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"HolidayTime");LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);var defs=timeSetup();
        var holiday=timeDefinition("HOLIDAY_CALENDAR",new TimeDtos.Configuration(null,new TimeDtos.HolidayCalendar(day.getYear(),"IN",null,null,"HOLIDAY_WINS",List.of(new TimeDtos.Holiday("Synthetic holiday",day,"COMPANY",false,false))),null,null));
        var basic=timeAssignment(e.id(),day,defs);var assignment=new TimeDtos.Assignment(basic.requestKey(),basic.employeeIds(),day,day,basic.shiftVersionId(),basic.workCalendarVersionId(),holiday.versionId(),basic.policyVersionId(),"Asia/Kolkata","Calendar test");
        var schedule=assignTime(assignment);assertThat(schedule.dayType()).isEqualTo("HOLIDAY");
        send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));
        var detail=json.readValue(get(time(A)+"/attendance/schedules/"+schedule.id(),token("alice")).body(),TimeDtos.Detail.class);assertThat(detail.calculation().status()).isEqualTo("HOLIDAY");
        assertThat(send("POST",time(A)+"/time/definitions/"+holiday.id()+"/versions",token("alice"),new TimeDtos.DefinitionInput(holiday.kind(),holiday.code(),holiday.name(),holiday.effectiveFrom(),1,new TimeDtos.Configuration(null,new TimeDtos.HolidayCalendar(day.getYear(),"IN",null,null,"HOLIDAY_WINS",List.of()),null,null))).statusCode()).isEqualTo(200);
        assertThat(json.readValue(get(time(A)+"/attendance/schedules/"+schedule.id(),token("alice")).body(),TimeDtos.Detail.class).schedule().dayType()).isEqualTo("HOLIDAY");
    }
    @Test void finalizedSnapshotsBlockNewPunchesAndReprocessingUntilControlledReopen()throws Exception{
        LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(15);Employee e=isolatedEmployee("HistoricTime",day.minusDays(1));
        var schedule=assignTime(timeAssignment(e.id(),day,timeSetup()));timePunch(schedule,"IN",0,"in");timePunch(schedule,"OUT",540,"out");
        send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));
        var response=send("POST",time(A)+"/attendance/periods",token("alice"),new TimeDtos.PeriodInput(e.legalEntityId(),"Synthetic finalization",day,day));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var period=json.readValue(response.body(),TimeDtos.Period.class);
        var finalized=send("POST",time(A)+"/attendance/periods/"+period.id()+"/finalize",token("alice"),new TimeDtos.PeriodAction(0L,"Reviewed synthetic attendance"));assertThat(finalized.statusCode()).as(finalized.body()).isEqualTo(200);
        assertThat(send("POST",time(A)+"/attendance/punches",token("alice"),new TimeDtos.PunchInput(schedule.id(),"MANUAL","test","late-event","IN",schedule.startAt().plusSeconds(60))).statusCode()).isEqualTo(409);
        assertThat(send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id()))).statusCode()).isEqualTo(409);
        assertThat(send("POST",time(A)+"/attendance/periods/"+period.id()+"/reopen",token("ess1"),new TimeDtos.PeriodAction(1L,"Unauthorized reopen")).statusCode()).isEqualTo(403);
        assertThat(send("POST",time(A)+"/attendance/periods/"+period.id()+"/reopen",token("alice"),new TimeDtos.PeriodAction(1L,"Correction approved for test")).statusCode()).isEqualTo(200);
        assertThat(send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id()))).statusCode()).isEqualTo(200);
    }
    @Test void regularizationUsesSharedApprovalAndPreservesRawPunches()throws Exception{
        Employee e=linkedEmployee("CorrectedTime",1);var route=workflowRoute("REGULARIZATION");var defs=new ArrayList<>(timeSetup());
        defs.set(2,timeDefinition("ATTENDANCE_POLICY",new TimeDtos.Configuration(null,null,null,new TimeDtos.AttendancePolicy(480,240,15,10,30,true,false,10,route.versionId()))));
        var schedule=assignTime(timeAssignment(e.id(),LocalDate.now(ZoneOffset.UTC).minusDays(2),defs));timePunch(schedule,"IN",0,"in");send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));
        var body=new TimeDtos.RegularizationInput(UUID.randomUUID(),schedule.id(),"OUT",schedule.endAt(),"Forgot to record departure");var response=send("POST",time(A)+"/me/attendance/regularization",token("ess1"),body);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var request=json.readTree(response.body());
        assertThat(send("POST",time(A)+"/me/attendance/regularization",token("ess1"),body).statusCode()).isEqualTo(200);
        UUID workflow=UUID.fromString(request.get("workflow_id").asText());assertThat(send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("branch"),new WorkflowService.Decision("APPROVE","Not assigned",0L)).statusCode()).isEqualTo(403);
        var approved=send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Reviewed missing departure",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        var detail=json.readValue(get(time(A)+"/attendance/schedules/"+schedule.id(),token("alice")).body(),TimeDtos.Detail.class);assertThat(detail.revisions()).hasSize(2);assertThat(detail.revisions().getFirst().status()).isEqualTo("PRESENT");assertThat(detail.punches()).hasSize(2);assertThat(detail.punches()).extracting(TimeDtos.Punch::source).contains("APPROVED_CORRECTION");
        assertThat(send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Repeated approval",0L)).statusCode()).isEqualTo(409);
    }
    @Test void leaveReservationsApprovalAndCancellationReconcileExactlyOnce()throws Exception{
        Employee e=linkedEmployee("LeaveLifecycle",1);LocalDate day=LocalDate.now(ZoneOffset.UTC).plusDays(1);var setup=leaveSetup(e.id(),day,day.plusDays(1));assignTime(timeAssignment(e.id(),day,timeSetup()));
        var input=new LeaveDtos.Application(UUID.randomUUID(),setup.leaveTypeId(),day,day,"FULL","Synthetic leave",false);
        var insufficient=send("POST",time(A)+"/me/leave-requests",token("ess1"),input);assertThat(insufficient.statusCode()).as(insufficient.body()).isEqualTo(409);
        var adjustment=new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),setup.leaveTypeId(),day.getYear(),new BigDecimal("2.0000"),"Opening entitlement for test");assertThat(send("POST",time(A)+"/leave-adjustments",token("alice"),adjustment).statusCode()).isEqualTo(200);assertThat(send("POST",time(A)+"/leave-adjustments",token("alice"),adjustment).statusCode()).isEqualTo(200);
        var created=send("POST",time(A)+"/me/leave-requests",token("ess1"),input);assertThat(created.statusCode()).as(created.body()).isEqualTo(200);LeaveDtos.Request request=json.readValue(created.body(),LeaveDtos.Request.class);assertThat(request.status()).isEqualTo("PENDING_APPROVAL");
        assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).reserved()).isEqualByComparingTo("1");assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("1");
        assertThat(send("POST",time(A)+"/me/leave-requests",token("ess1"),new LeaveDtos.Application(UUID.randomUUID(),setup.leaveTypeId(),day,day,"AM","Overlapping half day",false)).statusCode()).isEqualTo(409);
        assertThat(get(time(B)+"/leave-requests/"+request.id(),token("bob")).statusCode()).isEqualTo(404);
        var approved=send("POST",time(A)+"/workflows/"+request.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Approved test leave",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).reserved()).isEqualByComparingTo("0");assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("1");
        var approvedRequest=json.readValue(get(time(A)+"/me/leave-requests/"+request.id(),token("ess1")).body(),LeaveDtos.Detail.class).request();
        var cancel=send("POST",time(A)+"/me/leave-requests/"+request.id()+"/cancel",token("ess1"),new LeaveDtos.Command(approvedRequest.version(),"Plans changed"));assertThat(cancel.statusCode()).as(cancel.body()).isEqualTo(200);
        WorkflowService.Request cancellation=Arrays.stream(json.readValue(get(time(A)+"/workflows/inbox",token("alice")).body(),WorkflowService.Request[].class)).filter(w->w.domain().equals("LEAVE_CANCELLATION")&&w.employeeId().equals(e.id())&&w.status().equals("PENDING")).findFirst().orElseThrow();
        assertThat(send("POST",time(A)+"/workflows/"+cancellation.id()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Cancellation verified",0L)).statusCode()).isEqualTo(200);
        assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("2");assertThat(send("POST",time(A)+"/workflows/"+cancellation.id()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Duplicate cancellation",0L)).statusCode()).isEqualTo(409);
    }
    @Test void pendingLeaveWithdrawalAndEmployeeBalancesArePrivate()throws Exception{
        Employee e=linkedEmployee("WithdrawLeave",1);linkedEmployee("PrivateBalances",2);LocalDate day=LocalDate.now(ZoneOffset.UTC).plusDays(2);var setup=leaveSetup(e.id(),day,day);assignTime(timeAssignment(e.id(),day,timeSetup()));send("POST",time(A)+"/leave-adjustments",token("alice"),new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),setup.leaveTypeId(),day.getYear(),BigDecimal.ONE,"One day"));
        var response=send("POST",time(A)+"/me/leave-requests",token("ess1"),new LeaveDtos.Application(UUID.randomUUID(),setup.leaveTypeId(),day,day,"AM","Half day test",false));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var request=json.readValue(response.body(),LeaveDtos.Request.class);assertThat(request.units()).isEqualByComparingTo("0.5");
        assertThat(get(time(A)+"/me/leave-requests/"+request.id(),token("ess2")).statusCode()).isEqualTo(404);assertThat(get(time(A)+"/leave-balances/"+e.id()+"?year="+day.getYear(),token("ess2")).statusCode()).isEqualTo(403);
        var cancelled=send("POST",time(A)+"/me/leave-requests/"+request.id()+"/cancel",token("ess1"),new LeaveDtos.Command(request.version(),"Withdraw pending leave"));assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(200);assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("1");
        assertThat(send("POST",time(A)+"/workflows/"+request.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Cannot approve withdrawn leave",0L)).statusCode()).isEqualTo(409);
    }
    @Test void monthlyAccrualProratesJoiningAndCannotCreditTwice()throws Exception{
        java.time.YearMonth month=java.time.YearMonth.now(ZoneOffset.UTC).minusMonths(1);LocalDate joined=month.atDay(16);Employee e=isolatedEmployee("ProratedAccrual",joined);var setup=leaveSetup(e.id(),joined,month.atEndOfMonth());
        var first=send("POST",time(A)+"/leave-accruals",token("alice"),new LeaveDtos.Accrual(month));assertThat(first.statusCode()).as(first.body()).isEqualTo(200);assertThat(Integer.parseInt(first.body())).isGreaterThanOrEqualTo(1);
        var second=send("POST",time(A)+"/leave-accruals",token("alice"),new LeaveDtos.Accrual(month));assertThat(second.statusCode()).as(second.body()).isEqualTo(200);assertThat(second.body()).isEqualTo("0");
        var balances=json.readValue(get(time(A)+"/leave-balances/"+e.id()+"?year="+month.getYear(),token("alice")).body(),LeaveDtos.Balance[].class);var balance=Arrays.stream(balances).filter(b->b.leaveTypeId().equals(setup.leaveTypeId())).findFirst().orElseThrow();
        BigDecimal expected=new BigDecimal("2").multiply(BigDecimal.valueOf(month.lengthOfMonth()-15)).divide(BigDecimal.valueOf(month.lengthOfMonth()),4,java.math.RoundingMode.HALF_UP);assertThat(balance.available()).isEqualByComparingTo(expected);
    }
    @Test void twoRequestsCannotReserveTheSameAvailableBalance()throws Exception{
        Employee e=linkedEmployee("ConcurrentLeave",1);LocalDate day=LocalDate.now(ZoneOffset.UTC).plusDays(3);var setup=leaveSetup(e.id(),day,day.plusDays(1));var defs=timeSetup();assignTime(timeAssignment(e.id(),day,defs));assignTime(timeAssignment(e.id(),day.plusDays(1),defs));
        send("POST",time(A)+"/leave-adjustments",token("alice"),new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),setup.leaveTypeId(),day.getYear(),BigDecimal.ONE,"One day available"));
        String bearer=token("ess1");List<java.util.concurrent.CompletableFuture<HttpResponse<String>>> requests=new ArrayList<>();
        for(LocalDate requested:List.of(day,day.plusDays(1))){String body=json.writeValueAsString(new LeaveDtos.Application(UUID.randomUUID(),setup.leaveTypeId(),requested,requested,"FULL","Concurrent reservation",false));var req=HttpRequest.newBuilder(URI.create(base()+time(A)+"/me/leave-requests")).header("Authorization","Bearer "+bearer).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();requests.add(http.sendAsync(req,HttpResponse.BodyHandlers.ofString()));}
        var results=requests.stream().map(java.util.concurrent.CompletableFuture::join).toList();assertThat(results.stream().map(HttpResponse::statusCode).toList()).containsExactlyInAnyOrder(200,409);assertThat(ownBalance(setup.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("0");
    }
    @Test void approvedHolidayWorkCreditsCompOffOnceWithoutSalaryProcessing()throws Exception{
        LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);Employee e=isolatedEmployee("CompOffWork",day.minusDays(1));link(e.id(),essMembership(1));var leave=leaveSetup(e.id(),day,day);var defs=timeSetup();
        var holiday=timeDefinition("HOLIDAY_CALENDAR",new TimeDtos.Configuration(null,new TimeDtos.HolidayCalendar(day.getYear(),"IN",null,null,"HOLIDAY_WINS",List.of(new TimeDtos.Holiday("Synthetic qualifying holiday",day,"COMPANY",false,false))),null,null));var basic=timeAssignment(e.id(),day,defs);
        var schedule=assignTime(new TimeDtos.Assignment(basic.requestKey(),basic.employeeIds(),day,day,basic.shiftVersionId(),basic.workCalendarVersionId(),holiday.versionId(),basic.policyVersionId(),basic.timeZone(),basic.reason()));timePunch(schedule,"IN",0,"in");timePunch(schedule,"OUT",540,"out");send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));
        var periodResponse=send("POST",time(A)+"/attendance/periods",token("alice"),new TimeDtos.PeriodInput(e.legalEntityId(),"Comp-off qualification",day,day));assertThat(periodResponse.statusCode()).as(periodResponse.body()).isEqualTo(200);var period=json.readValue(periodResponse.body(),TimeDtos.Period.class);assertThat(send("POST",time(A)+"/attendance/periods/"+period.id()+"/finalize",token("alice"),new TimeDtos.PeriodAction(0L,"Reviewed qualifying holiday work")).statusCode()).isEqualTo(200);
        var route=workflowRoute("OVERTIME");var policyResponse=send("POST",time(A)+"/overtime-policies",token("alice"),new OvertimeService.PolicyInput("OT"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic comp-off policy",LocalDate.now(ZoneOffset.UTC).minusDays(100),0,new OvertimeService.Rules(60,480,30,route.versionId(),true,leave.versionId(),480,null,null)));assertThat(policyResponse.statusCode()).as(policyResponse.body()).isEqualTo(200);var policy=json.readValue(policyResponse.body(),OvertimeService.Policy.class);
        var input=new OvertimeService.Input(UUID.randomUUID(),schedule.id(),policy.versionId(),480,"COMP_OFF","Approved holiday coverage");var response=send("POST",time(A)+"/me/overtime-requests",token("ess1"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var request=json.readValue(response.body(),OvertimeService.Request.class);
        var approval=send("POST",time(A)+"/workflows/"+request.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Verified finalized work",0L));assertThat(approval.statusCode()).as(approval.body()).isEqualTo(200);assertThat(ownBalance(leave.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("1");
        assertThat(send("POST",time(A)+"/workflows/"+request.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Duplicate",0L)).statusCode()).isEqualTo(409);
        assertThat(send("POST",time(A)+"/me/overtime-requests",token("ess1"),new OvertimeService.Input(UUID.randomUUID(),schedule.id(),policy.versionId(),480,"OVERTIME","Do not double compensate")).statusCode()).isEqualTo(409);
        assertThat(get(time(B)+"/overtime-requests",token("bob")).body()).doesNotContain(request.id().toString());
    }
    @Test void approvedHalfDayAdjustsWorkingWindowAndFullLeaveSynchronizesAttendance()throws Exception{
        Employee e=linkedEmployee("LeaveAttendanceSync",1);LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);var setup=leaveSetup(e.id(),day,day.plusDays(1));var defs=timeSetup();var half=assignTime(timeAssignment(e.id(),day,defs));var full=assignTime(timeAssignment(e.id(),day.plusDays(1),defs));timePunch(half,"IN",0,"in");timePunch(half,"OUT",270,"out");
        send("POST",time(A)+"/leave-adjustments",token("alice"),new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),setup.leaveTypeId(),day.getYear(),new BigDecimal("2"),"Two test days"));
        for(var input:List.of(new LeaveDtos.Application(UUID.randomUUID(),setup.leaveTypeId(),day,day,"PM","Afternoon leave",false),new LeaveDtos.Application(UUID.randomUUID(),setup.leaveTypeId(),day.plusDays(1),day.plusDays(1),"FULL","Full-day leave",false))){var response=send("POST",time(A)+"/me/leave-requests",token("ess1"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var request=json.readValue(response.body(),LeaveDtos.Request.class);var decision=send("POST",time(A)+"/workflows/"+request.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Reviewed test leave",0L));assertThat(decision.statusCode()).as(decision.body()).isEqualTo(200);}
        var halfDetail=json.readValue(get(time(A)+"/attendance/schedules/"+half.id(),token("alice")).body(),TimeDtos.Detail.class);assertThat(halfDetail.calculation().status()).isEqualTo("PRESENT");assertThat(halfDetail.calculation().netMinutes()).isEqualTo(240);assertThat(halfDetail.calculation().exceptions()).contains("PARTIAL_LEAVE").doesNotContain("EARLY_OUT","LATE");
        var fullDetail=json.readValue(get(time(A)+"/attendance/schedules/"+full.id(),token("alice")).body(),TimeDtos.Detail.class);assertThat(fullDetail.calculation().status()).isEqualTo("ON_LEAVE");assertThat(fullDetail.calculation().leave()).hasSize(1);
        String report=get(time(A)+"/reports/attendance.csv?from="+day+"&to="+day.plusDays(1),token("alice")).body();assertThat(report).contains("ON_LEAVE",e.employeeCode(),"\"240\"");assertThat(get(time(A)+"/reports/attendance.csv?from="+day+"&to="+day,token("ess1")).statusCode()).isEqualTo(403);
    }
    @Test void overnightScheduleRetainsOneWorkDateAcrossMidnight()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"OvernightSchedule");LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);var defs=new ArrayList<>(timeSetup());defs.set(0,timeDefinition("SHIFT",new TimeDtos.Configuration(null,null,new TimeDtos.Shift("OVERNIGHT",java.time.LocalTime.of(22,0),java.time.LocalTime.of(6,0),420,60,120,120,600),null)));defs.set(2,timeDefinition("ATTENDANCE_POLICY",new TimeDtos.Configuration(null,null,null,new TimeDtos.AttendancePolicy(420,210,15,10,30,true,false))));var schedule=assignTime(timeAssignment(e.id(),day,defs));
        assertThat(java.time.Duration.between(schedule.startAt(),schedule.endAt()).toHours()).isEqualTo(8);assertThat(schedule.endAt().atZone(java.time.ZoneId.of(schedule.timeZone())).toLocalDate()).isEqualTo(day.plusDays(1));timePunch(schedule,"IN",0,"in");timePunch(schedule,"OUT",480,"out");
        var processed=send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));assertThat(processed.statusCode()).as(processed.body()).isEqualTo(200);var detail=json.readValue(get(time(A)+"/attendance/schedules/"+schedule.id(),token("alice")).body(),TimeDtos.Detail.class);assertThat(detail.revisions().getFirst().workDate()).isEqualTo(day);assertThat(detail.calculation().netMinutes()).isEqualTo(420);
    }
    @Test void historicalBranchScopeUsesTheAssignmentOnTheWorkDate()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"TimeTransfer");LocalDate before=LocalDate.now(ZoneOffset.UTC).minusDays(2),after=before.plusDays(1);Employment next=registration(1,2,"TimeTransfer",false,null).employment();var changed=send("PATCH",people(A)+"/"+e.id()+"/employment",token("alice"),new EmploymentChange(next,after,"Transfer before time scheduling",e.version()));assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);var defs=timeSetup();
        var old=send("POST",time(A)+"/shift-assignments",token("branch"),timeAssignment(e.id(),before,defs));assertThat(old.statusCode()).as(old.body()).isEqualTo(200);var schedule=json.readValue(old.body(),TimeDtos.Schedule[].class)[0];assertThat(schedule.branchId()).isEqualTo(masterId(1,2,1));
        assertThat(send("POST",time(A)+"/shift-assignments",token("branch"),timeAssignment(e.id(),after,defs)).statusCode()).isEqualTo(404);assertThat(get(time(A)+"/attendance/schedules/"+schedule.id(),token("branch")).statusCode()).isEqualTo(200);
    }
    @Test void tenantsCanHaveDifferentPoliciesButCannotCrossReferenceVersions()throws Exception{
        var a=timeSetup();var body=new TimeDtos.DefinitionInput("ATTENDANCE_POLICY","BP"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Tenant B distinct hours",LocalDate.now(ZoneOffset.UTC).minusDays(100),0,new TimeDtos.Configuration(null,null,null,new TimeDtos.AttendancePolicy(300,150,0,0,0,false,false)));var response=send("POST",time(B)+"/time/definitions",token("bob"),body);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var other=json.readValue(response.body(),TimeDtos.Definition.class);assertThat(other.configuration().attendancePolicy().fullDayMinutes()).isEqualTo(300);assertThat(a.get(2).configuration().attendancePolicy().fullDayMinutes()).isEqualTo(480);
        Employee e=createEmployee(A,"alice",1,1,"ForeignTimePolicy");var input=timeAssignment(e.id(),LocalDate.now(ZoneOffset.UTC).minusDays(2),a);var foreign=new TimeDtos.Assignment(input.requestKey(),input.employeeIds(),input.fromDate(),input.toDate(),input.shiftVersionId(),input.workCalendarVersionId(),null,other.versionId(),input.timeZone(),input.reason());assertThat(send("POST",time(A)+"/shift-assignments",token("alice"),foreign).statusCode()).isEqualTo(404);
    }
    @Test void leaveRequesterCannotApproveThemselvesAndFailureReservesNothing()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"IndependentApproval");link(e.id(),aliceMembership());LocalDate day=LocalDate.now(ZoneOffset.UTC).plusDays(1);var policy=leaveSetup(e.id(),day,day);assignTime(timeAssignment(e.id(),day,timeSetup()));send("POST",time(A)+"/leave-adjustments",token("alice"),new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),policy.leaveTypeId(),day.getYear(),BigDecimal.ONE,"Independent approval test"));
        var response=send("POST",time(A)+"/me/leave-requests",token("alice"),new LeaveDtos.Application(UUID.randomUUID(),policy.leaveTypeId(),day,day,"FULL","Cannot route to myself",false));assertThat(response.statusCode()).as(response.body()).isEqualTo(409);
        var balances=json.readValue(get(time(A)+"/leave-balances/"+e.id()+"?year="+day.getYear(),token("alice")).body(),LeaveDtos.Balance[].class);var balance=Arrays.stream(balances).filter(b->b.leaveTypeId().equals(policy.leaveTypeId())).findFirst().orElseThrow();assertThat(balance.available()).isEqualByComparingTo("1");assertThat(balance.reserved()).isEqualByComparingTo("0");
    }
    @Test void leaveEnrollmentCanEndAndNewPolicyStartsWithoutOverlappingHistory()throws Exception{
        Employee e=linkedEmployee("LeavePolicyTransition",1);LocalDate day=LocalDate.now(ZoneOffset.UTC);var old=leaveSetup(e.id(),day,day.plusDays(3));var enrolled=json.readTree(get(time(A)+"/leave-enrollments?employeeId="+e.id(),token("alice")).body()).get(0);assertThat(enrolled.get("from_date").asText()).isEqualTo(day.toString());assertThat(enrolled.get("to_date").asText()).isEqualTo(day.plusDays(3).toString());UUID enrollment=UUID.fromString(enrolled.get("id").asText());
        var end=send("PATCH",time(A)+"/leave-enrollments/"+enrollment+"/end",token("alice"),new LeaveDtos.EnrollmentEnd(day,0L,"Policy changes tomorrow"));assertThat(end.statusCode()).as(end.body()).isEqualTo(204);assertThat(send("PATCH",time(A)+"/leave-enrollments/"+enrollment+"/end",token("alice"),new LeaveDtos.EnrollmentEnd(day,0L,"Stale transition")).statusCode()).isEqualTo(409);
        var revised=send("POST",time(A)+"/leave-policies/"+old.id()+"/versions",token("alice"),new LeaveDtos.PolicyInput(old.code(),"New effective leave version",old.leaveTypeId(),day.plusDays(1),1,old.rules()));assertThat(revised.statusCode()).as(revised.body()).isEqualTo(200);var next=json.readValue(revised.body(),LeaveDtos.Policy.class);assertThat(send("POST",time(A)+"/leave-enrollments",token("alice"),new LeaveDtos.EnrollmentInput(e.id(),next.versionId(),day.plusDays(1),day.plusDays(3))).statusCode()).isEqualTo(200);
        var defs=timeSetup();assignTime(timeAssignment(e.id(),day,defs));assignTime(timeAssignment(e.id(),day.plusDays(1),defs));send("POST",time(A)+"/leave-adjustments",token("alice"),new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),old.leaveTypeId(),day.getYear(),new BigDecimal("2"),"Policy transition balance"));
        var today=send("POST",time(A)+"/me/leave-requests/preview",token("ess1"),new LeaveDtos.Application(UUID.randomUUID(),old.leaveTypeId(),day,day,"FULL","Old policy date",false));assertThat(today.statusCode()).as(today.body()).isEqualTo(200);assertThat(json.readValue(today.body(),LeaveDtos.Preview.class).policyVersionId()).isEqualTo(old.versionId());
        var tomorrow=send("POST",time(A)+"/me/leave-requests/preview",token("ess1"),new LeaveDtos.Application(UUID.randomUUID(),old.leaveTypeId(),day.plusDays(1),day.plusDays(1),"FULL","New policy date",false));assertThat(tomorrow.statusCode()).as(tomorrow.body()).isEqualTo(200);assertThat(json.readValue(tomorrow.body(),LeaveDtos.Preview.class).policyVersionId()).isEqualTo(next.versionId());assertThat(send("POST",time(A)+"/me/leave-requests/preview",token("ess1"),new LeaveDtos.Application(UUID.randomUUID(),old.leaveTypeId(),day,day.plusDays(1),"FULL","Crossing a policy boundary",false)).statusCode()).isEqualTo(409);
    }
    @Test void monthlyAccrualStopsAtExitWithoutFailingTheRun()throws Exception{
        java.time.YearMonth month=java.time.YearMonth.now(ZoneOffset.UTC).minusMonths(1);Employee e=isolatedEmployee("ExitMonthAccrual",month.atDay(1));var policy=leaveSetup(e.id(),month.atDay(1),month.atEndOfMonth());Employment exit=new Employment(e.legalEntityId(),e.branchId(),e.departmentId(),e.designationId(),e.jobGradeId(),e.workLocationId(),e.employmentTypeId(),e.employeeCategoryId(),null,e.joiningDate(),"EXITED",e.probationStatus(),null,null);var changed=send("PATCH",people(A)+"/"+e.id()+"/employment",token("alice"),new EmploymentChange(exit,month.atDay(16),"Synthetic mid-month exit",e.version()));assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
        var accrued=send("POST",time(A)+"/leave-accruals",token("alice"),new LeaveDtos.Accrual(month));assertThat(accrued.statusCode()).as(accrued.body()).isEqualTo(200);var balances=json.readValue(get(time(A)+"/leave-balances/"+e.id()+"?year="+month.getYear(),token("alice")).body(),LeaveDtos.Balance[].class);var balance=Arrays.stream(balances).filter(b->b.leaveTypeId().equals(policy.leaveTypeId())).findFirst().orElseThrow();assertThat(balance.available()).isEqualByComparingTo(new BigDecimal("30").divide(BigDecimal.valueOf(month.lengthOfMonth()),4,java.math.RoundingMode.HALF_UP));assertThat(send("POST",time(A)+"/leave-accruals",token("alice"),new LeaveDtos.Accrual(month)).body()).isEqualTo("0");
    }
    @Test void rawAttendanceAndLeaveLedgerCannotBeUpdatedByRuntimeRole()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"ImmutableRawTime");var schedule=assignTime(timeAssignment(e.id(),LocalDate.now(ZoneOffset.UTC).minusDays(2),timeSetup()));timePunch(schedule,"IN",0,"immutable");
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE attendance_raw_events SET punch_type='OUT' WHERE schedule_id='"+schedule.id()+"'")).isInstanceOf(SQLException.class);}c.rollback();bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE leave_ledger_entries SET balance_delta=999 WHERE tenant_id='"+A+"'")).isInstanceOf(SQLException.class);}c.rollback();}
    }
    @Test void unusedScheduleCanBeCancelledAndReplacedWithoutRewritingHistory()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"RescheduledTime");LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(2);var defs=timeSetup();var original=assignTime(timeAssignment(e.id(),day,defs));
        assertThat(send("POST",time(A)+"/shift-schedules/"+original.id()+"/cancel",token("ess1"),new TimeDtos.ScheduleCancel("No HR permission")).statusCode()).isEqualTo(403);
        var cancelled=send("POST",time(A)+"/shift-schedules/"+original.id()+"/cancel",token("alice"),new TimeDtos.ScheduleCancel("Replacing an unused schedule"));assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(204);var old=json.readValue(get(time(A)+"/attendance/schedules/"+original.id(),token("alice")).body(),TimeDtos.Detail.class);assertThat(old.schedule().status()).isEqualTo("CANCELLED");assertThat(old.scheduleHistory()).hasSize(1);
        var replacement=assignTime(timeAssignment(e.id(),day,defs));assertThat(replacement.id()).isNotEqualTo(original.id());timePunch(replacement,"IN",0,"recorded");assertThat(send("POST",time(A)+"/shift-schedules/"+replacement.id()+"/cancel",token("alice"),new TimeDtos.ScheduleCancel("Cannot erase recorded attendance")).statusCode()).isEqualTo(409);assertThat(send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(original.id()))).statusCode()).isEqualTo(409);
    }
    @Test void approvedFutureLeaveCanBeCancelledAfterEmployeeExits()throws Exception{
        Employee e=linkedEmployee("ExitLeaveCancellation",1);LocalDate today=LocalDate.now(ZoneOffset.UTC),day=today.plusDays(1);var policy=leaveSetup(e.id(),day,day);assignTime(timeAssignment(e.id(),day,timeSetup()));send("POST",time(A)+"/leave-adjustments",token("alice"),new LeaveDtos.Adjustment(UUID.randomUUID(),e.id(),policy.leaveTypeId(),day.getYear(),BigDecimal.ONE,"Exit cancellation entitlement"));var created=send("POST",time(A)+"/me/leave-requests",token("ess1"),new LeaveDtos.Application(UUID.randomUUID(),policy.leaveTypeId(),day,day,"FULL","Pre-approved future leave",false));assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var request=json.readValue(created.body(),LeaveDtos.Request.class);assertThat(send("POST",time(A)+"/workflows/"+request.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Approve before exit",0L)).statusCode()).isEqualTo(200);
        Employment exit=new Employment(e.legalEntityId(),e.branchId(),e.departmentId(),e.designationId(),e.jobGradeId(),e.workLocationId(),e.employmentTypeId(),e.employeeCategoryId(),null,e.joiningDate(),"EXITED",e.probationStatus(),null,null);assertThat(send("PATCH",people(A)+"/"+e.id()+"/employment",token("alice"),new EmploymentChange(exit,today,"Exit before future leave",e.version())).statusCode()).isEqualTo(200);var approved=json.readValue(get(time(A)+"/me/leave-requests/"+request.id(),token("ess1")).body(),LeaveDtos.Detail.class).request();var cancellation=send("POST",time(A)+"/me/leave-requests/"+request.id()+"/cancel",token("ess1"),new LeaveDtos.Command(approved.version(),"Refund unused leave after exit"));assertThat(cancellation.statusCode()).as(cancellation.body()).isEqualTo(200);
        var workflow=Arrays.stream(json.readValue(get(time(A)+"/workflows/inbox",token("alice")).body(),WorkflowService.Request[].class)).filter(w->w.domain().equals("LEAVE_CANCELLATION")&&w.employeeId().equals(e.id())&&w.status().equals("PENDING")).findFirst().orElseThrow();var reversed=send("POST",time(A)+"/workflows/"+workflow.id()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Reverse unused approved leave",0L));assertThat(reversed.statusCode()).as(reversed.body()).isEqualTo(200);assertThat(ownBalance(policy.leaveTypeId(),day.getYear()).available()).isEqualByComparingTo("1");
    }
    @Test void unusedScheduleAfterDatedExitDoesNotBecomeAnAbsence()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"ExitedAttendance");LocalDate day=LocalDate.now(ZoneOffset.UTC).minusDays(1);var schedule=assignTime(timeAssignment(e.id(),day,timeSetup()));Employment exit=new Employment(e.legalEntityId(),e.branchId(),e.departmentId(),e.designationId(),e.jobGradeId(),e.workLocationId(),e.employmentTypeId(),e.employeeCategoryId(),null,e.joiningDate(),"EXITED",e.probationStatus(),null,null);assertThat(send("PATCH",people(A)+"/"+e.id()+"/employment",token("alice"),new EmploymentChange(exit,day,"Dated exit precedes unused shift",e.version())).statusCode()).isEqualTo(200);var result=send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(List.of(schedule.id())));assertThat(result.statusCode()).as(result.body()).isEqualTo(200);assertThat(json.readValue(result.body(),TimeDtos.Daily[].class)[0].status()).isEqualTo("NOT_SCHEDULED");
    }
    @Test void runtimeConnectionsUseBoundedOltpQuerySettings()throws Exception{
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){try(ResultSet r=s.executeQuery("SHOW jit")){assertThat(r.next()).isTrue();assertThat(r.getString(1)).isEqualTo("off");}try(ResultSet r=s.executeQuery("SHOW statement_timeout")){assertThat(r.next()).isTrue();assertThat(r.getString(1)).isEqualTo("30s");}}
    }
    @Test void inactiveRecordCanBeBackfilledWithoutSchedulingFutureWork()throws Exception{
        Employee e=createEmployee(A,"alice",1,1,"HistoricalInactiveTime");assertThat(send("PATCH",people(A)+"/"+e.id()+"/record-status",token("alice"),new RecordStatus("INACTIVE","Historical backfill test",e.version())).statusCode()).isEqualTo(200);var defs=timeSetup();var historical=assignTime(timeAssignment(e.id(),LocalDate.now(ZoneOffset.UTC).minusDays(2),defs));assertThat(historical.employeeId()).isEqualTo(e.id());assertThat(send("POST",time(A)+"/shift-assignments",token("alice"),timeAssignment(e.id(),LocalDate.now(ZoneOffset.UTC).plusDays(1),defs)).statusCode()).isEqualTo(409);
    }
    private Employee isolatedEmployee(String name,LocalDate joined)throws Exception{
        UUID entity=testMaster("legal-entities",Map.of()),branch=testMaster("branches",Map.of("legal_entity_id",entity.toString())),location=testMaster("work-locations",Map.of("branch_id",branch.toString()));
        Registration r=registration(1,1,name,false,null);Employment old=r.employment();Employment em=new Employment(entity,branch,old.departmentId(),old.designationId(),null,location,old.employmentTypeId(),null,null,joined,"ACTIVE","NOT_APPLICABLE",null,null);
        var created=send("POST",people(A),token("alice"),new Registration(UUID.randomUUID(),false,r.basic(),r.personal(),r.addresses(),r.contacts(),em,null));assertThat(created.statusCode()).as(created.body()).isEqualTo(201);return json.readValue(created.body(),Employee.class);
    }
    private UUID testMaster(String kind,Map<String,String> details)throws Exception{var response=send("POST",time(A)+"/organization/masters/"+kind,token("alice"),Map.of("code","M"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"name","Isolated synthetic "+kind,"status","ACTIVE","details",details));assertThat(response.statusCode()).as(response.body()).isEqualTo(201);return UUID.fromString(json.readTree(response.body()).get("id").asText());}
    private WorkflowService.Route workflowRoute(String domain)throws Exception{var response=send("POST",time(A)+"/workflows/routes",token("alice"),new WorkflowService.RouteInput("W"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic "+domain,domain,LocalDate.now(ZoneOffset.UTC).minusDays(100),List.of(aliceMembership()),0));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),WorkflowService.Route.class);}
    private LeaveDtos.Policy leaveSetup(UUID employee,LocalDate from,LocalDate to)throws Exception{
        var typeResponse=send("POST",time(A)+"/leave-types",token("alice"),new LeaveDtos.TypeInput("L"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic annual leave",true,true,true));assertThat(typeResponse.statusCode()).as(typeResponse.body()).isEqualTo(200);var type=json.readValue(typeResponse.body(),LeaveDtos.Type.class);var approval=workflowRoute("LEAVE");var cancellation=workflowRoute("LEAVE_CANCELLATION");
        var rules=new LeaveDtos.Rules(new BigDecimal("2"),new BigDecimal("30"),0,30,5,false,false,true,BigDecimal.ZERO,approval.versionId(),cancellation.versionId(),null,null,null,null);
        var policyResponse=send("POST",time(A)+"/leave-policies",token("alice"),new LeaveDtos.PolicyInput("P"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic leave policy",type.id(),LocalDate.now(ZoneOffset.UTC).minusDays(100),0,rules));assertThat(policyResponse.statusCode()).as(policyResponse.body()).isEqualTo(200);var policy=json.readValue(policyResponse.body(),LeaveDtos.Policy.class);
        var enrollment=send("POST",time(A)+"/leave-enrollments",token("alice"),new LeaveDtos.EnrollmentInput(employee,policy.versionId(),from,to));assertThat(enrollment.statusCode()).as(enrollment.body()).isEqualTo(200);return policy;
    }
    private LeaveDtos.Balance ownBalance(UUID type,int year)throws Exception{return Arrays.stream(json.readValue(get(time(A)+"/me/leave-balances?year="+year,token("ess1")).body(),LeaveDtos.Balance[].class)).filter(b->b.leaveTypeId().equals(type)).findFirst().orElseThrow();}
    private String time(UUID tenant){return "/api/v1/tenant/"+tenant;}
    private TimeDtos.Shift dayShift(){return new TimeDtos.Shift("FIXED",java.time.LocalTime.of(9,0),java.time.LocalTime.of(18,0),480,60,120,120,600);}
    private TimeDtos.Definition timeDefinition(String kind,TimeDtos.Configuration c)throws Exception{
        var response=send("POST",time(A)+"/time/definitions",token("alice"),new TimeDtos.DefinitionInput(kind,"T"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic "+kind,LocalDate.now(ZoneOffset.UTC).minusDays(100),0,c));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),TimeDtos.Definition.class);
    }
    private List<TimeDtos.Definition> timeSetup()throws Exception{return List.of(timeDefinition("SHIFT",new TimeDtos.Configuration(null,null,dayShift(),null)),timeDefinition("WORK_CALENDAR",new TimeDtos.Configuration(new TimeDtos.WorkCalendar(LocalDate.of(2026,1,5),Collections.nCopies(7,true),Map.of(),null,null),null,null,null)),timeDefinition("ATTENDANCE_POLICY",new TimeDtos.Configuration(null,null,null,new TimeDtos.AttendancePolicy(480,240,15,10,30,true,false))));}
    private TimeDtos.Assignment timeAssignment(UUID employee,LocalDate day,List<TimeDtos.Definition> defs){return new TimeDtos.Assignment(UUID.randomUUID(),List.of(employee),day,day,defs.get(0).versionId(),defs.get(1).versionId(),null,defs.get(2).versionId(),"Asia/Kolkata","Synthetic schedule");}
    private TimeDtos.Schedule assignTime(TimeDtos.Assignment input)throws Exception{var response=send("POST",time(A)+"/shift-assignments",token("alice"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),TimeDtos.Schedule[].class)[0];}
    private void timePunch(TimeDtos.Schedule s,String direction,int offset,String key)throws Exception{var response=send("POST",time(A)+"/attendance/punches",token("alice"),new TimeDtos.PunchInput(s.id(),"BIOMETRIC","reader",s.id()+key,direction,s.startAt().plusSeconds(offset*60L)));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);}

    @Test void payrollDefinitionsAreVersionedPrivateAndRejectForeignStructureReferences()throws Exception{
        var component=payDefinition("COMPONENT",null,new PayrollDtos.Configuration(null,new PayrollDtos.Component("EARNING","FIXED",true,null,null,null,"UNASSESSED"),null,null));
        assertThat(get(payroll(A)+"/definitions",token("ess1")).statusCode()).isEqualTo(403);
        assertThat(get(payroll(B)+"/definitions",token("bob")).body()).doesNotContain(component.versionId().toString());
        var revised=new PayrollDtos.DefinitionInput("COMPONENT",component.code(),"New display name",null,LocalDate.now(ZoneOffset.UTC).minusDays(50),1,component.configuration());
        var response=send("POST",payroll(A)+"/definitions/"+component.id()+"/versions",token("alice"),revised);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);assertThat(json.readValue(response.body(),PayrollDtos.Definition.class).version()).isEqualTo(2);
        assertThat(send("POST",payroll(A)+"/definitions/"+component.id()+"/versions",token("alice"),revised).statusCode()).isEqualTo(409);
        var foreign=new PayrollDtos.DefinitionInput("STRUCTURE","FOREIGN_"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT),"Foreign structure",masterId(2,1,1),LocalDate.now(ZoneOffset.UTC),0,new PayrollDtos.Configuration(null,null,new PayrollDtos.Structure(List.of(new PayrollDtos.Item(component.versionId(),BigDecimal.TEN)),null),null));
        assertThat(send("POST",payroll(B)+"/definitions",token("bob"),foreign).statusCode()).isEqualTo(404);
    }
    @Test void payrollMonthlyPeriodsRejectOverlapAndUnsupportedDates()throws Exception{
        var group=payGroup();LocalDate start=LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1),end=start.withDayOfMonth(start.lengthOfMonth());var input=new PayrollDtos.PeriodInput(group.versionId(),"Synthetic monthly payroll",start,end,end,end.plusDays(1),end.plusDays(5));
        var response=send("POST",payroll(A)+"/periods",token("alice"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);assertThat(response.body()).contains(start.toString());
        assertThat(send("POST",payroll(A)+"/periods",token("alice"),input).statusCode()).isEqualTo(409);
        assertThat(send("POST",payroll(A)+"/periods",token("alice"),new PayrollDtos.PeriodInput(group.versionId(),"Partial",start.plusDays(1),end,end,end,end)).statusCode()).isEqualTo(409);
    }
    @Test void payrollPreviewUsesExactDecimalAmountsAndDeniesEmployeeAccess()throws Exception{
        var structure=payStructure();var input=new PayrollDtos.PreviewInput(structure.versionId(),Map.of(),new BigDecimal("0.5"),"HALF_UP");var response=send("POST",payroll(A)+"/salary-preview",token("alice"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var result=json.readValue(response.body(),SalaryCalculator.Result.class);assertThat(result.net()).isEqualByComparingTo("15000");
        assertThat(send("POST",payroll(A)+"/salary-preview",token("ess1"),input).statusCode()).isEqualTo(403);
        assertThat(send("POST",payroll(B)+"/salary-preview",token("bob"),input).statusCode()).isEqualTo(404);
    }
    @Test void salaryAssignmentRequiresIndependentApprovalAndRejectsOverlap()throws Exception{
        Employee employee=createEmployee(A,"alice",1,1,"SalaryApproval");var group=payGroup();var structure=payStructure();LocalDate start=LocalDate.now(ZoneOffset.UTC);
        var input=new PayrollDtos.AssignmentInput(UUID.randomUUID(),employee.id(),group.versionId(),structure.versionId(),start,start.plusDays(20),Map.of(),"Synthetic compensation assignment");
        var response=send("POST",payroll(A)+"/salaries",token("payroll-officer"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var salary=json.readValue(response.body(),PayrollDtos.Assignment.class);assertThat(salary.status()).isEqualTo("PENDING");assertThat(salary.groupVersionId()).isEqualTo(group.versionId());
        assertThat(json.readValue(send("POST",payroll(A)+"/salaries",token("payroll-officer"),input).body(),PayrollDtos.Assignment.class).id()).isEqualTo(salary.id());
        var conflict=new PayrollDtos.AssignmentInput(UUID.randomUUID(),employee.id(),group.versionId(),structure.versionId(),start,start.plusDays(1),Map.of(),"Overlap");assertThat(send("POST",payroll(A)+"/salaries",token("payroll-officer"),conflict).statusCode()).isEqualTo(409);
        assertThat(send("POST",time(A)+"/workflows/"+salary.workflowId()+"/decisions",token("payroll-officer"),new WorkflowService.Decision("APPROVE","Self approval",0L)).statusCode()).isEqualTo(403);
        var approved=send("POST",time(A)+"/workflows/"+salary.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Verified synthetic salary",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);assertThat(get(payroll(A)+"/salaries",token("alice")).body()).contains(salary.id().toString(),"APPROVED");
        assertThat(get(payroll(A)+"/salaries",token("ess1")).statusCode()).isEqualTo(403);
    }
    @Test void salarySelfApproverConfigurationRollsBackAssignment()throws Exception{
        Employee employee=createEmployee(A,"alice",1,1,"SalarySelfApproval");var group=payGroup();var structure=payStructure();LocalDate day=LocalDate.now(ZoneOffset.UTC);
        var input=new PayrollDtos.AssignmentInput(UUID.randomUUID(),employee.id(),group.versionId(),structure.versionId(),day,day.plusDays(1),Map.of(),"Self approver rollback");assertThat(send("POST",payroll(A)+"/salaries",token("alice"),input).statusCode()).isEqualTo(409);
        assertThat(get(payroll(A)+"/salaries",token("alice")).body()).doesNotContain(employee.id().toString());
    }
    @Test void payrollVersionsAndApprovedSalaryValuesCannotBeOverwrittenByRuntime()throws Exception{
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE payroll_definition_versions SET configuration='{}'::jsonb")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");}c.rollback();bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE employee_salary_assignments SET component_values='{}'::jsonb")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");}c.rollback();}
    }
    @Test void unsupportedPayrollConfigurationPropertiesFailClosed()throws Exception{
        var input=Map.of("kind","COMPONENT","code","UNSUPPORTED_"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT),"name","Unsupported","effectiveFrom",LocalDate.now(ZoneOffset.UTC).toString(),"expectedVersion",0,"configuration",Map.of("component",Map.of("type","EARNING","method","FIXED","prorate",true,"taxClassification","X","statutoryRate",12)));
        assertThat(send("POST",payroll(A)+"/definitions",token("alice"),input).statusCode()).isEqualTo(400);
    }
    private String payroll(UUID tenant){return time(tenant)+"/payroll";}
    private PayrollDtos.Definition payDefinition(String kind,UUID entity,PayrollDtos.Configuration configuration)throws Exception{
        var input=new PayrollDtos.DefinitionInput(kind,"P"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic "+kind,entity,LocalDate.now(ZoneOffset.UTC).minusDays(100),0,configuration);var response=send("POST",payroll(A)+"/definitions",token("alice"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),PayrollDtos.Definition.class);
    }
    private PayrollDtos.Definition payGroup()throws Exception{
        var salary=workflowRoute("PAYROLL_SALARY");var run=workflowRoute("PAYROLL_RUN");return payDefinition("GROUP",masterId(1,1,1),new PayrollDtos.Configuration(new PayrollDtos.Group("MONTHLY","INR","Asia/Kolkata","CALENDAR_DAYS","HALF_UP",salary.versionId(),run.versionId(),"UNVERIFIED","No statutory adapter is certified for this synthetic fixture"),null,null,null));
    }
    private PayrollDtos.Definition payStructure()throws Exception{
        var component=payDefinition("COMPONENT",null,new PayrollDtos.Configuration(null,new PayrollDtos.Component("EARNING","FIXED",true,null,null,null,"UNASSESSED"),null,null));return payDefinition("STRUCTURE",masterId(1,1,1),new PayrollDtos.Configuration(null,null,new PayrollDtos.Structure(List.of(new PayrollDtos.Item(component.versionId(),new BigDecimal("30000"))),null),null));
    }

    @Test void payrollRunUsesFinalizedAttendanceAndProratesMidMonthJoining()throws Exception{
        PayrollRunDtos.Detail calculated=payrollRunFixture(true);assertThat(calculated.snapshot().exceptions()).isEmpty();assertThat(calculated.snapshot().employees()).hasSize(1);int days=calculated.snapshot().period().fromDate().lengthOfMonth();assertThat(calculated.snapshot().employees().getFirst().payableDays()).isEqualByComparingTo(BigDecimal.valueOf(days-14));assertThat(calculated.snapshot().net()).isEqualByComparingTo(new BigDecimal("30000").multiply(BigDecimal.valueOf(days-14)).divide(BigDecimal.valueOf(days),2,java.math.RoundingMode.HALF_UP));
        UUID id=calculated.run().id();var retry=send("POST",payroll(A)+"/runs/"+id+"/calculate",token("payroll-officer"),new PayrollRunDtos.Command(calculated.run().version(),"Retry without changing sources"));assertThat(retry.statusCode()).as(retry.body()).isEqualTo(200);assertThat(json.readValue(retry.body(),PayrollRunDtos.Detail.class).revisionId()).isEqualTo(calculated.revisionId());
        var submit=send("POST",payroll(A)+"/runs/"+id+"/submit",token("payroll-officer"),new PayrollRunDtos.Command(calculated.run().version(),"Submit synthetic payroll"));assertThat(submit.statusCode()).as(submit.body()).isEqualTo(200);var pending=json.readValue(submit.body(),PayrollRunDtos.Detail.class);
        var approve=send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Independently reviewed source snapshot",0L));assertThat(approve.statusCode()).as(approve.body()).isEqualTo(200);
        var approved=json.readValue(get(payroll(A)+"/runs/"+id,token("payroll-officer")).body(),PayrollRunDtos.Detail.class);var command=new PayrollRunDtos.Command(approved.run().version(),"Finalize reviewed synthetic payroll");var finalized=send("POST",payroll(A)+"/runs/"+id+"/finalize",token("payroll-officer"),command);assertThat(finalized.statusCode()).as(finalized.body()).isEqualTo(200);assertThat(json.readValue(finalized.body(),PayrollRunDtos.Detail.class).run().status()).isEqualTo("FINALIZED");
        assertThat(send("POST",payroll(A)+"/runs/"+id+"/finalize",token("payroll-officer"),command).statusCode()).isEqualTo(409);assertThat(send("POST",payroll(A)+"/runs/"+id+"/calculate",token("payroll-officer"),command).statusCode()).isEqualTo(409);
        assertThat(get(payroll(A)+"/runs/"+id,token("ess1")).statusCode()).isEqualTo(403);assertThat(get(payroll(B)+"/runs/"+id,token("bob")).statusCode()).isEqualTo(404);
        UUID employee=calculated.snapshot().employees().getFirst().employeeId();link(employee,essMembership(1));
        var ownSalary=get(time(A)+"/me/salary",token("ess1"));assertThat(ownSalary.statusCode()).as(ownSalary.body()).isEqualTo(200);assertThat(ownSalary.body()).contains("monthlyEarnings").doesNotContain("employerCost","employerContributions","\"EMPLOYER\"");
        var generated=send("POST",payroll(A)+"/runs/"+id+"/generate-payslips",token("alice"),Map.of());assertThat(generated.statusCode()).as(generated.body()).isEqualTo(200);UUID payslip=UUID.fromString(json.readTree(generated.body()).get(0).get("id").asText());
        assertThat(get(time(A)+"/me/payslips",token("ess1")).body()).doesNotContain(payslip.toString());assertThat(get(time(A)+"/me/payslips/"+payslip+"/download",token("ess1")).statusCode()).isEqualTo(404);
        assertThat(send("POST",payroll(A)+"/payslips/"+payslip+"/release",token("alice"),Map.of("reason","Release synthetic finalized payslip")).statusCode()).isEqualTo(204);
        assertThat(get(time(A)+"/me/payslips",token("ess1")).body()).contains(payslip.toString());assertThat(get(time(A)+"/me/payslips/"+payslip+"/download",token("ess2")).statusCode()).isEqualTo(404);
        var pdfRequest=HttpRequest.newBuilder(URI.create(base()+time(A)+"/me/payslips/"+payslip+"/download")).header("Authorization","Bearer "+token("ess1")).GET().build();var pdfResponse=http.send(pdfRequest,HttpResponse.BodyHandlers.ofByteArray());assertThat(pdfResponse.statusCode()).isEqualTo(200);assertThat(pdfResponse.headers().firstValue("Cache-Control").orElse("")).contains("no-store");try(var pdf=org.apache.pdfbox.Loader.loadPDF(pdfResponse.body())){assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains(calculated.snapshot().net().setScale(2).toPlainString(),"Net pay");}
        var regenerate=send("POST",payroll(A)+"/runs/"+id+"/generate-payslips",token("alice"),Map.of());assertThat(regenerate.statusCode()).isEqualTo(200);assertThat(UUID.fromString(json.readTree(regenerate.body()).get(0).get("id").asText())).isEqualTo(payslip);
    }
    @Test void payrollCannotSubmitMissingAttendanceOrUnverifiedStatutoryRules()throws Exception{
        PayrollRunDtos.Detail detail=payrollRunFixture(false);assertThat(detail.snapshot().exceptions()).extracting(PayrollRunDtos.ExceptionItem::code).contains("ATTENDANCE_NOT_FINALIZED","STATUTORY_UNVERIFIED");var response=send("POST",payroll(A)+"/runs/"+detail.run().id()+"/submit",token("payroll-officer"),new PayrollRunDtos.Command(detail.run().version(),"Must block"));assertThat(response.statusCode()).isEqualTo(409);
    }
    @Test void attendanceReopenInvalidatesPayrollBeforeSubmission()throws Exception{
        PayrollRunDtos.Detail detail=payrollRunFixture(true);var source=(List<?>)detail.snapshot().sources().get("attendance");var first=(Map<?,?>)source.getFirst();UUID period=UUID.fromString(first.get("attendance_period_id").toString());var reopen=send("POST",time(A)+"/attendance/periods/"+period+"/reopen",token("alice"),new TimeDtos.PeriodAction(1L,"Controlled source correction"));assertThat(reopen.statusCode()).as(reopen.body()).isEqualTo(200);
        var submit=send("POST",payroll(A)+"/runs/"+detail.run().id()+"/submit",token("payroll-officer"),new PayrollRunDtos.Command(detail.run().version(),"Stale source must fail"));assertThat(submit.statusCode()).as(submit.body()).isEqualTo(409);
    }
    @Test void manualPayrollInputReservesNoPaymentAndEntersCalculationOnlyAfterIndependentApproval()throws Exception{
        var detail=payrollRunFixture(true);var all=json.readValue(get(payroll(A)+"/definitions",token("alice")).body(),PayrollDtos.Definition[].class);
        var source=(List<?>)detail.snapshot().sources().get("salaryAssignments");var salary=(Map<?,?>)source.getFirst();UUID structureId=UUID.fromString(salary.get("structure_version_id").toString());var structure=Arrays.stream(all).filter(d->d.versionId().equals(structureId)).findFirst().orElseThrow();UUID component=structure.configuration().structure().items().stream().map(PayrollDtos.Item::componentVersionId).filter(id->Arrays.stream(all).anyMatch(d->d.versionId().equals(id)&&d.configuration().component()!=null&&d.configuration().component().method().equals("MANUAL"))).findFirst().orElseThrow();
        var route=workflowRoute("PAYROLL_INPUT");var command=new PayrollRunDtos.InputCreate(UUID.randomUUID(),detail.run().periodId(),detail.snapshot().employees().getFirst().employeeId(),component,new BigDecimal("123.45"),"Verified synthetic one-time incentive",route.versionId());
        var response=send("POST",payroll(A)+"/inputs",token("payroll-officer"),command);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var input=json.readTree(response.body());UUID id=UUID.fromString(input.get("id").asText()),workflow=UUID.fromString(input.get("workflow_id").asText());
        assertThat(json.readTree(send("POST",payroll(A)+"/inputs",token("payroll-officer"),command).body()).get("id").asText()).isEqualTo(id.toString());
        var pendingCalculation=send("POST",payroll(A)+"/runs/"+detail.run().id()+"/calculate",token("payroll-officer"),new PayrollRunDtos.Command(detail.run().version(),"Pending adjustment validation"));assertThat(pendingCalculation.statusCode()).as(pendingCalculation.body()).isEqualTo(200);var pending=json.readValue(pendingCalculation.body(),PayrollRunDtos.Detail.class);assertThat(pending.snapshot().exceptions()).extracting(PayrollRunDtos.ExceptionItem::code).contains("INPUT_PENDING");
        assertThat(send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("payroll-officer"),new WorkflowService.Decision("APPROVE","Requester cannot approve",0L)).statusCode()).isEqualTo(403);var approved=send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Reviewed synthetic incentive",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        var calculated=send("POST",payroll(A)+"/runs/"+detail.run().id()+"/calculate",token("payroll-officer"),new PayrollRunDtos.Command(pending.run().version(),"Include approved incentive"));assertThat(calculated.statusCode()).as(calculated.body()).isEqualTo(200);var updated=json.readValue(calculated.body(),PayrollRunDtos.Detail.class);assertThat(updated.snapshot().exceptions()).isEmpty();assertThat(updated.snapshot().net()).isEqualByComparingTo(detail.snapshot().net().add(new BigDecimal("123.45")));
        assertThat(get(payroll(A)+"/inputs",token("ess1")).statusCode()).isEqualTo(403);assertThat(get(payroll(B)+"/inputs",token("bob")).body()).doesNotContain(id.toString());
    }
    @Test void everyPayrollApprovalStepRechecksFinancialRightsAndHistoryPrivacy()throws Exception{
        UUID reviewer=UUID.fromString("40000000-0000-0000-0000-000000000021");var routeInput=new WorkflowService.RouteInput("W"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Two-step salary approval","PAYROLL_SALARY",LocalDate.now(ZoneOffset.UTC).minusDays(100),List.of(reviewer,aliceMembership()),0);
        var routeResponse=send("POST",time(A)+"/workflows/routes",token("alice"),routeInput);assertThat(routeResponse.statusCode()).as(routeResponse.body()).isEqualTo(200);var route=json.readValue(routeResponse.body(),WorkflowService.Route.class);var group=payGroup();var old=group.configuration().group();
        var groupInput=new PayrollDtos.DefinitionInput("GROUP",group.code(),group.name(),group.legalEntityId(),LocalDate.now(ZoneOffset.UTC).minusDays(90),1,new PayrollDtos.Configuration(new PayrollDtos.Group(old.frequency(),old.currency(),old.timeZone(),old.divisor(),old.rounding(),route.versionId(),old.runApprovalRouteVersionId(),old.statutoryStatus(),old.statutoryReason()),null,null,null));var groupResponse=send("POST",payroll(A)+"/definitions/"+group.id()+"/versions",token("alice"),groupInput);assertThat(groupResponse.statusCode()).as(groupResponse.body()).isEqualTo(200);group=json.readValue(groupResponse.body(),PayrollDtos.Definition.class);
        var employee=createEmployee(A,"alice",1,1,"FinancialApprovalSteps");var structure=payStructure();LocalDate day=LocalDate.now(ZoneOffset.UTC);var salaryResponse=send("POST",payroll(A)+"/salaries",token("payroll-officer"),new PayrollDtos.AssignmentInput(UUID.randomUUID(),employee.id(),group.versionId(),structure.versionId(),day,day.plusDays(1),Map.of(),"Financial authorization regression"));assertThat(salaryResponse.statusCode()).as(salaryResponse.body()).isEqualTo(200);UUID workflow=json.readValue(salaryResponse.body(),PayrollDtos.Assignment.class).workflowId();
        try{
            reviewerPermission("payroll.salary.approve",false);var decision=new WorkflowService.Decision("APPROVE","Intermediate payroll step",0L);assertThat(send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("payroll-reviewer"),decision).statusCode()).isEqualTo(403);
            reviewerPermission("payroll.salary.approve",true);reviewerPermission("payroll.salary.view",false);assertThat(send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("payroll-reviewer"),decision).statusCode()).isEqualTo(403);assertThat(get(time(A)+"/workflows/"+workflow+"/history",token("payroll-reviewer")).statusCode()).isEqualTo(403);
            reviewerPermission("payroll.salary.view",true);var first=send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("payroll-reviewer"),decision);assertThat(first.statusCode()).as(first.body()).isEqualTo(200);assertThat(json.readValue(first.body(),WorkflowService.Request.class).status()).isEqualTo("PENDING");assertThat(send("POST",time(A)+"/workflows/"+workflow+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Final salary approval",1L)).statusCode()).isEqualTo(200);
        }finally{reviewerPermission("payroll.salary.approve",true);reviewerPermission("payroll.salary.view",true);}
    }
    private void reviewerPermission(String permission,boolean granted)throws SQLException{
        try(Connection connection=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");PreparedStatement statement=connection.prepareStatement(granted?"INSERT INTO role_permissions(tenant_id,role_id,permission_code) VALUES(?,'60000000-0000-0000-0000-000000000021',?) ON CONFLICT DO NOTHING":"DELETE FROM role_permissions WHERE tenant_id=? AND role_id='60000000-0000-0000-0000-000000000021' AND permission_code=?")){statement.setObject(1,A);statement.setString(2,permission);statement.executeUpdate();}
    }
    private PayrollRunDtos.Detail payrollRunFixture(boolean finalizeAttendance)throws Exception{
        LocalDate start=LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).minusMonths(1),end=start.withDayOfMonth(start.lengthOfMonth()),joined=start.withDayOfMonth(15);
        UUID entity=testMaster("legal-entities",Map.of("country","IN")),branch=testMaster("branches",Map.of("legal_entity_id",entity.toString())),location=testMaster("work-locations",Map.of("branch_id",branch.toString()));
        var baseRegistration=registration(1,1,"PayrollSynthetic",false,null);var employment=new Employment(entity,branch,masterId(1,3,1),masterId(1,4,1),null,location,masterId(1,6,1),null,null,joined,"ACTIVE","NOT_APPLICABLE",null,null);
        var employeeResponse=send("POST",people(A),token("alice"),new Registration(UUID.randomUUID(),false,baseRegistration.basic(),null,List.of(),List.of(),employment,null));assertThat(employeeResponse.statusCode()).as(employeeResponse.body()).isEqualTo(201);Employee employee=json.readValue(employeeResponse.body(),Employee.class);
        var salaryRoute=workflowRoute("PAYROLL_SALARY");var runRoute=workflowRoute("PAYROLL_RUN");var gInput=new PayrollDtos.DefinitionInput("GROUP","G"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Isolated monthly payroll",entity,start.minusDays(1),0,new PayrollDtos.Configuration(new PayrollDtos.Group("MONTHLY","INR","Asia/Kolkata","CALENDAR_DAYS","HALF_UP",salaryRoute.versionId(),runRoute.versionId(),finalizeAttendance?"NOT_APPLICABLE":"UNVERIFIED","Synthetic test applicability only; not a compliance declaration"),null,null,null));
        var gResponse=send("POST",payroll(A)+"/definitions",token("alice"),gInput);assertThat(gResponse.statusCode()).as(gResponse.body()).isEqualTo(200);var group=json.readValue(gResponse.body(),PayrollDtos.Definition.class);
        var component=payDefinition("COMPONENT",null,new PayrollDtos.Configuration(null,new PayrollDtos.Component("EARNING","FIXED",true,null,null,null,"UNASSESSED"),null,null));
        var manual=payDefinition("COMPONENT",null,new PayrollDtos.Configuration(null,new PayrollDtos.Component("EARNING","MANUAL",false,null,null,null,"UNASSESSED"),null,null));
        var employer=payDefinition("COMPONENT",null,new PayrollDtos.Configuration(null,new PayrollDtos.Component("EMPLOYER","FIXED",true,null,null,null,"UNASSESSED"),null,null));
        var sInput=new PayrollDtos.DefinitionInput("STRUCTURE","S"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Isolated monthly salary",entity,start.minusDays(1),0,new PayrollDtos.Configuration(null,null,new PayrollDtos.Structure(List.of(new PayrollDtos.Item(component.versionId(),new BigDecimal("30000")),new PayrollDtos.Item(manual.versionId(),BigDecimal.ZERO),new PayrollDtos.Item(employer.versionId(),new BigDecimal("5000"))),null),null));var sResponse=send("POST",payroll(A)+"/definitions",token("alice"),sInput);assertThat(sResponse.statusCode()).as(sResponse.body()).isEqualTo(200);var structure=json.readValue(sResponse.body(),PayrollDtos.Definition.class);
        var salaryResponse=send("POST",payroll(A)+"/salaries",token("payroll-officer"),new PayrollDtos.AssignmentInput(UUID.randomUUID(),employee.id(),group.versionId(),structure.versionId(),joined,end,Map.of(),"Synthetic mid-month employment"));assertThat(salaryResponse.statusCode()).as(salaryResponse.body()).isEqualTo(200);var salary=json.readValue(salaryResponse.body(),PayrollDtos.Assignment.class);assertThat(send("POST",time(A)+"/workflows/"+salary.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Verified synthetic salary",0L)).statusCode()).isEqualTo(200);
        var definitions=timeSetup();var shiftsResponse=send("POST",time(A)+"/shift-assignments",token("alice"),new TimeDtos.Assignment(UUID.randomUUID(),List.of(employee.id()),joined,end,definitions.get(0).versionId(),definitions.get(1).versionId(),null,definitions.get(2).versionId(),"Asia/Kolkata","Synthetic payroll sources"));assertThat(shiftsResponse.statusCode()).as(shiftsResponse.body()).isEqualTo(200);var shifts=json.readValue(shiftsResponse.body(),TimeDtos.Schedule[].class);
        if(finalizeAttendance){for(var shift:shifts){timePunch(shift,"IN",0,"in");timePunch(shift,"OUT",540,"out");}var processed=send("POST",time(A)+"/attendance/process",token("alice"),new TimeDtos.Process(Arrays.stream(shifts).map(TimeDtos.Schedule::id).toList()));assertThat(processed.statusCode()).as(processed.body()).isEqualTo(200);var timePeriod=send("POST",time(A)+"/attendance/periods",token("alice"),new TimeDtos.PeriodInput(entity,"Synthetic payroll attendance",start,end));assertThat(timePeriod.statusCode()).as(timePeriod.body()).isEqualTo(200);UUID timePeriodId=json.readValue(timePeriod.body(),TimeDtos.Period.class).id();var finalized=send("POST",time(A)+"/attendance/periods/"+timePeriodId+"/finalize",token("alice"),new TimeDtos.PeriodAction(0L,"All synthetic work reviewed"));assertThat(finalized.statusCode()).as(finalized.body()).isEqualTo(200);}
        var periodResponse=send("POST",payroll(A)+"/periods",token("alice"),new PayrollDtos.PeriodInput(group.versionId(),"October 2026",start,end,end,end.plusDays(1),end.plusDays(5)));assertThat(periodResponse.statusCode()).as(periodResponse.body()).isEqualTo(200);UUID period=json.readValue(periodResponse.body(),PayrollDtos.Period.class).id();var runResponse=send("POST",payroll(A)+"/runs",token("payroll-officer"),new PayrollRunDtos.Create(UUID.randomUUID(),period));assertThat(runResponse.statusCode()).as(runResponse.body()).isEqualTo(200);var run=json.readValue(runResponse.body(),PayrollRunDtos.Run.class);var calculated=send("POST",payroll(A)+"/runs/"+run.id()+"/calculate",token("payroll-officer"),new PayrollRunDtos.Command(0L,"Calculate synthetic payroll"));assertThat(calculated.statusCode()).as(calculated.body()).isEqualTo(200);return json.readValue(calculated.body(),PayrollRunDtos.Detail.class);
    }

    @Test void recruiterCanPrepareManpowerWithoutEmployeeDirectoryAndJobsRespectApprovedCapacity()throws Exception{
        var setup=recruitmentSetup();var input=requisitionInput(setup.reason().versionId(),setup.route().versionId(),2,null);var created=send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),input);assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var request=json.readValue(created.body(),RecruitmentDtos.Requisition.class);assertThat(request.status()).isEqualTo("DRAFT");assertThat(get(people(A),token("recruiter")).statusCode()).isEqualTo(403);
        var jobInput=jobInput(request.id(),setup.pipeline().versionId(),2);assertThat(send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput).statusCode()).isEqualTo(409);
        var submitted=send("POST",recruitment(A)+"/manpower-requests/"+request.id()+"/submit",token("recruiter"),new RecruitmentDtos.Command(0L,"Synthetic staffing need"));assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);var pending=json.readValue(submitted.body(),RecruitmentDtos.Requisition.class);
        var approved=send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Approve two synthetic positions",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        var opened=send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput);assertThat(opened.statusCode()).as(opened.body()).isEqualTo(200);var job=json.readValue(opened.body(),RecruitmentDtos.Job.class);assertThat(job.positions()).isEqualTo(2);assertThat(send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput(request.id(),setup.pipeline().versionId(),1)).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(0L,"CANCELLED","Release unused hiring capacity")).statusCode()).isEqualTo(200);assertThat(send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput(request.id(),setup.pipeline().versionId(),2)).statusCode()).isEqualTo(200);
    }
    @Test void recruitmentBudgetsAreSeparateFromRecruiterViewsAndHistory()throws Exception{
        var setup=recruitmentSetup();var budget=new RecruitmentDtos.Budget(new BigDecimal("32123.45"),new BigDecimal("54321.67"),"INR");var in=requisitionInput(setup.reason().versionId(),setup.route().versionId(),1,budget);
        assertThat(send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),in).statusCode()).isEqualTo(403);var response=send("POST",recruitment(A)+"/manpower-requests",token("alice"),in);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var r=json.readValue(response.body(),RecruitmentDtos.Requisition.class);assertThat(r.budget().maximum()).isEqualByComparingTo("54321.67");
        var list=get(recruitment(A)+"/manpower-requests",token("recruiter"));assertThat(list.statusCode()).isEqualTo(200);assertThat(list.body()).contains(r.id().toString()).doesNotContain("32123.45","54321.67");assertThat(get(recruitment(A)+"/manpower-requests/"+r.id()+"/history",token("recruiter")).body()).doesNotContain("32123.45","54321.67");
    }
    @Test void recruitmentRecordsRespectTenantAndBranchScopesAndIdempotency()throws Exception{
        var setup=recruitmentSetup();var in=requisitionInput(setup.reason().versionId(),setup.route().versionId(),1,null);var first=send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),in);assertThat(first.statusCode()).as(first.body()).isEqualTo(200);var r=json.readValue(first.body(),RecruitmentDtos.Requisition.class);assertThat(json.readValue(send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),in).body(),RecruitmentDtos.Requisition.class).id()).isEqualTo(r.id());assertThat(get(recruitment(B)+"/manpower-requests",token("bob")).body()).doesNotContain(r.id().toString());
        var foreign=send("POST",recruitment(B)+"/job-openings",token("bob"),jobInput(r.id(),setup.pipeline().versionId(),1));assertThat(foreign.statusCode()).isEqualTo(404);assertThat(get(recruitment(A)+"/manpower-requests",token("ess1")).statusCode()).isEqualTo(403);
        var outside=new RecruitmentDtos.RequisitionInput(UUID.randomUUID(),"R"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Outside branch",masterId(1,1,1),masterId(1,2,2),masterId(1,3,1),masterId(1,4,1),null,masterId(1,6,1),1,setup.reason().versionId(),null,LocalDate.now(ZoneOffset.UTC).plusDays(30),"Description","Qualification",0,"",setup.route().versionId(),null,0L);assertThat(send("POST",recruitment(A)+"/manpower-requests",token("branch"),outside).statusCode()).isEqualTo(404);
    }
    @Test void recruitmentDefinitionVersionsCannotBeOverwrittenByRuntime()throws Exception{
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE recruitment_definition_versions SET configuration='{}'::jsonb")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");}c.rollback();}
    }
    private String recruitment(UUID tenant){return time(tenant)+"/recruitment";}
    @Test void manpowerDraftCancellationAndPendingWithdrawalPreserveApprovalHistory()throws Exception{
        var setup=recruitmentSetup();var draft=send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),requisitionInput(setup.reason().versionId(),setup.route().versionId(),1,null));var r=json.readValue(draft.body(),RecruitmentDtos.Requisition.class);
        var draftCapacity=get(recruitment(A)+"/manpower-requests/"+r.id()+"/capacity",token("recruiter"));assertThat(draftCapacity.statusCode()).as(draftCapacity.body()).isEqualTo(200);var draftSummary=json.readTree(draftCapacity.body());assertThat(draftSummary.get("requestedPositions").asInt()).isEqualTo(1);assertThat(draftSummary.get("approvedPositions").asInt()).isZero();assertThat(draftSummary.get("remainingPositions").asInt()).isZero();assertThat(draftSummary.get("unallocatedPositions").asInt()).isZero();
        var cancelled=send("POST",recruitment(A)+"/manpower-requests/"+r.id()+"/status",token("recruiter"),new RecruitmentDtos.RequestStatus(0L,"CANCELLED","Cancel unused draft"));assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(200);assertThat(json.readValue(cancelled.body(),RecruitmentDtos.Requisition.class).status()).isEqualTo("CANCELLED");
        var cancelledCapacity=get(recruitment(A)+"/manpower-requests/"+r.id()+"/capacity",token("recruiter"));assertThat(cancelledCapacity.statusCode()).as(cancelledCapacity.body()).isEqualTo(200);var cancelledSummary=json.readTree(cancelledCapacity.body());assertThat(cancelledSummary.get("requestedPositions").asInt()).isEqualTo(1);assertThat(cancelledSummary.get("approvedPositions").asInt()).isZero();assertThat(cancelledSummary.get("remainingPositions").asInt()).isZero();
        var second=send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),requisitionInput(setup.reason().versionId(),setup.route().versionId(),1,null));var next=json.readValue(second.body(),RecruitmentDtos.Requisition.class);var pending=json.readValue(send("POST",recruitment(A)+"/manpower-requests/"+next.id()+"/submit",token("recruiter"),new RecruitmentDtos.Command(0L,"Submit synthetic staffing")).body(),RecruitmentDtos.Requisition.class);
        assertThat(send("POST",recruitment(A)+"/manpower-requests/"+next.id()+"/status",token("alice"),new RecruitmentDtos.RequestStatus(1L,"CANCELLED","Different requester cannot withdraw")).statusCode()).isEqualTo(409);
        var withdrawn=send("POST",recruitment(A)+"/manpower-requests/"+next.id()+"/status",token("recruiter"),new RecruitmentDtos.RequestStatus(1L,"CANCELLED","Withdraw own staffing request"));assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);
        assertThat(get(time(A)+"/workflows/"+pending.workflowId()+"/history",token("alice")).body()).contains("CANCELLED","Withdraw own staffing request");assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Cannot approve withdrawn manpower",0L)).statusCode()).isEqualTo(409);
        assertThat(get(recruitment(A)+"/manpower-requests/"+next.id()+"/history",token("recruiter")).body()).contains("WITHDRAWN");
    }
    @Test void pipelineAvailabilityPreventsNewAssignmentsWithoutChangingFrozenApplications()throws Exception{
        var setup=recruitmentSetup();var job=openRecruitmentJobs(setup,1).getFirst();var disabled=send("POST",recruitment(A)+"/definitions/versions/"+setup.pipeline().versionId()+"/availability",token("recruiter"),new RecruitmentDtos.Availability(false,0L,"Disable for new vacancies"));assertThat(disabled.statusCode()).as(disabled.body()).isEqualTo(200);assertThat(json.readValue(disabled.body(),RecruitmentDtos.Definition.class).enabled()).isFalse();
        var candidate=json.readValue(send("POST",recruitment(A)+"/candidates",token("recruiter"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));var application=json.readValue(send("POST",recruitment(A)+"/applications",token("recruiter"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),candidate.id(),job.id(),source.versionId(),"Existing vacancy retains frozen pipeline")).body(),CandidateDtos.Application.class);
        assertThat(send("POST",recruitment(A)+"/applications/"+application.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"SCREENING","Continue frozen application")).statusCode()).isEqualTo(200);
        var active=send("POST",recruitment(A)+"/definitions/versions/"+setup.pipeline().versionId()+"/availability",token("recruiter"),new RecruitmentDtos.Availability(true,1L,"Re-enable original pipeline"));assertThat(active.statusCode()).as(active.body()).isEqualTo(200);assertThat(send("POST",recruitment(A)+"/definitions/versions/"+setup.pipeline().versionId()+"/availability",token("recruiter"),new RecruitmentDtos.Availability(false,0L,"Stale toggle")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(B)+"/definitions/versions/"+setup.pipeline().versionId()+"/availability",token("bob"),new RecruitmentDtos.Availability(false,2L,"Foreign version")).statusCode()).isEqualTo(404);
    }
    @Test void jobPauseClosureReopeningAndApprovedCancellationRetainCapacity()throws Exception{
        var setup=recruitmentSetup();var job=openRecruitmentJobs(setup,1).getFirst();
        var closed=send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(1L,"CLOSED","Temporarily close unused vacancy"));assertThat(closed.statusCode()).as(closed.body()).isEqualTo(200);
        var reopened=send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(2L,"OPEN","Explicitly reopen capacity"));assertThat(reopened.statusCode()).as(reopened.body()).isEqualTo(200);
        var requests=json.readTree(get(recruitment(A)+"/manpower-requests?size=100",token("alice")).body()).get("items");RecruitmentDtos.Requisition r=null;for(var item:requests)if(item.get("id").asText().equals(job.requisitionId().toString()))r=json.treeToValue(item,RecruitmentDtos.Requisition.class);assertThat(r).isNotNull();
        assertThat(send("POST",recruitment(A)+"/manpower-requests/"+r.id()+"/status",token("alice"),new RecruitmentDtos.RequestStatus(r.version(),"CANCELLED","Cannot abandon allocated vacancy")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/manpower-requests/"+r.id()+"/status",token("alice"),new RecruitmentDtos.RequestStatus(r.version(),"CLOSED","Cannot close unfilled staffing")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(3L,"CANCELLED","Release vacant position")).statusCode()).isEqualTo(200);
        var denied=send("POST",recruitment(A)+"/manpower-requests/"+r.id()+"/status",token("recruiter"),new RecruitmentDtos.RequestStatus(r.version()+1,"CANCELLED","Recruiter cannot cancel approval"));assertThat(denied.statusCode()).isEqualTo(403);
        var cancelled=send("POST",recruitment(A)+"/manpower-requests/"+r.id()+"/status",token("alice"),new RecruitmentDtos.RequestStatus(r.version()+1,"CANCELLED","Authorized unused approved capacity cancellation"));assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(200);
        assertThat(get(recruitment(A)+"/manpower-requests/"+r.id()+"/capacity",token("alice")).body()).contains("\"allocatedPositions\":0","\"filledPositions\":0");
    }
    @Test void concurrentVacancyCapacityChangesCannotExceedApprovedManpower()throws Exception{
        var setup=recruitmentSetup();var jobs=openRecruitmentJobs(setup,2);var one=jobs.getFirst();var two=jobs.get(1);
        assertThat(send("POST",recruitment(A)+"/job-openings/"+two.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(1L,"CANCELLED","Free one position for concurrency test")).statusCode()).isEqualTo(200);
        var first=java.util.concurrent.CompletableFuture.supplyAsync(()->{try{return send("POST",recruitment(A)+"/job-openings/"+one.id()+"/capacity",token("recruiter"),new RecruitmentDtos.Capacity(1L,2,"Reserve last approved position"));}catch(Exception e){throw new RuntimeException(e);}});
        var second=java.util.concurrent.CompletableFuture.supplyAsync(()->{try{return send("POST",recruitment(A)+"/job-openings/"+one.id()+"/capacity",token("recruiter"),new RecruitmentDtos.Capacity(1L,2,"Concurrent stale capacity reservation"));}catch(Exception e){throw new RuntimeException(e);}});
        assertThat(List.of(first.get().statusCode(),second.get().statusCode())).containsExactlyInAnyOrder(200,409);
        assertThat(send("POST",recruitment(A)+"/job-openings/"+one.id()+"/capacity",token("recruiter"),new RecruitmentDtos.Capacity(2L,3,"Cannot exceed approved positions")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(B)+"/job-openings/"+one.id()+"/capacity",token("bob"),new RecruitmentDtos.Capacity(2L,1,"Cross tenant capacity")).statusCode()).isEqualTo(404);
    }
    @Test void candidateResumeVersionsUsePrivateStoreAndFrozenApplicationLinks()throws Exception{
        var setup=recruitmentSetup();var jobs=openRecruitmentJobs(setup,1);var c=json.readValue(send("POST",recruitment(A)+"/candidates",token("alice"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);byte[] bytes;
        try(var pdf=new org.apache.pdfbox.pdmodel.PDDocument();var out=new java.io.ByteArrayOutputStream()){pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());pdf.save(out);bytes=out.toByteArray();}
        var upload=new CandidateDtos.Upload(UUID.randomUUID(),"RESUME","Synthetic-resume.pdf",Base64.getEncoder().encodeToString(bytes),"Initial verified resume");
        assertThat(send("POST",recruitment(A)+"/candidates/"+c.id()+"/documents",token("recruiter"),upload).statusCode()).isEqualTo(403);
        var response=send("POST",recruitment(A)+"/candidates/"+c.id()+"/documents",token("alice"),upload);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);UUID version=UUID.fromString(json.readTree(response.body()).get("id").asText());assertThat(json.readTree(send("POST",recruitment(A)+"/candidates/"+c.id()+"/documents",token("alice"),upload).body()).get("id").asText()).isEqualTo(version.toString());
        var second=send("POST",recruitment(A)+"/candidates/"+c.id()+"/documents",token("alice"),new CandidateDtos.Upload(UUID.randomUUID(),"RESUME","Synthetic-resume.pdf",upload.base64(),"Second preserved resume version"));assertThat(second.statusCode()).as(second.body()).isEqualTo(200);assertThat(json.readTree(second.body()).get("version").asInt()).isEqualTo(2);
        var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));var app=json.readValue(send("POST",recruitment(A)+"/applications",token("alice"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),c.id(),jobs.getFirst().id(),source.versionId(),"Resume attachment test")).body(),CandidateDtos.Application.class);
        assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/documents",token("alice"),new CandidateDtos.DocumentLink(version,0L)).statusCode()).isEqualTo(204);assertThat(get(recruitment(A)+"/candidates/"+c.id()+"/documents?applicationId="+app.id(),token("alice")).body()).contains("\"attached\":true");
        var download=http.send(HttpRequest.newBuilder(URI.create(base()+recruitment(A)+"/candidates/"+c.id()+"/documents/"+version+"/download")).header("Authorization","Bearer "+token("alice")).build(),HttpResponse.BodyHandlers.ofByteArray());assertThat(download.statusCode()).isEqualTo(200);assertThat(download.body()).isEqualTo(bytes);assertThat(download.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(get(recruitment(A)+"/candidates/"+c.id()+"/documents/"+version+"/download",token("recruiter")).statusCode()).isEqualTo(403);assertThat(get(recruitment(B)+"/candidates/"+c.id()+"/documents/"+version+"/download",token("bob")).statusCode()).isEqualTo(404);
        assertThat(send("POST",recruitment(A)+"/candidates/"+c.id()+"/documents",token("alice"),new CandidateDtos.Upload(UUID.randomUUID(),"RESUME","fake.pdf",Base64.getEncoder().encodeToString("not a PDF".getBytes()),"Invalid file must fail")).statusCode()).isEqualTo(400);
    }
    @Test void reviewedCandidateMergePreservesBothApplicationIdsAndOriginalTimelines()throws Exception{
        var setup=recruitmentSetup();var jobs=openRecruitmentJobs(setup,2);var primary=json.readValue(send("POST",recruitment(A)+"/candidates",token("alice"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);var secondary=json.readValue(send("POST",recruitment(A)+"/candidates",token("alice"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));
        var first=json.readValue(send("POST",recruitment(A)+"/applications",token("alice"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),primary.id(),jobs.getFirst().id(),source.versionId(),"Primary application")).body(),CandidateDtos.Application.class);var other=json.readValue(send("POST",recruitment(A)+"/applications",token("alice"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),secondary.id(),jobs.get(1).id(),source.versionId(),"Preserve original secondary application")).body(),CandidateDtos.Application.class);
        var note=new CandidateDtos.Note(UUID.randomUUID(),"Reviewed synthetic duplicate identity evidence");assertThat(send("POST",recruitment(A)+"/candidates/"+secondary.id()+"/notes",token("alice"),note).statusCode()).isEqualTo(204);assertThat(send("POST",recruitment(A)+"/candidates/"+secondary.id()+"/notes",token("alice"),note).statusCode()).isEqualTo(204);
        var merge=new CandidateDtos.Merge(secondary.id(),0L,0L,Set.of("qualification"),"Manually verified duplicate identity");assertThat(send("POST",recruitment(A)+"/candidates/"+primary.id()+"/merge",token("recruiter"),merge).statusCode()).isEqualTo(403);var response=send("POST",recruitment(A)+"/candidates/"+primary.id()+"/merge",token("alice"),merge);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        var applications=get(recruitment(A)+"/applications?candidateId="+primary.id(),token("alice"));assertThat(applications.body()).contains(first.id().toString(),other.id().toString());assertThat(json.readTree(applications.body()).get("total").asInt()).isEqualTo(2);
        var original=json.readValue(get(recruitment(A)+"/candidates/"+secondary.id(),token("alice")).body(),CandidateDtos.Candidate.class);assertThat(original.mergedIntoId()).isEqualTo(primary.id());assertThat(original.status()).isEqualTo("ARCHIVED");assertThat(original.email()).isEqualTo(secondary.email());
        assertThat(get(recruitment(A)+"/candidates/"+primary.id()+"/history",token("alice")).body()).contains("MERGED_IDENTITY","MERGED_INTO",note.text());assertThat(get(recruitment(A)+"/candidates/"+primary.id()+"/history?applicationId="+other.id(),token("alice")).body()).contains("APPLIED");assertThat(send("POST",recruitment(A)+"/candidates/"+primary.id()+"/merge",token("alice"),merge).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(B)+"/candidates/"+primary.id()+"/merge",token("bob"),merge).statusCode()).isEqualTo(404);
    }
    @Test void explicitApplicationWithdrawalReleasesObligationAndCannotBeReactivatedGenerically()throws Exception{
        var setup=recruitmentSetup();var job=openRecruitmentJobs(setup,1).getFirst();var c=json.readValue(send("POST",recruitment(A)+"/candidates",token("recruiter"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));var app=json.readValue(send("POST",recruitment(A)+"/applications",token("recruiter"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),c.id(),job.id(),source.versionId(),"Withdrawal evidence")).body(),CandidateDtos.Application.class);
        assertThat(send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(1L,"CLOSED","Active application blocks closing")).statusCode()).isEqualTo(409);
        var response=send("POST",recruitment(A)+"/applications/"+app.id()+"/withdraw",token("recruiter"),new RecruitmentDtos.Command(0L,"Candidate withdrew application"));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var withdrawn=json.readValue(response.body(),CandidateDtos.Application.class);assertThat(withdrawn.stageKind()).isEqualTo("WITHDRAWN");assertThat(withdrawn.stageName()).isEqualTo("Withdrawn");
        assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(1L,"SCREENING","Cannot reactivate withdrawn application")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(1L,"CLOSED","All hiring obligations resolved")).statusCode()).isEqualTo(200);
    }
    @Test void candidateEmailUsesImmutableTemplateSnapshotAndRealLoopbackSmtpAcceptance()throws Exception{
        var c=json.readValue(send("POST",recruitment(A)+"/candidates",token("alice"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);String code="M"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);var template=new EmailService.TemplateInput(code,"Synthetic candidate message","GENERAL","Hello {{candidateName}}","Candidate reference {{candidateCode}}. Original version.",0);
        var published=send("POST",time(A)+"/notifications/email-templates",token("alice"),template);assertThat(published.statusCode()).as(published.body()).isEqualTo(200);UUID templateId=UUID.fromString(json.readTree(published.body()).get("id").asText());
        var input=new EmailService.Queue(UUID.randomUUID(),templateId,null);var queued=send("POST",recruitment(A)+"/candidates/"+c.id()+"/communications",token("alice"),input);assertThat(queued.statusCode()).as(queued.body()).isEqualTo(200);var mail=json.readTree(queued.body());String id=mail.get("id").asText();assertThat(mail.get("status").asText()).isEqualTo("QUEUED");assertThat(json.readTree(send("POST",recruitment(A)+"/candidates/"+c.id()+"/communications",token("alice"),input).body()).get("id").asText()).isEqualTo(id);
        assertThat(send("POST",time(A)+"/notifications/email-templates",token("alice"),new EmailService.TemplateInput(code,"Changed message","GENERAL","Revised subject","Revised body",1)).statusCode()).isEqualTo(200);
        assertThat(send("POST",time(A)+"/notifications/emails/"+id+"/dispatch",token("recruiter"),new EmailService.Command(0L,"Unauthorized sender")).statusCode()).isEqualTo(403);
        var sent=send("POST",time(A)+"/notifications/emails/"+id+"/dispatch",token("alice"),new EmailService.Command(0L,"Send to the local SMTP sink only"));assertThat(sent.statusCode()).as(sent.body()).isEqualTo(200);assertThat(json.readTree(sent.body()).get("status").asText()).isEqualTo("SMTP_ACCEPTED");assertThat(sent.body()).contains("Original version").doesNotContain("Revised body");
        assertThat(SMTP.messages.stream().filter(m->m.contains(id+"@hrerp.local")).count()).isEqualTo(1);assertThat(SMTP.messages).anySatisfy(m->assertThat(m).contains(c.email(),c.code(),"Original version."));
        assertThat(send("POST",time(A)+"/notifications/emails/"+id+"/dispatch",token("alice"),new EmailService.Command(2L,"Cannot resend an accepted message")).statusCode()).isEqualTo(409);assertThat(get(time(A)+"/notifications/emails/"+id+"/history",token("alice")).body()).contains("QUEUED","CLAIMED","SMTP_ACCEPTED");
        assertThat(get(recruitment(A)+"/candidates/"+c.id()+"/communications",token("recruiter")).statusCode()).isEqualTo(403);assertThat(get(recruitment(B)+"/candidates/"+c.id()+"/communications",token("bob")).statusCode()).isEqualTo(404);
    }
    @Test void candidateEmailFailureIsRecordedAndUncertainDispatchCannotBeBlindlyRetried()throws Exception{
        var c=json.readValue(send("POST",recruitment(A)+"/candidates",token("alice"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);var published=send("POST",time(A)+"/notifications/email-templates",token("alice"),new EmailService.TemplateInput("F"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Failure test","GENERAL","Synthetic failure","Do not forward this message.",0));UUID templateId=UUID.fromString(json.readTree(published.body()).get("id").asText());var queued=send("POST",recruitment(A)+"/candidates/"+c.id()+"/communications",token("alice"),new EmailService.Queue(UUID.randomUUID(),templateId,null));String id=json.readTree(queued.body()).get("id").asText();
        try{SMTP.rejectData=true;var sent=send("POST",time(A)+"/notifications/emails/"+id+"/dispatch",token("alice"),new EmailService.Command(0L,"Exercise a local SMTP failure"));assertThat(sent.statusCode()).as(sent.body()).isEqualTo(200);assertThat(sent.body()).contains("UNCERTAIN","SMTP_OUTCOME_UNCERTAIN");}finally{SMTP.rejectData=false;}
        assertThat(send("POST",time(A)+"/notifications/emails/"+id+"/dispatch",token("alice"),new EmailService.Command(2L,"No duplicate retry after ambiguous outcome")).statusCode()).isEqualTo(409);assertThat(get(time(A)+"/notifications/emails/"+id+"/history",token("alice")).body()).contains("UNCERTAIN");
    }
    @Test void recruitmentHistoryPagesAndVacancyDraftEditsRemainScopedAndVersioned()throws Exception{
        var setup=recruitmentSetup();var jobs=openRecruitmentJobs(setup,2);var released=jobs.get(1);assertThat(send("POST",recruitment(A)+"/job-openings/"+released.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(1L,"CANCELLED","Release draft edit capacity")).statusCode()).isEqualTo(200);
        var created=send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput(jobs.getFirst().requisitionId(),setup.pipeline().versionId(),1));assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var draft=json.readValue(created.body(),RecruitmentDtos.Job.class);
        var edit=new RecruitmentDtos.JobEdit(0L,"Reviewed vacancy title",draft.workLocationId(),draft.openingDate(),draft.closingDate(),draft.pipelineVersionId(),draft.recruiterId(),draft.hiringManagerId(),"Reviewed role requirements","Reviewed skills","Documented draft revision");var saved=send("PATCH",recruitment(A)+"/job-openings/"+draft.id(),token("recruiter"),edit);assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);assertThat(json.readValue(saved.body(),RecruitmentDtos.Job.class).version()).isEqualTo(1L);assertThat(send("PATCH",recruitment(A)+"/job-openings/"+draft.id(),token("recruiter"),edit).statusCode()).isEqualTo(409);
        var history=get(recruitment(A)+"/job-openings/"+draft.id()+"/history-page?size=1&page=0",token("recruiter"));assertThat(history.statusCode()).as(history.body()).isEqualTo(200);assertThat(json.readTree(history.body()).get("total").asInt()).isEqualTo(2);assertThat(json.readTree(history.body()).get("items").size()).isEqualTo(1);assertThat(history.body()).contains("DRAFT_EDITED");
        assertThat(get(recruitment(A)+"/job-openings/"+draft.id()+"/history-page?size=1&page=1",token("recruiter")).body()).contains("CREATED");assertThat(get(recruitment(B)+"/job-openings/"+draft.id()+"/history-page",token("bob")).statusCode()).isEqualTo(404);
        var c=json.readValue(send("POST",recruitment(A)+"/candidates",token("alice"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);assertThat(send("POST",recruitment(A)+"/candidates/"+c.id()+"/notes",token("alice"),new CandidateDtos.Note(UUID.randomUUID(),"First candidate review note")).statusCode()).isEqualTo(204);assertThat(send("POST",recruitment(A)+"/candidates/"+c.id()+"/notes",token("alice"),new CandidateDtos.Note(UUID.randomUUID(),"Second candidate review note")).statusCode()).isEqualTo(204);
        var notes=get(recruitment(A)+"/candidates/"+c.id()+"/history-page?size=1",token("alice"));assertThat(json.readTree(notes.body()).get("total").asInt()).isEqualTo(3);assertThat(json.readTree(notes.body()).get("items").size()).isEqualTo(1);assertThat(notes.body()).contains("Second candidate review note");
    }
    @Test void interviewPanelCompletionAndPrivateScorecardsCannotBeBypassed()throws Exception{
        var setup=recruitmentSetup();var gated=recruitmentDefinition("PIPELINE",new RecruitmentDtos.Configuration(new RecruitmentDtos.Pipeline("RECEIVED",List.of(new RecruitmentDtos.Stage("RECEIVED","Received","STANDARD",List.of("REVIEWED"),false,false),new RecruitmentDtos.Stage("REVIEWED","Interview reviewed","STANDARD",List.of("REJECTED"),true,false),new RecruitmentDtos.Stage("REJECTED","Rejected","REJECTED",List.of(),false,false))),null));var required=new RecruitmentSetup(setup.reason(),gated,setup.route());var app=interviewApplication(required,1);var round=interviewRound();var day=LocalDate.now(ZoneOffset.UTC).minusDays(1);var input=interviewSchedule(app.id(),round.versionId(),day,10,List.of(evaluator(32),evaluator(33)),null);
        var response=send("POST",recruitment(A)+"/interviews",token("recruiter"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var interview=json.readValue(response.body(),InterviewDtos.Interview.class);assertThat(interview.panelCount()).isEqualTo(2);
        assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"REVIEWED","Scorecards not yet completed")).statusCode()).isEqualTo(409);assertThat(get(recruitment(A)+"/interviews/"+interview.id(),token("interviewer-32")).statusCode()).isEqualTo(200);assertThat(get(recruitment(A)+"/candidates/"+app.candidateId(),token("interviewer-32")).statusCode()).isEqualTo(403);
        var premature=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/actions",token("recruiter"),new InterviewDtos.Action(0L,"COMPLETED","Must collect every panel member's scorecard"));assertThat(premature.statusCode()).isEqualTo(409);
        var held=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/actions",token("recruiter"),new InterviewDtos.Action(0L,"HELD","Record actual synthetic interview attendance"));assertThat(held.statusCode()).as(held.body()).isEqualTo(200);
        var scorecard=interviewEvaluation(1L,"Private interviewer one evidence 92741");var first=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/evaluations",token("interviewer-32"),scorecard);assertThat(first.statusCode()).as(first.body()).isEqualTo(200);assertThat(json.readTree(first.body()).get("interview").get("status").asText()).isEqualTo("HELD");assertThat(json.readTree(first.body()).get("score").decimalValue()).isEqualByComparingTo("3.5000");
        var other=get(recruitment(A)+"/interviews/"+interview.id(),token("interviewer-33"));assertThat(other.statusCode()).as(other.body()).isEqualTo(200);assertThat(other.body()).doesNotContain(scorecard.feedback());assertThat(json.readTree(other.body()).get("evaluations").size()).isZero();assertThat(json.readTree(other.body()).get("receipts").size()).isEqualTo(1);
        assertThat(get(recruitment(A)+"/interviews/"+interview.id(),token("recruiter")).body()).doesNotContain(scorecard.feedback());assertThat(get(recruitment(A)+"/interviews/"+interview.id(),token("alice")).body()).contains(scorecard.feedback());
        var second=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/evaluations",token("interviewer-33"),interviewEvaluation(1L,"Private interviewer two evidence"));assertThat(second.statusCode()).as(second.body()).isEqualTo(200);assertThat(json.readTree(second.body()).get("interview").get("status").asText()).isEqualTo("COMPLETED");
        assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/evaluations",token("interviewer-32"),scorecard).statusCode()).isEqualTo(200);assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/evaluations",token("interviewer-32"),interviewEvaluation(2L,"Cannot rewrite submitted feedback")).statusCode()).isEqualTo(409);
        assertThat(get(recruitment(A)+"/interviews/"+interview.id()+"/history",token("interviewer-32")).body()).contains("COMPLETED").doesNotContain(scorecard.feedback());assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"REVIEWED","Every required scorecard is complete")).statusCode()).isEqualTo(200);
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE recruitment_interview_evaluations SET feedback='rewritten'")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");}c.rollback();}
    }
    @Test void interviewConflictsSpanBranchesAndDefinerChecksOriginalActor()throws Exception{
        var setup=recruitmentSetup();var firstApp=interviewApplication(setup,1);var otherApp=interviewApplication(setup,2);var round=interviewRound();var day=LocalDate.now(ZoneOffset.UTC).plusDays(1);var initial=interviewSchedule(firstApp.id(),round.versionId(),day,10,List.of(evaluator(32)),null);var one=send("POST",recruitment(A)+"/interviews",token("recruiter"),initial);assertThat(one.statusCode()).as(one.body()).isEqualTo(200);var interview=json.readValue(one.body(),InterviewDtos.Interview.class);
        assertThat(send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(otherApp.id(),round.versionId(),day,10,List.of(evaluator(32)),null)).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(firstApp.id(),round.versionId(),day,10,List.of(evaluator(33)),null)).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(otherApp.id(),round.versionId(),day,10,List.of(evaluator(33)),null)).statusCode()).isEqualTo(200);
        assertThat(get(recruitment(A)+"/interviews/"+interview.id(),token("interviewer-33")).statusCode()).isEqualTo(404);assertThat(get(recruitment(B)+"/interviews/"+interview.id(),token("bob")).statusCode()).isEqualTo(404);
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"ess1",A);try(var s=c.prepareStatement("SELECT recruitment_interview_available(?,?,NULL,now(),now()+interval '1 hour',?::uuid[])")){s.setObject(1,A);s.setObject(2,firstApp.id());s.setString(3,"{"+evaluator(32)+"}");assertThatThrownBy(s::executeQuery).isInstanceOf(SQLException.class).hasMessageContaining("denied");}c.rollback();}
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"branch",A);try(var s=c.prepareStatement("SELECT recruitment_interview_available(?,?,NULL,now(),now()+interval '1 hour',?::uuid[])")){s.setObject(1,A);s.setObject(2,otherApp.id());s.setString(3,"{"+evaluator(32)+"}");assertThatThrownBy(s::executeQuery).isInstanceOf(SQLException.class).hasMessageContaining("denied");}c.rollback();}
        var moved=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/reschedule",token("recruiter"),new InterviewDtos.Reschedule(0L,day.atTime(11,0),day.atTime(12,0),"Asia/Kolkata","Updated synthetic meeting room","Reschedule without losing original schedule"));assertThat(moved.statusCode()).as(moved.body()).isEqualTo(200);assertThat(get(recruitment(A)+"/interviews/"+interview.id()+"/history",token("recruiter")).body()).contains("RESCHEDULED","SCHEDULED");
    }
    @Test void cancelledMandatoryInterviewRequiresRecordedReplacementAndActiveInterviewBlocksWithdrawal()throws Exception{
        var setup=recruitmentSetup();var app=interviewApplication(setup,1);var round=interviewRound();var day=LocalDate.now(ZoneOffset.UTC).plusDays(2);var response=send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(app.id(),round.versionId(),day,10,List.of(evaluator(32)),null));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var interview=json.readValue(response.body(),InterviewDtos.Interview.class);
        assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/withdraw",token("recruiter"),new RecruitmentDtos.Command(0L,"Cannot leave an active panel reservation")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/actions",token("recruiter"),new InterviewDtos.Action(0L,"CANCELLED","Preserve cancelled round before replacement")).statusCode()).isEqualTo(200);
        var replacement=send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(app.id(),round.versionId(),day,11,List.of(evaluator(33)),interview.id()));assertThat(replacement.statusCode()).as(replacement.body()).isEqualTo(200);assertThat(json.readValue(replacement.body(),InterviewDtos.Interview.class).supersedesId()).isEqualTo(interview.id());
        assertThat(send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(app.id(),round.versionId(),day,12,List.of(evaluator(32)),interview.id())).statusCode()).isEqualTo(409);
    }
    private UUID evaluator(int number){return UUID.fromString("40000000-0000-0000-0000-"+String.format("%012d",number));}
    private RecruitmentDtos.Definition interviewRound()throws Exception{var card=new InterviewDtos.Scorecard(BigDecimal.ZERO,new BigDecimal("5"),true,true,List.of(new InterviewDtos.Criterion("SKILL","Relevant skill",new BigDecimal("3"),true),new InterviewDtos.Criterion("COMMUNICATION","Communication",BigDecimal.ONE,false)),List.of("PROCEED","HOLD","REJECT"));var scorecard=recruitmentDefinition("SCORECARD",new RecruitmentDtos.Configuration(null,null,null,card));return recruitmentDefinition("ROUND",new RecruitmentDtos.Configuration(null,null,new InterviewDtos.Round(scorecard.versionId(),true),null));}
    private InterviewDtos.Schedule interviewSchedule(UUID app,UUID round,LocalDate day,int hour,List<UUID> panel,UUID supersedes)throws SQLException{return new InterviewDtos.Schedule(UUID.randomUUID(),app,round,"Synthetic interview round",day.atTime(hour,0),day.atTime(hour+1,0),"Asia/Kolkata","IN_PERSON","Synthetic meeting room",panel,aliceMembership(),"Synthetic interview instructions",supersedes);}
    private InterviewDtos.Evaluation interviewEvaluation(long version,String feedback){return new InterviewDtos.Evaluation(UUID.randomUUID(),version,Map.of("SKILL",new InterviewDtos.Rating(new BigDecimal("4"),"Recorded synthetic evidence"),"COMMUNICATION",new InterviewDtos.Rating(new BigDecimal("2"),"")),"PROCEED",feedback);}
    private CandidateDtos.Application interviewApplication(RecruitmentSetup setup,int branch)throws Exception{
        RecruitmentDtos.Job job;if(branch==1)job=openRecruitmentJobs(setup,1).getFirst();else{var base=requisitionInput(setup.reason().versionId(),setup.route().versionId(),1,null);var input=new RecruitmentDtos.RequisitionInput(base.requestKey(),base.code(),base.title(),base.legalEntityId(),masterId(1,2,branch),base.departmentId(),base.designationId(),base.jobGradeId(),base.employmentTypeId(),base.positions(),base.hiringReasonVersionId(),base.replacementEmployeeId(),base.expectedJoiningDate(),base.description(),base.qualifications(),base.experienceMonths(),base.remarks(),base.approvalRouteVersionId(),base.budget(),base.version());var draft=send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),input);assertThat(draft.statusCode()).as(draft.body()).isEqualTo(200);var request=json.readValue(draft.body(),RecruitmentDtos.Requisition.class);var pending=json.readValue(send("POST",recruitment(A)+"/manpower-requests/"+request.id()+"/submit",token("recruiter"),new RecruitmentDtos.Command(0L,"Synthetic branch staffing")).body(),RecruitmentDtos.Requisition.class);assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Independent branch capacity approval",0L)).statusCode()).isEqualTo(200);var original=jobInput(request.id(),setup.pipeline().versionId(),1);var jobInput=new RecruitmentDtos.JobInput(original.requestKey(),original.code(),original.title(),original.requisitionId(),masterId(1,5,branch),original.positions(),original.openingDate(),original.closingDate(),original.pipelineVersionId(),original.recruiterId(),original.hiringManagerId(),original.description(),original.skills());var created=send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput);assertThat(created.statusCode()).as(created.body()).isEqualTo(200);job=json.readValue(created.body(),RecruitmentDtos.Job.class);job=json.readValue(send("POST",recruitment(A)+"/job-openings/"+job.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(0L,"OPEN","Accept synthetic branch applications")).body(),RecruitmentDtos.Job.class);}
        var candidate=json.readValue(send("POST",recruitment(A)+"/candidates",token("recruiter"),candidateInput(null,null,branch)).body(),CandidateDtos.Candidate.class);var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));var response=send("POST",recruitment(A)+"/applications",token("recruiter"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),candidate.id(),job.id(),source.versionId(),"Synthetic interview candidate"));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),CandidateDtos.Application.class);
    }
    @Test void assessmentRetestPreservesFailedResultAndGatesAdvancementOnPassingLatestAttempt()throws Exception{
        var setup=recruitmentSetup();var pipeline=recruitmentDefinition("PIPELINE",new RecruitmentDtos.Configuration(new RecruitmentDtos.Pipeline("RECEIVED",List.of(new RecruitmentDtos.Stage("RECEIVED","Received","STANDARD",List.of("ASSESSED"),false,false),new RecruitmentDtos.Stage("ASSESSED","Assessment passed","STANDARD",List.of("REJECTED"),false,true),new RecruitmentDtos.Stage("REJECTED","Rejected","REJECTED",List.of(),false,false))),null));var app=interviewApplication(new RecruitmentSetup(setup.reason(),pipeline,setup.route()),1);var template=recruitmentDefinition("ASSESSMENT",new RecruitmentDtos.Configuration(null,null,null,null,new AssessmentDtos.Template("PRACTICAL",new BigDecimal("100"),new BigDecimal("60"),60,List.of(new AssessmentDtos.Criterion("PRACTICAL","Practical task",new BigDecimal("80"),true),new AssessmentDtos.Criterion("EXPLANATION","Explanation",new BigDecimal("20"),false)))));var day=LocalDate.now(ZoneOffset.UTC).minusDays(1);
        var assigned=send("POST",recruitment(A)+"/assessments",token("recruiter"),new AssessmentDtos.Assignment(UUID.randomUUID(),app.id(),template.versionId(),evaluator(32),day.atTime(10,0),day.atTime(11,0),"Asia/Kolkata",true,"Synthetic assessment instructions",null));assertThat(assigned.statusCode()).as(assigned.body()).isEqualTo(200);var assessment=json.readValue(assigned.body(),AssessmentDtos.Assessment.class);
        assertThat(get(recruitment(A)+"/assessments/"+assessment.id(),token("interviewer-33")).statusCode()).isEqualTo(404);assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/withdraw",token("recruiter"),new RecruitmentDtos.Command(0L,"Cannot abandon an assigned assessment")).statusCode()).isEqualTo(409);
        var failing=new AssessmentDtos.Result(UUID.randomUUID(),0L,Map.of("PRACTICAL",new AssessmentDtos.Mark(new BigDecimal("20"),"Private assessment evidence 47291"),"EXPLANATION",new AssessmentDtos.Mark(new BigDecimal("5"),"")),"Private assessment result 47291");var failed=send("POST",recruitment(A)+"/assessments/"+assessment.id()+"/results",token("interviewer-32"),failing);assertThat(failed.statusCode()).as(failed.body()).isEqualTo(200);assertThat(json.readTree(failed.body()).get("passed").asBoolean()).isFalse();assertThat(send("POST",recruitment(A)+"/assessments/"+assessment.id()+"/results",token("interviewer-32"),failing).statusCode()).isEqualTo(200);
        assertThat(get(recruitment(A)+"/assessments/"+assessment.id(),token("recruiter")).body()).doesNotContain(failing.comments());assertThat(get(recruitment(A)+"/assessments/"+assessment.id(),token("alice")).body()).contains(failing.comments());assertThat(get(recruitment(A)+"/assessments/"+assessment.id()+"/history",token("recruiter")).body()).contains("FAILED").doesNotContain(failing.comments());assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"ASSESSED","Failed result must block advancement")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/assessments",token("recruiter"),new AssessmentDtos.Assignment(UUID.randomUUID(),app.id(),template.versionId(),evaluator(32),day.atTime(11,0),day.atTime(12,0),"Asia/Kolkata",false,"Cannot downgrade required retest",assessment.id())).statusCode()).isEqualTo(409);
        var retest=send("POST",recruitment(A)+"/assessments",token("recruiter"),new AssessmentDtos.Assignment(UUID.randomUUID(),app.id(),template.versionId(),evaluator(32),day.atTime(11,0),day.atTime(12,0),"Asia/Kolkata",true,"Authorized retest with original result preserved",assessment.id()));assertThat(retest.statusCode()).as(retest.body()).isEqualTo(200);var retry=json.readValue(retest.body(),AssessmentDtos.Assessment.class);
        var passed=send("POST",recruitment(A)+"/assessments/"+retry.id()+"/results",token("interviewer-32"),new AssessmentDtos.Result(UUID.randomUUID(),0L,Map.of("PRACTICAL",new AssessmentDtos.Mark(new BigDecimal("50"),"Retest evidence"),"EXPLANATION",new AssessmentDtos.Mark(new BigDecimal("15"),"")),"Private retest evaluation"));assertThat(passed.statusCode()).as(passed.body()).isEqualTo(200);assertThat(json.readTree(passed.body()).get("total").decimalValue()).isEqualByComparingTo("65");assertThat(json.readTree(passed.body()).get("passed").asBoolean()).isTrue();assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"ASSESSED","Latest required assessment passed")).statusCode()).isEqualTo(200);
        assertThat(get(recruitment(A)+"/assessments/"+assessment.id(),token("alice")).body()).contains(failing.comments(),"FAILED");assertThat(get(recruitment(B)+"/assessments/"+retry.id(),token("bob")).statusCode()).isEqualTo(404);
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(Statement s=c.createStatement()){assertThatThrownBy(()->s.executeUpdate("UPDATE candidate_assessment_results SET total=100")).isInstanceOf(SQLException.class).hasMessageContaining("permission denied");}c.rollback();}
    }
    @Test void selectionApprovalReservesCapacityAndProtectsCompensationAndRelease()throws Exception{
        var setup=recruitmentSetup();var app=interviewApplication(setup,1);var moved=send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"SCREENING","Completed synthetic initial screening"));assertThat(moved.statusCode()).isEqualTo(200);var route=workflowRoute("RECRUITMENT_SELECTION");var input=selectionInput(app.id(),route.versionId());
        assertThat(send("POST",recruitment(A)+"/selections",token("recruiter"),input).statusCode()).isEqualTo(403);var created=send("POST",recruitment(A)+"/selections",token("payroll-officer"),input);assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var draft=json.readValue(created.body(),SelectionDtos.Selection.class);assertThat(draft.compensation().monthlyAmount()).isEqualByComparingTo("47321.89");assertThat(get(recruitment(A)+"/selections/"+draft.id(),token("recruiter")).body()).doesNotContain("47321.89");assertThat(get(recruitment(A)+"/selections/"+draft.id()+"/history",token("recruiter")).body()).doesNotContain("47321.89");
        var submitted=send("POST",recruitment(A)+"/selections/"+draft.id()+"/submit",token("payroll-officer"),new RecruitmentDtos.Command(0L,"Submit reviewed selection recommendation"));assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);var pending=json.readValue(submitted.body(),SelectionDtos.Selection.class);assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("payroll-officer"),new WorkflowService.Decision("APPROVE","Cannot approve own recommendation",0L)).statusCode()).isEqualTo(403);
        var approved=send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Independent selection decision",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);var appDetail=json.readTree(get(recruitment(A)+"/applications/"+app.id(),token("recruiter")).body());assertThat(appDetail.get("application").get("stageKind").asText()).isEqualTo("SELECTED");
        var options=json.readTree(get(recruitment(A)+"/selections/application-options/"+app.id(),token("recruiter")).body());assertThat(options.get("job").get("reservedPositions").asInt()).isEqualTo(1);assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/withdraw",token("recruiter"),new RecruitmentDtos.Command(2L,"Generic withdrawal cannot abandon selected capacity")).statusCode()).isEqualTo(409);
        var withdrawn=send("POST",recruitment(A)+"/selections/"+draft.id()+"/withdraw",token("payroll-officer"),new RecruitmentDtos.Command(2L,"Authorized pre-offer selection withdrawal"));assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);assertThat(json.readTree(get(recruitment(A)+"/selections/application-options/"+app.id(),token("recruiter")).body()).get("job").get("reservedPositions").asInt()).isZero();
        assertThat(get(recruitment(B)+"/selections/"+draft.id(),token("bob")).statusCode()).isEqualTo(404);
    }
    @Test void concurrentIndependentSelectionsCannotReserveTheSameLastPosition()throws Exception{
        var setup=recruitmentSetup();var first=interviewApplication(setup,1);var secondCandidate=json.readValue(send("POST",recruitment(A)+"/candidates",token("recruiter"),candidateInput(null,null,1)).body(),CandidateDtos.Candidate.class);var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));var second=json.readValue(send("POST",recruitment(A)+"/applications",token("recruiter"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),secondCandidate.id(),first.jobId(),source.versionId(),"Competing synthetic candidate")).body(),CandidateDtos.Application.class);
        for(var app:List.of(first,second))assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"SCREENING","Recorded independent screening")).statusCode()).isEqualTo(200);var route=workflowRoute("RECRUITMENT_SELECTION");List<SelectionDtos.Selection> pending=new ArrayList<>();
        for(var app:List.of(first,second)){var created=send("POST",recruitment(A)+"/selections",token("payroll-officer"),selectionInput(app.id(),route.versionId()));assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var draft=json.readValue(created.body(),SelectionDtos.Selection.class);var submitted=send("POST",recruitment(A)+"/selections/"+draft.id()+"/submit",token("payroll-officer"),new RecruitmentDtos.Command(0L,"Independent approval for last position"));assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);pending.add(json.readValue(submitted.body(),SelectionDtos.Selection.class));}
        List<java.util.concurrent.CompletableFuture<HttpResponse<String>>> approvals=new ArrayList<>();for(var selection:pending)approvals.add(java.util.concurrent.CompletableFuture.supplyAsync(()->{try{return send("POST",time(A)+"/workflows/"+selection.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Competing last-position approval",0L));}catch(Exception e){throw new RuntimeException(e);}}));
        assertThat(List.of(approvals.getFirst().get().statusCode(),approvals.get(1).get().statusCode())).containsExactlyInAnyOrder(200,409);var options=json.readTree(get(recruitment(A)+"/selections/application-options/"+first.id(),token("recruiter")).body());assertThat(options.get("job").get("reservedPositions").asInt()).isEqualTo(1);assertThat(options.get("job").get("positions").asInt()).isEqualTo(1);
    }
    @Test void changedApplicationInvalidatesPendingSelectionAndWithdrawsWithoutReservation()throws Exception{
        var setup=recruitmentSetup();var app=interviewApplication(setup,1);assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"SCREENING","Initial screening")).statusCode()).isEqualTo(200);var route=workflowRoute("RECRUITMENT_SELECTION");var created=send("POST",recruitment(A)+"/selections",token("payroll-officer"),selectionInput(app.id(),route.versionId()));assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var draft=json.readValue(created.body(),SelectionDtos.Selection.class);var submitted=send("POST",recruitment(A)+"/selections/"+draft.id()+"/submit",token("payroll-officer"),new RecruitmentDtos.Command(0L,"Submit recommendation before source change"));assertThat(submitted.statusCode()).isEqualTo(200);var pending=json.readValue(submitted.body(),SelectionDtos.Selection.class);
        assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(1L,"REJECTED","Documented change invalidates pending selection")).statusCode()).isEqualTo(200);assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Cannot approve stale application source",0L)).statusCode()).isEqualTo(409);
        var withdrawn=send("POST",recruitment(A)+"/selections/"+draft.id()+"/withdraw",token("payroll-officer"),new RecruitmentDtos.Command(1L,"Withdraw obsolete recommendation"));assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);assertThat(json.readTree(get(recruitment(A)+"/selections/application-options/"+app.id(),token("recruiter")).body()).get("job").get("reservedPositions").asInt()).isZero();
    }
    @Test void verifiedInterviewInvitationRejectsStaleSourceAndHoldsScheduleDuringSmtpDispatch()throws Exception{
        var setup=recruitmentSetup();var app=interviewApplication(setup,1);var round=interviewRound();var day=LocalDate.now(ZoneOffset.UTC).plusDays(3);var scheduled=send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(app.id(),round.versionId(),day,10,List.of(evaluator(32)),null));assertThat(scheduled.statusCode()).as(scheduled.body()).isEqualTo(200);var interview=json.readValue(scheduled.body(),InterviewDtos.Interview.class);
        var published=send("POST",time(A)+"/notifications/email-templates",token("alice"),new EmailService.TemplateInput("I"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Verified interview invitation","INTERVIEW","Interview for {{jobTitle}}","{{candidateName}}: {{interviewTime}} at {{interviewLocation}}",0));assertThat(published.statusCode()).as(published.body()).isEqualTo(200);UUID template=UUID.fromString(json.readTree(published.body()).get("id").asText());
        var queued=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/invitation",token("alice"),new InterviewDtos.Invitation(UUID.randomUUID(),template,0L));assertThat(queued.statusCode()).as(queued.body()).isEqualTo(200);String oldMail=json.readTree(queued.body()).get("id").asText();assertThat(queued.body()).contains("Synthetic meeting room","INTERVIEW",interview.id().toString());
        assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/reschedule",token("recruiter"),new InterviewDtos.Reschedule(0L,day.atTime(11,0),day.atTime(12,0),"Asia/Kolkata","Updated verified meeting room","Reschedule before sending old invitation")).statusCode()).isEqualTo(200);
        assertThat(send("POST",time(A)+"/notifications/emails/"+oldMail+"/dispatch",token("alice"),new EmailService.Command(0L,"Stale schedule must not be sent")).statusCode()).isEqualTo(409);
        var fresh=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/invitation",token("alice"),new InterviewDtos.Invitation(UUID.randomUUID(),template,1L));assertThat(fresh.statusCode()).as(fresh.body()).isEqualTo(200);assertThat(fresh.body()).contains("Updated verified meeting room");String mail=json.readTree(fresh.body()).get("id").asText();
        try{SMTP.dataEntered=new java.util.concurrent.CountDownLatch(1);SMTP.holdData=new java.util.concurrent.CountDownLatch(1);var dispatched=java.util.concurrent.CompletableFuture.supplyAsync(()->{try{return send("POST",time(A)+"/notifications/emails/"+mail+"/dispatch",token("alice"),new EmailService.Command(0L,"Send verified current invitation only to local SMTP sink"));}catch(Exception e){throw new RuntimeException(e);}});assertThat(SMTP.dataEntered.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/reschedule",token("recruiter"),new InterviewDtos.Reschedule(1L,day.atTime(12,0),day.atTime(13,0),"Asia/Kolkata","Blocked during send","Concurrent reschedule cannot race invitation delivery")).statusCode()).isEqualTo(409);SMTP.holdData.countDown();var sent=dispatched.get();assertThat(sent.statusCode()).as(sent.body()).isEqualTo(200);assertThat(sent.body()).contains("SMTP_ACCEPTED");
        }finally{if(SMTP.holdData!=null)SMTP.holdData.countDown();SMTP.holdData=null;SMTP.dataEntered=null;}
        assertThat(json.readTree(get(recruitment(A)+"/interviews/"+interview.id(),token("alice")).body()).get("interview").get("communicationInProgress").asBoolean()).isFalse();assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/reschedule",token("recruiter"),new InterviewDtos.Reschedule(1L,day.atTime(12,0),day.atTime(13,0),"Asia/Kolkata","Subsequent rescheduling is recorded separately","Legitimate change after completed dispatch")).statusCode()).isEqualTo(200);
        assertThat(SMTP.messages.stream().filter(m->m.contains(oldMail+"@hrerp.local")).count()).isZero();assertThat(SMTP.messages.stream().filter(m->m.contains(mail+"@hrerp.local")).count()).isEqualTo(1);
    }
    @Test void expiredInterviewSendLeaseRecoversAsUncertainWithoutDuplicateMail()throws Exception{
        var app=interviewApplication(recruitmentSetup(),1);var round=interviewRound();var day=LocalDate.now(ZoneOffset.UTC).plusDays(4);
        var scheduled=send("POST",recruitment(A)+"/interviews",token("recruiter"),interviewSchedule(app.id(),round.versionId(),day,10,List.of(evaluator(32)),null));
        assertThat(scheduled.statusCode()).as(scheduled.body()).isEqualTo(200);var interview=json.readValue(scheduled.body(),InterviewDtos.Interview.class);
        var published=send("POST",time(A)+"/notifications/email-templates",token("alice"),new EmailService.TemplateInput("L"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Interview lease recovery fixture","INTERVIEW","Interview for {{jobTitle}}","{{candidateName}}: {{interviewTime}} at {{interviewLocation}}",0));
        assertThat(published.statusCode()).as(published.body()).isEqualTo(200);UUID template=UUID.fromString(json.readTree(published.body()).get("id").asText());
        var queued=send("POST",recruitment(A)+"/interviews/"+interview.id()+"/invitation",token("alice"),new InterviewDtos.Invitation(UUID.randomUUID(),template,0L));
        assertThat(queued.statusCode()).as(queued.body()).isEqualTo(200);UUID mail=UUID.fromString(json.readTree(queued.body()).get("id").asText());
        // Test-only crash fixture: a committed claim exists, but the process vanished before recording SMTP outcome.
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            c.setAutoCommit(false);
            try(var claim=c.prepareStatement("UPDATE outbound_mail SET status='SENDING',attempt_id=?,claimed_by=?,started_at=now(),version=1 WHERE tenant_id=? AND id=?");var lock=c.prepareStatement("UPDATE recruitment_interviews SET communication_in_progress=true WHERE tenant_id=? AND id=?")){
                claim.setObject(1,UUID.randomUUID());claim.setObject(2,UUID.fromString("20000000-0000-0000-0000-000000000001"));claim.setObject(3,A);claim.setObject(4,mail);assertThat(claim.executeUpdate()).isEqualTo(1);
                lock.setObject(1,A);lock.setObject(2,interview.id());assertThat(lock.executeUpdate()).isEqualTo(1);
            }c.commit();
        }
        var recovery=new EmailService.Command(1L,"Recover abandoned interview send for explicit investigation");String recoveryUrl=time(A)+"/notifications/emails/"+mail+"/cancel-or-recover";
        assertThat(send("POST",recoveryUrl,token("alice"),recovery).statusCode()).isEqualTo(409);
        assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/reschedule",token("recruiter"),new InterviewDtos.Reschedule(0L,day.atTime(12,0),day.atTime(13,0),"Asia/Kolkata","Recovery fixture room","Cannot move a schedule with an active send claim")).statusCode()).isEqualTo(409);
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");var age=c.prepareStatement("UPDATE outbound_mail SET started_at=now()-interval '11 minutes' WHERE tenant_id=? AND id=?")){
            age.setObject(1,A);age.setObject(2,mail);assertThat(age.executeUpdate()).isEqualTo(1);
        }
        assertThat(send("POST",time(B)+"/notifications/emails/"+mail+"/cancel-or-recover",token("bob"),recovery).statusCode()).isEqualTo(404);
        var recovered=send("POST",recoveryUrl,token("alice"),recovery);assertThat(recovered.statusCode()).as(recovered.body()).isEqualTo(200);assertThat(json.readTree(recovered.body()).get("status").asText()).isEqualTo("UNCERTAIN");
        assertThat(json.readTree(get(recruitment(A)+"/interviews/"+interview.id(),token("alice")).body()).get("interview").get("communicationInProgress").asBoolean()).isFalse();
        assertThat(send("POST",time(A)+"/notifications/emails/"+mail+"/dispatch",token("alice"),new EmailService.Command(2L,"Never resend an unknown provider outcome")).statusCode()).isEqualTo(409);
        assertThat(send("POST",recoveryUrl,token("alice"),new EmailService.Command(2L,"Uncertain recovery is terminal, not another retry")).statusCode()).isEqualTo(409);
        assertThat(get(time(A)+"/notifications/emails/"+mail+"/history",token("alice")).body()).contains("UNCERTAIN","Recover abandoned interview send");
        assertThat(send("POST",recruitment(A)+"/interviews/"+interview.id()+"/reschedule",token("recruiter"),new InterviewDtos.Reschedule(0L,day.atTime(12,0),day.atTime(13,0),"Asia/Kolkata","Recovery fixture room","Record a new schedule after explicit uncertain recovery")).statusCode()).isEqualTo(200);
        assertThat(SMTP.messages.stream().filter(message->message.contains(mail+"@hrerp.local")).count()).isZero();
    }
    private com.company.hrerp.shared.document.LetterDtos.Input letterTemplateInput(String code,String body,long version){return new com.company.hrerp.shared.document.LetterDtos.Input(code,"Synthetic offer template","OFFER_LETTER",masterId(1,1,1),"en",LocalDate.now(ZoneOffset.UTC),"Synthetic reusable HR template",new com.company.hrerp.shared.document.LetterDtos.Appearance("Synthetic address",null,"{{company.legalName}}","Private HR letter","Offer letter",body,"For {{company.legalName}}","Synthetic Signatory","HR Director",11,6),version);}
    @Test void hrLetterDraftPublicationRevisionAndArchivePreserveOriginalPdfAndHistory()throws Exception{
        String root=time(A)+"/hr-letter-templates",code="L"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        var draft=send("POST",root,token("alice"),letterTemplateInput(code,"ORIGINAL TERMS for {{candidate.fullName}}",0));assertThat(draft.statusCode()).as(draft.body()).isEqualTo(200);
        var first=json.readValue(draft.body(),com.company.hrerp.shared.document.LetterDtos.Template.class);
        var preview=send("POST",root+"/versions/"+first.versionId()+"/preview",token("alice"),new com.company.hrerp.shared.document.LetterDtos.Preview(null));assertThat(preview.statusCode()).as(preview.body()).isEqualTo(200);assertThat(preview.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        var published=send("POST",root+"/versions/"+first.versionId()+"/publish",token("alice"),new com.company.hrerp.shared.document.LetterDtos.Command(0,"Approve original wording and signatory"));assertThat(published.statusCode()).as(published.body()).isEqualTo(200);
        assertThat(send("PATCH",root+"/versions/"+first.versionId(),token("alice"),letterTemplateInput(code,"Overwrite issued wording",1)).statusCode()).isEqualTo(409);
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(var s=c.prepareStatement("UPDATE hr_letter_template_versions SET configuration='{}'::jsonb,row_version=row_version+1 WHERE tenant_id=? AND id=?")){s.setObject(1,A);s.setObject(2,first.versionId());assertThatThrownBy(s::executeUpdate).isInstanceOf(SQLException.class).hasMessageContaining("immutable");}c.rollback();}
        var revision=send("POST",root+"/"+first.id()+"/versions",token("alice"),letterTemplateInput(code,"REVISED TERMS for {{candidate.fullName}}",1));assertThat(revision.statusCode()).as(revision.body()).isEqualTo(200);var second=json.readValue(revision.body(),com.company.hrerp.shared.document.LetterDtos.Template.class);assertThat(second.version()).isEqualTo(2);
        assertThat(send("POST",root+"/"+first.id()+"/versions",token("alice"),letterTemplateInput(code,"Cannot create a second active draft",2)).statusCode()).isEqualTo(409);
        var all=get(root+"/"+first.id()+"/versions",token("alice"));assertThat(all.statusCode()).isEqualTo(200);assertThat(all.body()).contains("ORIGINAL TERMS","REVISED TERMS");
        assertThat(send("POST",root+"/versions/"+first.versionId()+"/archive",token("alice"),new com.company.hrerp.shared.document.LetterDtos.Command(1,"Keep issued references but stop using this version for new offers")).statusCode()).isEqualTo(200);
        assertThat(send("POST",root+"/versions/"+first.versionId()+"/publish",token("alice"),new com.company.hrerp.shared.document.LetterDtos.Command(2,"Archived cannot be republished")).statusCode()).isEqualTo(409);
        assertThat(get(root+"/"+first.id()+"/history",token("alice")).body()).contains("DRAFT_CREATED","PUBLISHED","ARCHIVED");
        assertThat(get(time(B)+"/hr-letter-templates/"+first.id()+"/versions",token("bob")).statusCode()).isEqualTo(404);
    }
    @Test void hrLetterEditorCannotPublishOrPreviewActualSelectionCompensation()throws Exception{
        String root=time(A)+"/hr-letter-templates",code="L"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        var draft=send("POST",root,token("recruiter"),letterTemplateInput(code,"Compensation {{offer.compensationSummary}}",0));assertThat(draft.statusCode()).as(draft.body()).isEqualTo(200);var template=json.readValue(draft.body(),com.company.hrerp.shared.document.LetterDtos.Template.class);
        assertThat(get(root+"/variables",token("recruiter")).body()).doesNotContain("offer.compensationSummary");
        assertThat(send("POST",root+"/versions/"+template.versionId()+"/publish",token("recruiter"),new com.company.hrerp.shared.document.LetterDtos.Command(0,"An editor cannot approve publication")).statusCode()).isEqualTo(403);
        var response=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+root+"/versions/"+template.versionId()+"/preview")).header("Authorization","Bearer "+token("recruiter")).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{}")).build(),HttpResponse.BodyHandlers.ofByteArray());assertThat(response.statusCode()).isEqualTo(200);
        try(var pdf=org.apache.pdfbox.Loader.loadPDF(response.body())){assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains("[restricted]").doesNotContain("50000");}
        assertThat(send("POST",root+"/versions/"+template.versionId()+"/preview",token("recruiter"),new com.company.hrerp.shared.document.LetterDtos.Preview(UUID.randomUUID())).statusCode()).isEqualTo(403);
        var invalid=send("POST",root,token("alice"),letterTemplateInput("L"+UUID.randomUUID().toString().replace("-",""),"{{employee.bankAccount}}",0));assertThat(invalid.statusCode()).as(invalid.body()).isEqualTo(400);
        assertThat(get(root,token("interviewer-32")).statusCode()).isEqualTo(403);
    }
    private SelectionDtos.Selection approvedOfferSelection()throws Exception{
        return approvedOfferSelection(1);
    }
    private SelectionDtos.Selection approvedOfferSelection(int branch)throws Exception{
        var app=interviewApplication(recruitmentSetup(),branch);assertThat(send("POST",recruitment(A)+"/applications/"+app.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"SCREENING","Synthetic offer screening")).statusCode()).isEqualTo(200);
        var route=workflowRoute("RECRUITMENT_SELECTION");var saved=send("POST",recruitment(A)+"/selections",token("payroll-officer"),selectionInput(app.id(),route.versionId()));assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);var draft=json.readValue(saved.body(),SelectionDtos.Selection.class);
        var submitted=send("POST",recruitment(A)+"/selections/"+draft.id()+"/submit",token("payroll-officer"),new RecruitmentDtos.Command(0L,"Submit synthetic selection"));assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);var pending=json.readValue(submitted.body(),SelectionDtos.Selection.class);
        var approved=send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Independent selection approval",0L));assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);return json.readValue(json.readTree(get(recruitment(A)+"/selections/"+draft.id(),token("alice")).body()).get("selection").toString(),SelectionDtos.Selection.class);
    }
    private com.company.hrerp.recruitment.OfferDtos.Input offerInput(UUID selection)throws Exception{
        String root=time(A)+"/hr-letter-templates",code="O"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        var created=send("POST",root,token("alice"),letterTemplateInput(code,"Dear {{candidate.fullName}},\nPosition: {{offer.designation}}\nJoin: {{offer.joiningDate}}\nGross: {{offer.compensationSummary}}\nValid until {{offer.expiryDate}}",0));assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var template=json.readValue(created.body(),com.company.hrerp.shared.document.LetterDtos.Template.class);
        assertThat(send("POST",root+"/versions/"+template.versionId()+"/publish",token("alice"),new com.company.hrerp.shared.document.LetterDtos.Command(0,"Approve synthetic offer template")).statusCode()).isEqualTo(200);
        var group=payGroup();var structure=payStructure();var route=workflowRoute("RECRUITMENT_OFFER");LocalDate day=LocalDate.now(ZoneId.of("Asia/Kolkata"));
        return new com.company.hrerp.recruitment.OfferDtos.Input(UUID.randomUUID(),selection,day,day,day.plusDays(10),template.versionId(),route.versionId(),new com.company.hrerp.recruitment.OfferDtos.Terms(masterId(1,5,1),null,null,"NOT_APPLICABLE",null,"Synthetic office arrangement"),new com.company.hrerp.recruitment.OfferDtos.Compensation(group.versionId(),structure.versionId(),new BigDecimal("30000"),"INR","MONTHLY_GROSS",Map.of(),"Synthetic compensation review","Synthetic additional terms"),"Synthetic independently reviewed offer",0L);
    }
    private com.company.hrerp.recruitment.OfferDtos.Offer offerResponse(HttpResponse<String> response)throws Exception{assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),com.company.hrerp.recruitment.OfferDtos.Offer.class);}
    private com.company.hrerp.recruitment.OfferDtos.Offer approvedOffer(com.company.hrerp.recruitment.OfferDtos.Input input)throws Exception{
        var draft=offerResponse(send("POST",time(A)+"/job-offers",token("payroll-officer"),input));
        var pending=offerResponse(send("POST",time(A)+"/job-offers/"+draft.id()+"/submit",token("payroll-officer"),new RecruitmentDtos.Command(draft.rowVersion(),"Submit synthetic offer for independent approval")));
        assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Independent offer approval",0L)).statusCode()).isEqualTo(200);
        return json.readValue(get(time(A)+"/job-offers/"+draft.id(),token("alice")).body(),com.company.hrerp.recruitment.OfferDtos.Offer.class);
    }
    @Test void approvedOfferReusesReservationAndKeepsReleaseResponseAndPdfPrivate()throws Exception{
        var selected=approvedOfferSelection();var input=offerInput(selected.id());String root=time(A)+"/job-offers";
        var draft=offerResponse(send("POST",root,token("payroll-officer"),input));assertThat(offerResponse(send("POST",root,token("payroll-officer"),input)).id()).isEqualTo(draft.id());
        assertThat(send("POST",root+"/"+draft.id()+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),0,"PDF_DOWNLOAD","Not yet approved")).statusCode()).isEqualTo(409);
        var pending=offerResponse(send("POST",root+"/"+draft.id()+"/submit",token("payroll-officer"),new RecruitmentDtos.Command(0L,"Review synthetic offer")));
        assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("payroll-officer"),new WorkflowService.Decision("APPROVE","Self approval must reject",0L)).statusCode()).isEqualTo(403);
        var approval=send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Independent financial approval",0L));assertThat(approval.statusCode()).as(approval.body()).isEqualTo(200);var approved=json.readValue(get(root+"/"+draft.id(),token("alice")).body(),com.company.hrerp.recruitment.OfferDtos.Offer.class);
        assertThat(send("POST",root+"/"+draft.id()+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"EMAIL","SMTP channel is not authorized or verified")).statusCode()).isEqualTo(409);
        var release=new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"PDF_DOWNLOAD","Authorized synthetic HR PDF handoff pending actual delivery");var released=offerResponse(send("POST",root+"/"+draft.id()+"/release",token("alice"),release));assertThat(released.deliveryStatus()).isEqualTo("DELIVERY_PENDING");assertThat(released.status()).isEqualTo("RELEASED");assertThat(offerResponse(send("POST",root+"/"+draft.id()+"/release",token("alice"),release)).documentId()).isEqualTo(released.documentId());
        assertThat(get(root+"/"+draft.id(),token("recruiter")).body()).doesNotContain("30000.00","componentValues","Synthetic compensation review");assertThat(get(root+"/"+draft.id()+"/history",token("recruiter")).body()).doesNotContain("30000.00");
        String file=root+"/"+draft.id()+"/versions/"+released.versionId()+"/document";assertThat(get(file,token("recruiter")).statusCode()).isEqualTo(403);assertThat(get(time(B)+"/job-offers/"+draft.id(),token("bob")).statusCode()).isEqualTo(404);
        var pdf=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+file)).header("Authorization","Bearer "+token("alice")).build(),HttpResponse.BodyHandlers.ofByteArray());assertThat(pdf.statusCode()).isEqualTo(200);try(var doc=org.apache.pdfbox.Loader.loadPDF(pdf.body())){assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(doc)).contains("30000","gross per month","Synthetic Signatory").doesNotContain("PREVIEW - NOT ISSUED");}
        var response=new com.company.hrerp.recruitment.OfferDtos.Response(UUID.randomUUID(),released.rowVersion(),"ACCEPTED",LocalDate.now(ZoneId.of("Asia/Kolkata")),"Synthetic HR record","Synthetic signed response reference","Not a real employment acceptance");var accepted=offerResponse(send("POST",root+"/"+draft.id()+"/responses",token("alice"),response));assertThat(accepted.status()).isEqualTo("ACCEPTED");assertThat(offerResponse(send("POST",root+"/"+draft.id()+"/responses",token("alice"),response)).rowVersion()).isEqualTo(accepted.rowVersion());
        var job=json.readTree(get(recruitment(A)+"/selections/application-options/"+selected.applicationId(),token("alice")).body()).get("job");assertThat(job.get("reservedPositions").asInt()).isEqualTo(1);assertThat(job.get("filledPositions").asInt()).isZero();assertThat(json.readTree(get(recruitment(A)+"/applications/"+selected.applicationId(),token("alice")).body()).get("application").get("employeeId").isNull()).isTrue();
        assertThat(send("POST",recruitment(A)+"/selections/"+selected.id()+"/withdraw",token("alice"),new RecruitmentDtos.Command(selected.version()+1,"Offer-bound selection cannot release capacity independently")).statusCode()).isEqualTo(409);
    }
    @Test void candidateDeclineReleasesOnlyTheExistingReservationOnce()throws Exception{
        var selected=approvedOfferSelection();var approved=approvedOffer(offerInput(selected.id()));String root=time(A)+"/job-offers/"+approved.id();
        var released=offerResponse(send("POST",root+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"MANUAL_DELIVERY","Synthetic manually delivered copy evidence")));assertThat(released.deliveryStatus()).isEqualTo("DELIVERY_CONFIRMED");
        var response=new com.company.hrerp.recruitment.OfferDtos.Response(UUID.randomUUID(),released.rowVersion(),"DECLINED",LocalDate.now(ZoneId.of("Asia/Kolkata")),"Synthetic HR record","Synthetic decline reference","");var declined=offerResponse(send("POST",root+"/responses",token("alice"),response));assertThat(declined.capacityResolved()).isTrue();assertThat(offerResponse(send("POST",root+"/responses",token("alice"),response)).status()).isEqualTo("DECLINED");
        assertThat(send("POST",root+"/withdraw",token("alice"),new RecruitmentDtos.Command(declined.rowVersion(),"Cannot release capacity twice")).statusCode()).isEqualTo(409);
        var options=json.readTree(get(recruitment(A)+"/selections/application-options/"+selected.applicationId(),token("alice")).body());assertThat(options.get("job").get("reservedPositions").asInt()).isZero();assertThat(options.get("job").get("filledPositions").asInt()).isZero();assertThat(options.get("application").get("stageKind").asText()).isEqualTo("WITHDRAWN");
        assertThat(get(recruitment(A)+"/candidates/"+selected.candidateId()+"/history",token("alice")).body()).contains("OFFER_RESOLVED");
    }
    @Test void offerRevisionPreservesIssuedCopyAndRequiresNewApprovalAndResponse()throws Exception{
        var selected=approvedOfferSelection();var initial=offerInput(selected.id());var approved=approvedOffer(initial);String root=time(A)+"/job-offers/"+approved.id();
        var released=offerResponse(send("POST",root+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"PDF_DOWNLOAD","Synthetic original released copy")));
        var response=new com.company.hrerp.recruitment.OfferDtos.Response(UUID.randomUUID(),released.rowVersion(),"ACCEPTED",LocalDate.now(ZoneId.of("Asia/Kolkata")),"Synthetic HR record","Original response reference","");var accepted=offerResponse(send("POST",root+"/responses",token("alice"),response));
        var definitions=List.of(json.readValue(get(payroll(A)+"/definitions",token("alice")).body(),PayrollDtos.Definition[].class));var structure=definitions.stream().filter(d->d.versionId().equals(initial.compensation().structureVersionId())).findFirst().orElseThrow();UUID component=structure.configuration().structure().items().getFirst().componentVersionId();String componentCode=definitions.stream().filter(d->d.versionId().equals(component)).findFirst().orElseThrow().code();
        var revisedPay=new com.company.hrerp.recruitment.OfferDtos.Compensation(initial.compensation().groupVersionId(),initial.compensation().structureVersionId(),new BigDecimal("31000"),"INR","MONTHLY_GROSS",Map.of(componentCode,new BigDecimal("31000")),"Revised independently reviewed compensation","Revised synthetic additional terms");
        var revisedInput=new com.company.hrerp.recruitment.OfferDtos.Input(UUID.randomUUID(),selected.id(),initial.joiningDate().plusDays(2),initial.issueDate(),initial.expiryDate(),initial.templateVersionId(),initial.routeVersionId(),initial.terms(),revisedPay,"Replace prior accepted synthetic terms with a version requiring reapproval",accepted.rowVersion());
        var revision=offerResponse(send("POST",root+"/revisions",token("payroll-officer"),revisedInput));assertThat(revision.version()).isEqualTo(2);assertThat(revision.status()).isEqualTo("DRAFT");assertThat(revision.privateTerms().compensation().monthlyAmount()).isEqualByComparingTo("31000");
        assertThat(offerResponse(send("POST",root+"/responses",token("alice"),response)).status()).isEqualTo("SUPERSEDED");assertThat(json.readTree(get(root,token("alice")).body()).get("status").asText()).isEqualTo("DRAFT");
        assertThat(send("POST",root+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),0,"PDF_DOWNLOAD","New version is not approved")).statusCode()).isEqualTo(409);
        var evidence=get(root+"/evidence",token("alice"));assertThat(evidence.statusCode()).as(evidence.body()).isEqualTo(200);assertThat(evidence.body()).contains("Original response reference","ACCEPTED");
        var oldFile=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+root+"/versions/"+released.versionId()+"/document")).header("Authorization","Bearer "+token("alice")).build(),HttpResponse.BodyHandlers.ofByteArray());try(var pdf=org.apache.pdfbox.Loader.loadPDF(oldFile.body())){assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains("30000").doesNotContain("31000");}
        var versions=get(root+"/versions",token("alice"));assertThat(versions.body()).contains("SUPERSEDED","31000");
        try(Connection c=dataSource.getConnection()){c.setAutoCommit(false);bind(c,"alice",A);try(var p=c.prepareStatement("UPDATE job_offer_versions SET status='DRAFT',row_version=row_version+1 WHERE tenant_id=? AND id=?")){p.setObject(1,A);p.setObject(2,released.versionId());assertThatThrownBy(p::executeUpdate).isInstanceOf(SQLException.class).hasMessageContaining("immutable offer state");}c.rollback();}
        assertThat(json.readTree(get(recruitment(A)+"/selections/application-options/"+selected.applicationId(),token("alice")).body()).get("job").get("reservedPositions").asInt()).isEqualTo(1);
    }
    @Test void offerExpiryUsesConfiguredLocalDateAndCannotReleaseCapacityBeforeValidityEnds()throws Exception{
        try{var selected=approvedOfferSelection();var input=offerInput(selected.id());var approved=approvedOffer(input);String root=time(A)+"/job-offers/"+approved.id();var released=offerResponse(send("POST",root+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"PDF_DOWNLOAD","Synthetic expiry test copy")));
            OFFER_CLOCK.now=input.expiryDate().atTime(12,0).atZone(ZoneId.of("Asia/Kolkata")).toInstant();assertThat(send("POST",root+"/expire",token("alice"),new RecruitmentDtos.Command(released.rowVersion(),"Still valid on the local expiry date")).statusCode()).isEqualTo(409);
            OFFER_CLOCK.now=input.expiryDate().plusDays(1).atTime(0,1).atZone(ZoneId.of("Asia/Kolkata")).toInstant();var expired=offerResponse(send("POST",root+"/expire",token("alice"),new RecruitmentDtos.Command(released.rowVersion(),"Expire after the configured local validity boundary")));assertThat(expired.status()).isEqualTo("EXPIRED");assertThat(expired.capacityResolved()).isTrue();
            assertThat(json.readTree(get(recruitment(A)+"/selections/application-options/"+selected.applicationId(),token("alice")).body()).get("job").get("reservedPositions").asInt()).isZero();assertThat(get(root+"/versions/"+released.versionId()+"/document",token("alice")).statusCode()).isEqualTo(200);
        }finally{OFFER_CLOCK.now=Instant.now();}
    }
    @Test void concurrentOfferReleaseIssuesOneLetterAndRecordsOneRelease()throws Exception{
        var selected=approvedOfferSelection();var approved=approvedOffer(offerInput(selected.id()));String root=time(A)+"/job-offers/"+approved.id();var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{List<java.util.concurrent.Future<HttpResponse<String>>> attempts=new ArrayList<>();for(int i=0;i<2;i++)attempts.add(pool.submit(()->send("POST",root+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"PDF_DOWNLOAD","Concurrent synthetic release"))));var results=new ArrayList<Integer>();for(var attempt:attempts)results.add(attempt.get().statusCode());assertThat(results).containsExactlyInAnyOrder(200,409);}finally{pool.shutdownNow();}
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");var p=c.prepareStatement("SELECT (SELECT count(*) FROM generated_hr_letters WHERE tenant_id=? AND source_id=?),(SELECT count(*) FROM job_offer_releases WHERE tenant_id=? AND version_id=?)")){p.setObject(1,A);p.setObject(2,approved.versionId());p.setObject(3,A);p.setObject(4,approved.versionId());try(var result=p.executeQuery()){result.next();assertThat(result.getInt(1)).isEqualTo(1);assertThat(result.getInt(2)).isEqualTo(1);}}
        assertThat(json.readTree(get(recruitment(A)+"/selections/application-options/"+selected.applicationId(),token("alice")).body()).get("job").get("reservedPositions").asInt()).isEqualTo(1);
    }
    @Test void offerDocumentsAndPrivatePreviewsRespectActualBranchScope()throws Exception{
        var allowedSelection=approvedOfferSelection();var allowedInput=offerInput(allowedSelection.id());var draft=offerResponse(send("POST",time(A)+"/job-offers",token("branch"),allowedInput));assertThat(get(time(A)+"/job-offers/"+draft.id(),token("branch")).statusCode()).isEqualTo(200);
        var outside=approvedOfferSelection(2);var initial=offerInput(outside.id());var input=new com.company.hrerp.recruitment.OfferDtos.Input(initial.requestKey(),initial.selectionId(),initial.joiningDate(),initial.issueDate(),initial.expiryDate(),initial.templateVersionId(),initial.routeVersionId(),new com.company.hrerp.recruitment.OfferDtos.Terms(masterId(1,5,2),null,null,"NOT_APPLICABLE",null,"Synthetic branch two arrangement"),initial.compensation(),initial.reason(),0);
        assertThat(send("POST",time(A)+"/job-offers",token("branch"),input).statusCode()).isEqualTo(404);var approved=approvedOffer(input);var released=offerResponse(send("POST",time(A)+"/job-offers/"+approved.id()+"/release",token("alice"),new com.company.hrerp.recruitment.OfferDtos.Release(UUID.randomUUID(),approved.rowVersion(),"PDF_DOWNLOAD","Synthetic outside-scope issued letter")));
        assertThat(get(time(A)+"/job-offers/"+approved.id(),token("branch")).statusCode()).isEqualTo(404);assertThat(get(time(A)+"/job-offers/"+approved.id()+"/versions/"+released.versionId()+"/document",token("branch")).statusCode()).isEqualTo(404);
        assertThat(get(time(A)+"/job-offers?jobId="+outside.jobId(),token("branch")).body()).doesNotContain(approved.id().toString());
    }
    private SelectionDtos.Input selectionInput(UUID app,UUID route){return new SelectionDtos.Input(UUID.randomUUID(),app,masterId(1,4,1),LocalDate.now(ZoneOffset.UTC).plusDays(30),"SELECTED",route,new SelectionDtos.Compensation(new BigDecimal("47321.89"),"INR"),"Documented synthetic selection recommendation",0L);}
    private record RecruitmentSetup(RecruitmentDtos.Definition reason,RecruitmentDtos.Definition pipeline,WorkflowService.Route route) {}
    private RecruitmentDtos.Definition recruitmentDefinition(String kind,RecruitmentDtos.Configuration configuration)throws Exception{var in=new RecruitmentDtos.DefinitionInput(kind,"R"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic "+kind,LocalDate.now(ZoneOffset.UTC).minusDays(100),0,configuration);var response=send("POST",recruitment(A)+"/definitions",token("recruiter"),in);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);return json.readValue(response.body(),RecruitmentDtos.Definition.class);}
    private RecruitmentSetup recruitmentSetup()throws Exception{var reason=recruitmentDefinition("HIRING_REASON",new RecruitmentDtos.Configuration(null,new RecruitmentDtos.Reason(false)));var pipeline=recruitmentDefinition("PIPELINE",new RecruitmentDtos.Configuration(new RecruitmentDtos.Pipeline("RECEIVED",List.of(new RecruitmentDtos.Stage("RECEIVED","Received","STANDARD",List.of("SCREENING"),false,false),new RecruitmentDtos.Stage("SCREENING","Screening","STANDARD",List.of("REJECTED","SELECTED"),false,false),new RecruitmentDtos.Stage("REJECTED","Rejected","REJECTED",List.of(),false,false),new RecruitmentDtos.Stage("SELECTED","Selected","SELECTED",List.of(),false,false))),null));return new RecruitmentSetup(reason,pipeline,workflowRoute("RECRUITMENT_REQUISITION"));}
    private RecruitmentDtos.RequisitionInput requisitionInput(UUID reason,UUID route,int positions,RecruitmentDtos.Budget budget){return new RecruitmentDtos.RequisitionInput(UUID.randomUUID(),"R"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic staffing request",masterId(1,1,1),masterId(1,2,1),masterId(1,3,1),masterId(1,4,1),null,masterId(1,6,1),positions,reason,null,LocalDate.now(ZoneOffset.UTC).plusDays(30),"Synthetic job description","Role qualification",12,"",route,budget,0L);}
    private RecruitmentDtos.JobInput jobInput(UUID requisition,UUID pipeline,int positions)throws SQLException{return new RecruitmentDtos.JobInput(UUID.randomUUID(),"J"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT),"Synthetic vacancy",requisition,masterId(1,5,1),positions,LocalDate.now(ZoneOffset.UTC).minusDays(1),LocalDate.now(ZoneOffset.UTC).plusDays(30),pipeline,UUID.fromString("40000000-0000-0000-0000-000000000031"),aliceMembership(),"Synthetic role description","Configurable skills");}

    @Test void oneCandidateCanApplyToMultipleJobsWithoutBecomingAnEmployee()throws Exception{
        var setup=recruitmentSetup();var jobs=openRecruitmentJobs(setup,2);var input=candidateInput(null,null,1);var response=send("POST",recruitment(A)+"/candidates",token("recruiter"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var c=json.readValue(response.body(),CandidateDtos.Candidate.class);var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));
        var applicationInput=new CandidateDtos.ApplicationInput(UUID.randomUUID(),c.id(),jobs.getFirst().id(),source.versionId(),"First synthetic application");var first=send("POST",recruitment(A)+"/applications",token("recruiter"),applicationInput);assertThat(first.statusCode()).as(first.body()).isEqualTo(200);var a=json.readValue(first.body(),CandidateDtos.Application.class);assertThat(a.employeeId()).isNull();assertThat(json.readValue(send("POST",recruitment(A)+"/applications",token("recruiter"),applicationInput).body(),CandidateDtos.Application.class).id()).isEqualTo(a.id());
        assertThat(send("POST",recruitment(A)+"/applications",token("recruiter"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),c.id(),jobs.get(1).id(),source.versionId(),"Second vacancy")).statusCode()).isEqualTo(200);var applications=get(recruitment(A)+"/applications?candidateId="+c.id(),token("recruiter"));assertThat(json.readTree(applications.body()).get("total").asInt()).isEqualTo(2);assertThat(json.readTree(get(people(A)+"?search="+URLEncoder.encode(c.email(),StandardCharsets.UTF_8),token("alice")).body()).get("total").asInt()).isZero();
        assertThat(send("POST",recruitment(A)+"/job-openings/"+jobs.getFirst().id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(1L,"CANCELLED","Must retain active application")).statusCode()).isEqualTo(409);
    }
    @Test void candidateDuplicatesAndCompensationAreProtected()throws Exception{
        var input=candidateInput(null,new CandidateDtos.Expectation(new BigDecimal("42567.89"),"INR"),1);var response=send("POST",recruitment(A)+"/candidates",token("alice"),input);assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var c=json.readValue(response.body(),CandidateDtos.Candidate.class);assertThat(c.expectedSalary().amount()).isEqualByComparingTo("42567.89");var visible=get(recruitment(A)+"/candidates/"+c.id(),token("recruiter"));assertThat(visible.statusCode()).isEqualTo(200);assertThat(visible.body()).doesNotContain("42567.89");assertThat(get(recruitment(A)+"/candidates/"+c.id()+"/history",token("recruiter")).body()).doesNotContain("42567.89");
        assertThat(send("POST",recruitment(A)+"/candidates",token("recruiter"),candidateInput(c.email().toUpperCase(Locale.ROOT),null,1)).statusCode()).isEqualTo(409);assertThat(get(recruitment(B)+"/candidates/"+c.id(),token("bob")).statusCode()).isEqualTo(404);assertThat(get(recruitment(A)+"/candidates",token("ess1")).statusCode()).isEqualTo(403);
    }
    @Test void applicationKeepsFrozenPipelineAndRejectsProtectedOrStaleTransitions()throws Exception{
        var setup=recruitmentSetup();var job=openRecruitmentJobs(setup,1).getFirst();var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));var candidateResponse=send("POST",recruitment(A)+"/candidates",token("recruiter"),candidateInput(null,null,1));var candidate=json.readValue(candidateResponse.body(),CandidateDtos.Candidate.class);var applied=send("POST",recruitment(A)+"/applications",token("recruiter"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),candidate.id(),job.id(),source.versionId(),"Frozen pipeline test"));assertThat(applied.statusCode()).as(applied.body()).isEqualTo(200);var application=json.readValue(applied.body(),CandidateDtos.Application.class);
        var changed=new RecruitmentDtos.DefinitionInput("PIPELINE",setup.pipeline().code(),"Changed pipeline",LocalDate.now(ZoneOffset.UTC).minusDays(90),1,new RecruitmentDtos.Configuration(new RecruitmentDtos.Pipeline("RECEIVED",List.of(new RecruitmentDtos.Stage("RECEIVED","Received","STANDARD",List.of("WITHDRAWN"),false,false),new RecruitmentDtos.Stage("WITHDRAWN","Withdrawn","WITHDRAWN",List.of(),false,false))),null));assertThat(send("POST",recruitment(A)+"/definitions/"+setup.pipeline().id()+"/versions",token("recruiter"),changed).statusCode()).isEqualTo(200);
        var moved=send("POST",recruitment(A)+"/applications/"+application.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"SCREENING","Review original pipeline"));assertThat(moved.statusCode()).as(moved.body()).isEqualTo(200);assertThat(json.readValue(moved.body(),CandidateDtos.Application.class).pipelineVersionId()).isEqualTo(setup.pipeline().versionId());assertThat(send("POST",recruitment(A)+"/applications/"+application.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(1L,"SELECTED","Cannot bypass selection approvals")).statusCode()).isEqualTo(409);assertThat(send("POST",recruitment(A)+"/applications/"+application.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(0L,"REJECTED","Stale reviewer")).statusCode()).isEqualTo(409);assertThat(send("POST",recruitment(A)+"/applications/"+application.id()+"/stage-transition",token("recruiter"),new CandidateDtos.Move(1L,"REJECTED","Recorded screening decision")).statusCode()).isEqualTo(200);assertThat(get(recruitment(A)+"/candidates/"+candidate.id()+"/history?applicationId="+application.id(),token("recruiter")).body()).contains("SCREENING","REJECTED");
    }
    @Test void crossBranchCandidateVisibilityFollowsAuthorizedApplicationsWithoutAllowingIdentityMove()throws Exception{
        var input=candidateInput(null,null,2);var created=send("POST",recruitment(A)+"/candidates",token("alice"),input);assertThat(created.statusCode()).as(created.body()).isEqualTo(200);var c=json.readValue(created.body(),CandidateDtos.Candidate.class);assertThat(get(recruitment(A)+"/candidates/"+c.id(),token("branch")).statusCode()).isEqualTo(404);var setup=recruitmentSetup();var job=openRecruitmentJobs(setup,1).getFirst();var source=recruitmentDefinition("SOURCE",new RecruitmentDtos.Configuration(null,null));assertThat(send("POST",recruitment(A)+"/applications",token("alice"),new CandidateDtos.ApplicationInput(UUID.randomUUID(),c.id(),job.id(),source.versionId(),"Authorized cross-branch application")).statusCode()).isEqualTo(200);assertThat(get(recruitment(A)+"/candidates/"+c.id(),token("branch")).statusCode()).isEqualTo(200);assertThat(send("PATCH",recruitment(A)+"/candidates/"+c.id(),token("branch"),input).statusCode()).isEqualTo(404);
    }
    private CandidateDtos.Input candidateInput(String email,CandidateDtos.Expectation salary,int branch){String suffix=UUID.randomUUID().toString().replace("-","");return new CandidateDtos.Input(UUID.randomUUID(),"C"+suffix.toUpperCase(Locale.ROOT),masterId(1,1,1),masterId(1,2,branch),"Synthetic","Candidate"+suffix.substring(0,6),email==null?"candidate-"+suffix+"@example.test":email,null,"Demo city","Demo city","","",24,12,"Degree","Demo skills",30,LocalDate.now(ZoneOffset.UTC).plusDays(30),salary,0L);}
    private List<RecruitmentDtos.Job> openRecruitmentJobs(RecruitmentSetup setup,int count)throws Exception{
        var draft=send("POST",recruitment(A)+"/manpower-requests",token("recruiter"),requisitionInput(setup.reason().versionId(),setup.route().versionId(),count,null));assertThat(draft.statusCode()).as(draft.body()).isEqualTo(200);var request=json.readValue(draft.body(),RecruitmentDtos.Requisition.class);var submitted=send("POST",recruitment(A)+"/manpower-requests/"+request.id()+"/submit",token("recruiter"),new RecruitmentDtos.Command(0L,"Synthetic vacancy planning"));assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);var pending=json.readValue(submitted.body(),RecruitmentDtos.Requisition.class);assertThat(send("POST",time(A)+"/workflows/"+pending.workflowId()+"/decisions",token("alice"),new WorkflowService.Decision("APPROVE","Approved synthetic capacity",0L)).statusCode()).isEqualTo(200);List<RecruitmentDtos.Job> jobs=new ArrayList<>();for(int i=0;i<count;i++){var response=send("POST",recruitment(A)+"/job-openings",token("recruiter"),jobInput(request.id(),setup.pipeline().versionId(),1));assertThat(response.statusCode()).as(response.body()).isEqualTo(200);var j=json.readValue(response.body(),RecruitmentDtos.Job.class);var opened=send("POST",recruitment(A)+"/job-openings/"+j.id()+"/status",token("recruiter"),new RecruitmentDtos.StatusCommand(0L,"OPEN","Accept synthetic applications"));assertThat(opened.statusCode()).as(opened.body()).isEqualTo(200);jobs.add(json.readValue(opened.body(),RecruitmentDtos.Job.class));}return jobs;
    }

    private Employee createEmployee(UUID tenant,String subject,int masters,int branch,String name) throws Exception {
        var response=send("POST",people(tenant),token(subject),registration(masters,branch,name,false,null));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return json.readValue(response.body(),Employee.class);
    }
    private Registration registration(int tenant,int branch,String name,boolean draft,String manual){
        Employment employment=new Employment(masterId(tenant,1,1),masterId(tenant,2,branch),masterId(tenant,3,1),masterId(tenant,4,1),null,masterId(tenant,5,branch),masterId(tenant,6,1),null,null,LocalDate.now(ZoneOffset.UTC).minusDays(10),"ACTIVE","NOT_APPLICABLE",null,null);
        return new Registration(UUID.randomUUID(),draft,new Basic(name,null,"Employee",null,"work@example.test",null),
            new Personal(LocalDate.of(1995,1,1),null,"private@example.test","9876543210",null,null,null,null,null,null,null),List.of(),List.of(),draft?null:employment,manual);
    }
    private UUID masterId(int tenant,int kind,int sequence){return UUID.fromString(String.format("50000000-0000-0000-%04d-%012d",kind,tenant*10+sequence));}
    private String people(UUID tenant){return "/api/v1/tenant/"+tenant+"/employees";}
    private HttpResponse<String> send(String method,String path,String token,Object body) throws Exception {
        var request=HttpRequest.newBuilder(URI.create(base()+path)).timeout(java.time.Duration.ofSeconds(90)).header("Authorization","Bearer "+token).header("Content-Type","application/json")
            .method(method,HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
        return http.send(request,HttpResponse.BodyHandlers.ofString());
    }

    // ---- Role screens (Phase 0 role management, V33)
    private String roles(UUID tenant){return "/api/v1/tenant/"+tenant+"/access/roles";}
    private String roleCode(){return "ROLE_"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);}
    private Map<String,Object> roleBody(String code,String name,String status,Long version,String... permissions){
        Map<String,Object> body=new LinkedHashMap<>();body.put("code",code);body.put("name",name);body.put("description","Synthetic role");
        body.put("status",status);body.put("version",version);body.put("permissions",List.of(permissions));return body;
    }
    private void seedRoleUser(Connection c,UUID tenant,int n,String subject,String roleCode,String... permissions) throws SQLException {
        String suffix=String.format("%012d",n);
        try(Statement s=c.createStatement()){
            s.executeUpdate("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES('20000000-0000-0000-0000-"+suffix+"','"+ISSUER+"','"+subject+"','Synthetic "+subject+"','ACTIVE')");
            s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES('40000000-0000-0000-0000-"+suffix+"','"+tenant+"','20000000-0000-0000-0000-"+suffix+"','ACTIVE','TENANT')");
            s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES('60000000-0000-0000-0000-"+suffix+"','"+tenant+"','"+roleCode+"','Synthetic "+roleCode+"')");
            for(String permission:permissions)s.executeUpdate("INSERT INTO role_permissions VALUES('"+tenant+"','60000000-0000-0000-0000-"+suffix+"','"+permission+"')");
            s.executeUpdate("INSERT INTO user_role_assignments VALUES('"+tenant+"','40000000-0000-0000-0000-"+suffix+"','60000000-0000-0000-0000-"+suffix+"')");
        }
    }
    @Test void hrCanCreateEditAndListRolesWithChosenPermissions() throws Exception {
        String code=roleCode();
        var created=send("POST",roles(A),token("alice"),roleBody(code,"Team lead",null,null,"employee.profile.view","workflow.view"));
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        var role=json.readValue(created.body(),com.company.hrerp.identity.authorization.RoleService.Role.class);
        assertThat(role.permissions()).containsExactly("employee.profile.view","workflow.view");
        assertThat(role.status()).isEqualTo("ACTIVE");assertThat(role.system()).isFalse();
        var updated=send("PUT",roles(A)+"/"+role.id(),token("alice"),roleBody(code,"Team lead renamed","ACTIVE",role.version(),"employee.profile.view","notification.view"));
        assertThat(updated.statusCode()).as(updated.body()).isEqualTo(200);
        var after=json.readValue(updated.body(),com.company.hrerp.identity.authorization.RoleService.Role.class);
        assertThat(after.name()).isEqualTo("Team lead renamed");assertThat(after.version()).isEqualTo(role.version()+1);
        assertThat(after.permissions()).containsExactly("employee.profile.view","notification.view");
        var stale=send("PUT",roles(A)+"/"+role.id(),token("alice"),roleBody(code,"Stale","ACTIVE",role.version(),"employee.profile.view"));
        assertThat(stale.statusCode()).isEqualTo(409);assertThat(stale.body()).contains("STALE_RECORD");
        assertThat(send("POST",roles(A),token("alice"),roleBody(code,"Duplicate",null,null,"employee.profile.view")).statusCode()).isEqualTo(409);
        assertThat(send("POST",roles(A),token("alice"),roleBody(roleCode(),"Unknown right",null,null,"not.a.permission")).body()).contains("ROLE_UNKNOWN_PERMISSION");
        var listed=json.readValue(get(roles(A),token("alice")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class);
        assertThat(listed).extracting(com.company.hrerp.identity.authorization.RoleService.Role::code).contains(code,"HR_ADMIN");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            assertThat(count(c,"SELECT count(*) FROM audit_logs WHERE target_id='"+role.id()+"' AND action IN ('role.created','role.updated')")).isEqualTo(2);
        }
    }
    @Test void roleScreensRequireAccessPermissions() throws Exception {
        for(String user:List.of("recruiter","multi")){
            var read=get(roles(A),token(user));
            assertThat(read.statusCode()).isEqualTo(403);assertThat(read.body()).contains("PERMISSION_DENIED");
            assertThat(get("/api/v1/tenant/"+A+"/access/permission-catalog",token(user)).statusCode()).isEqualTo(403);
            var write=send("POST",roles(A),token(user),roleBody("NOT_ALLOWED","Not allowed",null,null,"employee.profile.view"));
            assertThat(write.statusCode()).isEqualTo(403);assertThat(write.body()).contains("PERMISSION_DENIED");
        }
        assertThat(get(roles(A),null).statusCode()).isEqualTo(401);
        assertThat(get("/api/v1/tenant/"+A+"/access/permission-catalog",token("alice")).body()).contains("access.manage","organization.manage");
    }
    @Test void roleChangesStayInsideOwnCompany() throws Exception {
        String code=roleCode();
        var created=send("POST",roles(A),token("alice"),roleBody(code,"Company A only",null,null,"employee.profile.view"));
        var role=json.readValue(created.body(),com.company.hrerp.identity.authorization.RoleService.Role.class);
        var cross=get(roles(A),token("bob"));
        assertThat(cross.statusCode()).isEqualTo(403);assertThat(cross.body()).contains("TENANT_ACCESS_DENIED").doesNotContain(code);
        assertThat(json.readValue(get(roles(B),token("bob")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class))
            .extracting(com.company.hrerp.identity.authorization.RoleService.Role::code).doesNotContain(code);
        var hijack=send("PUT",roles(B)+"/"+role.id(),token("bob"),roleBody(code,"Hijack","ACTIVE",role.version(),"employee.profile.view"));
        assertThat(hijack.statusCode()).isEqualTo(404);assertThat(hijack.body()).contains("ROLE_NOT_FOUND");
    }
    @Test void roleEditorCannotGrantPermissionsTheyDoNotHold() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,91,"access-only","ACCESS_ONLY_TEST","access.view","access.manage");
        }
        var escalation=send("POST",roles(A),token("access-only"),roleBody(roleCode(),"Escalation",null,null,"organization.manage"));
        assertThat(escalation.statusCode()).isEqualTo(403);assertThat(escalation.body()).contains("ROLE_PERMISSION_NOT_HELD");
        var allowed=send("POST",roles(A),token("access-only"),roleBody(roleCode(),"Viewer",null,null,"access.view"));
        assertThat(allowed.statusCode()).as(allowed.body()).isEqualTo(201);
        var listed=json.readValue(get(roles(A),token("access-only")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class);
        assertThat(listed).filteredOn(r->r.code().equals("ACCESS_ONLY_TEST")).singleElement().satisfies(r->assertThat(r.holders()).isEqualTo(1));
    }
    @Test void builtInAdministratorRoleIsProtected() throws Exception {
        var listed=json.readValue(get(roles(A),token("alice")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class);
        var admin=Arrays.stream(listed).filter(r->r.code().equals("HR_ADMIN")).findFirst().orElseThrow();
        assertThat(admin.system()).isTrue();
        var edit=send("PUT",roles(A)+"/"+admin.id(),token("alice"),roleBody("HR_ADMIN","Renamed","ACTIVE",admin.version(),"employee.profile.view"));
        assertThat(edit.statusCode()).isEqualTo(409);assertThat(edit.body()).contains("ROLE_PROTECTED");
        var reserved=send("POST",roles(A),token("alice"),roleBody("HR_ADMIN","Second admin",null,null,"employee.profile.view"));
        assertThat(reserved.statusCode()).isEqualTo(400);assertThat(reserved.body()).contains("ROLE_CODE_RESERVED");
    }
    @Test void lastAccessManagerCannotBeRemovedByARoleChange() throws Exception {
        UUID lockout=UUID.fromString("10000000-0000-0000-0000-000000000090");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");Statement s=c.createStatement()){
            s.executeUpdate("INSERT INTO tenants(id,code,name,status,deployment_type) VALUES('"+lockout+"','LOCKOUT_CO','Lockout company','ACTIVE','SHARED')");
            seedRoleUser(c,lockout,92,"solo-manager","SOLO_ACCESS","access.view","access.manage");
        }
        var listed=json.readValue(get(roles(lockout),token("solo-manager")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class);
        var role=listed[0];
        var removeRight=send("PUT",roles(lockout)+"/"+role.id(),token("solo-manager"),roleBody("SOLO_ACCESS","Solo","ACTIVE",role.version(),"access.view"));
        assertThat(removeRight.statusCode()).isEqualTo(409);assertThat(removeRight.body()).contains("ROLE_LOCKOUT");
        var deactivate=send("PUT",roles(lockout)+"/"+role.id(),token("solo-manager"),roleBody("SOLO_ACCESS","Solo","INACTIVE",role.version(),"access.view","access.manage"));
        assertThat(deactivate.statusCode()).isEqualTo(409);assertThat(deactivate.body()).contains("ROLE_LOCKOUT");
        var unchanged=json.readValue(get(roles(lockout),token("solo-manager")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class)[0];
        assertThat(unchanged.permissions()).contains("access.manage");assertThat(unchanged.status()).isEqualTo("ACTIVE");assertThat(unchanged.version()).isEqualTo(role.version());
        var rename=send("PUT",roles(lockout)+"/"+role.id(),token("solo-manager"),roleBody("SOLO_ACCESS","Solo renamed","ACTIVE",role.version(),"access.view","access.manage"));
        assertThat(rename.statusCode()).as(rename.body()).isEqualTo(200);
    }
    @Test void databaseRefusesRoleWritesWithoutAccessManageOrForAnotherCompany() throws Exception {
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){
            bind(c,"recruiter",A);
            assertThatThrownBy(()->s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES(gen_random_uuid(),'"+A+"','RLS_TEST','Blocked')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("row-level security");
            c.rollback();
            bind(c,"recruiter",A);
            assertThatThrownBy(()->s.executeUpdate("INSERT INTO role_permissions VALUES('"+A+"','"+masterId(1,9,2)+"','organization.manage')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("row-level security");
            c.rollback();
            bind(c,"alice",A);
            assertThatThrownBy(()->s.executeUpdate("INSERT INTO roles(id,tenant_id,code,name) VALUES(gen_random_uuid(),'"+B+"','RLS_TEST','Other company')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("row-level security");
            c.rollback();
        }
    }

    // ---- Users and roles (V34)
    private String members(UUID tenant){return "/api/v1/tenant/"+tenant+"/access/members";}
    private UUID memberId(int n){return UUID.fromString("40000000-0000-0000-0000-"+String.format("%012d",n));}
    private com.company.hrerp.identity.authorization.RoleService.Role newRole(String user,UUID tenant,String... permissions) throws Exception {
        var created=send("POST",roles(tenant),token(user),roleBody(roleCode(),"Assignable role",null,null,permissions));
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        return json.readValue(created.body(),com.company.hrerp.identity.authorization.RoleService.Role.class);
    }
    private HttpResponse<String> assignRoles(UUID tenant,UUID membership,String user,UUID... roleIds) throws Exception {
        return send("PUT",members(tenant)+"/"+membership+"/roles",token(user),Map.of("roleIds",List.of(roleIds)));
    }
    private com.company.hrerp.identity.authorization.MemberRoleService.Member[] memberList(UUID tenant,String user) throws Exception {
        return json.readValue(get(members(tenant),token(user)).body(),com.company.hrerp.identity.authorization.MemberRoleService.Member[].class);
    }
    @Test void hrCanListPeopleAndGiveAndTakeAwayRoles() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,93,"plain-user","PLAIN_USER_TEST","employee.profile.view");
        }
        var role=newRole("alice",A,"workflow.view","notification.view");
        var before=memberList(A,"alice");
        assertThat(before).extracting(com.company.hrerp.identity.authorization.MemberRoleService.Member::id).contains(memberId(93));
        var given=assignRoles(A,memberId(93),"alice",role.id(),UUID.fromString("60000000-0000-0000-0000-000000000093"));
        assertThat(given.statusCode()).as(given.body()).isEqualTo(200);
        var member=json.readValue(given.body(),com.company.hrerp.identity.authorization.MemberRoleService.Member.class);
        assertThat(member.roles()).extracting(com.company.hrerp.identity.authorization.MemberRoleService.RoleRef::id).containsExactlyInAnyOrder(role.id(),UUID.fromString("60000000-0000-0000-0000-000000000093"));
        // The person now really holds the new role's rights (the role list counts them as a holder).
        var counted=json.readValue(get(roles(A),token("alice")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class);
        assertThat(counted).filteredOn(r->r.id().equals(role.id())).singleElement().satisfies(r->assertThat(r.holders()).isEqualTo(1));
        assertThat(get("/api/v1/tenant/"+A+"/access/permission-catalog",token("plain-user")).statusCode()).isEqualTo(403);
        var taken=assignRoles(A,memberId(93),"alice",UUID.fromString("60000000-0000-0000-0000-000000000093"));
        assertThat(taken.statusCode()).as(taken.body()).isEqualTo(200);
        assertThat(json.readValue(taken.body(),com.company.hrerp.identity.authorization.MemberRoleService.Member.class).roles()).hasSize(1);
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            assertThat(count(c,"SELECT count(*) FROM audit_logs WHERE target_id='"+memberId(93)+"' AND action='member.roles.updated'")).isEqualTo(2);
        }
    }
    @Test void peopleAndRolesScreensRequireAccessPermissions() throws Exception {
        for(String user:List.of("recruiter","multi")){
            var read=get(members(A),token(user));
            assertThat(read.statusCode()).isEqualTo(403);assertThat(read.body()).contains("PERMISSION_DENIED");
            var write=assignRoles(A,memberId(93),user);
            assertThat(write.statusCode()).isEqualTo(403);assertThat(write.body()).contains("PERMISSION_DENIED");
        }
        assertThat(get(members(A),null).statusCode()).isEqualTo(401);
    }
    @Test void roleAssignmentStaysInsideOwnCompany() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,94,"company-a-user","COMPANY_A_USER_TEST","employee.profile.view");
        }
        var roleA=newRole("alice",A,"workflow.view");
        var roleB=newRole("bob",B,"workflow.view");
        assertThat(memberList(B,"bob")).extracting(com.company.hrerp.identity.authorization.MemberRoleService.Member::id).doesNotContain(memberId(94));
        var viaB=assignRoles(B,memberId(94),"bob",roleB.id());
        assertThat(viaB.statusCode()).isEqualTo(404);assertThat(viaB.body()).contains("MEMBER_NOT_FOUND");
        var crossTenant=assignRoles(A,memberId(94),"bob",roleA.id());
        assertThat(crossTenant.statusCode()).isEqualTo(403);assertThat(crossTenant.body()).contains("TENANT_ACCESS_DENIED");
        var foreignRole=assignRoles(A,memberId(94),"alice",roleB.id());
        assertThat(foreignRole.statusCode()).isEqualTo(400);assertThat(foreignRole.body()).contains("ROLE_NOT_FOUND");
    }
    @Test void roleAssignerCannotGiveOrTakeRolesAboveTheirOwnRights() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,95,"limited-manager","LIMITED_MANAGER_TEST","access.view","access.manage");
            seedRoleUser(c,A,96,"target-user","TARGET_USER_TEST","employee.profile.view");
        }
        var strong=newRole("alice",A,"organization.manage");
        var escalation=assignRoles(A,memberId(96),"limited-manager",strong.id());
        assertThat(escalation.statusCode()).isEqualTo(403);assertThat(escalation.body()).contains("ROLE_PERMISSION_NOT_HELD");
        assertThat(assignRoles(A,memberId(96),"alice",strong.id(),UUID.fromString("60000000-0000-0000-0000-000000000096")).statusCode()).isEqualTo(200);
        var strip=assignRoles(A,memberId(96),"limited-manager",UUID.fromString("60000000-0000-0000-0000-000000000096"));
        assertThat(strip.statusCode()).isEqualTo(403);assertThat(strip.body()).contains("ROLE_PERMISSION_NOT_HELD");
        var admin=Arrays.stream(json.readValue(get(roles(A),token("alice")).body(),com.company.hrerp.identity.authorization.RoleService.Role[].class)).filter(r->r.code().equals("HR_ADMIN")).findFirst().orElseThrow();
        assertThat(assignRoles(A,memberId(96),"limited-manager",admin.id()).statusCode()).isEqualTo(403);
    }
    @Test void lastAccessManagerCannotBeRemovedFromTheirRole() throws Exception {
        UUID lockout=UUID.fromString("10000000-0000-0000-0000-000000000097");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only");Statement s=c.createStatement()){
            s.executeUpdate("INSERT INTO tenants(id,code,name,status,deployment_type) VALUES('"+lockout+"','LOCKOUT_CO_2','Second lockout company','ACTIVE','SHARED')");
            seedRoleUser(c,lockout,97,"only-manager","ONLY_MANAGER_TEST","access.view","access.manage");
        }
        var removed=assignRoles(lockout,memberId(97),"only-manager");
        assertThat(removed.statusCode()).isEqualTo(409);assertThat(removed.body()).contains("ROLE_LOCKOUT");
        assertThat(memberList(lockout,"only-manager")[0].roles()).hasSize(1);
    }
    @Test void inactiveRolesAndPeopleCannotReceiveRoles() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,98,"disabled-user","DISABLED_USER_TEST","employee.profile.view");
            try(Statement s=c.createStatement()){s.executeUpdate("UPDATE tenant_memberships SET status='DISABLED' WHERE id='"+memberId(98)+"'");}
        }
        var role=newRole("alice",A,"workflow.view");
        var inactive=send("PUT",roles(A)+"/"+role.id(),token("alice"),roleBody(role.code(),role.name(),"INACTIVE",role.version(),"workflow.view"));
        assertThat(inactive.statusCode()).isEqualTo(200);
        var active=newRole("alice",A,"workflow.view");
        assertThat(assignRoles(A,memberId(98),"alice",active.id()).body()).contains("MEMBER_INACTIVE");
        assertThat(assignRoles(A,memberId(91),"alice",role.id()).statusCode()).isIn(404,409);
    }
    @Test void databaseRefusesRoleAssignmentWritesWithoutAccessManage() throws Exception {
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){
            bind(c,"recruiter",A);
            assertThatThrownBy(()->s.executeUpdate("INSERT INTO user_role_assignments VALUES('"+A+"','"+memberId(93)+"','60000000-0000-0000-0000-000000000093')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("row-level security");
            c.rollback();
        }
    }

    // ---- Login access from the employee page (V35)
    private String loginAccess(UUID tenant,UUID employee){return people(tenant)+"/"+employee+"/login-access";}
    private Map<String,Object> loginBody(String email,String scope,UUID... roleIds){
        Map<String,Object> body=new LinkedHashMap<>();body.put("email",email);body.put("roleIds",List.of(roleIds));body.put("accessScope",scope);return body;
    }
    private String loginEmail(){return "Person."+UUID.randomUUID().toString().substring(0,8)+"@Example.test";}
    @Test void adminCanGiveAnEmployeeALoginWithRolesInOneStep() throws Exception {
        var employee=createEmployee(A,"alice",1,1,"Login Person");
        var role=newRole("alice",A,"ess.dashboard.view","notification.view");
        String email=loginEmail();int before=LOGINS.created.size();
        var response=send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(email,"OWN",role.id()));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        var result=json.readValue(response.body(),com.company.hrerp.employee.EmployeeLoginService.Result.class);
        assertThat(result.loginName()).isEqualTo(email.toLowerCase(Locale.ROOT));
        assertThat(result.temporaryPassword()).matches("[A-Za-z0-9]{4}(-[A-Za-z0-9]{4}){3}");
        assertThat(LOGINS.created).hasSize(before+1);
        var sent=LOGINS.created.get(LOGINS.created.size()-1);
        assertThat(sent.username()).isEqualTo(result.loginName());assertThat(sent.temporaryPassword()).isEqualTo(result.temporaryPassword());
        assertThat(sent.firstName()).isEqualTo("Login Person");
        String subject=LOGINS.subjects.get(result.loginName());
        // The new person really exists in the company with exactly the chosen role and rights.
        var member=Arrays.stream(memberList(A,"alice")).filter(m->m.id().equals(result.membershipId())).findFirst().orElseThrow();
        assertThat(member.accessScope()).isEqualTo("OWN");assertThat(member.name()).isEqualTo(employee.displayName());
        assertThat(member.roles()).extracting(com.company.hrerp.identity.authorization.MemberRoleService.RoleRef::id).containsExactly(role.id());
        var rights=get("/api/v1/tenant/"+A+"/access/permissions",token(subject));
        assertThat(rights.statusCode()).as(rights.body()).isEqualTo(200);
        assertThat(rights.body()).contains("ess.dashboard.view","notification.view").doesNotContain("access.manage","organization.manage");
        assertThat(get(people(A)+"/"+employee.id()+"/account-links",token("alice")).body()).contains(employee.displayName(),"ACTIVE");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            assertThat(count(c,"SELECT count(*) FROM audit_logs WHERE target_id='"+employee.id()+"' AND action='employee.login.created'")).isEqualTo(1);
            assertThat(count(c,"SELECT count(*) FROM user_accounts WHERE issuer='"+ISSUER+"' AND subject='"+subject+"' AND status='ACTIVE'")).isEqualTo(1);
        }
        // The same employee cannot get a second login.
        var again=send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN",role.id()));
        assertThat(again.statusCode()).isEqualTo(409);assertThat(again.body()).contains("EMPLOYEE_HAS_LOGIN");
        assertThat(LOGINS.created).hasSize(before+1);
    }
    @Test void loginAccessNeedsBothAccessRightsAndASignedInUser() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,201,"accounts-only","ACCOUNTS_ONLY_TEST","employee.profile.view","employee.account.manage");
            seedRoleUser(c,A,202,"access-manager-only","ACCESS_MGR_ONLY_TEST","employee.profile.view","access.manage","access.view");
        }
        var employee=createEmployee(A,"alice",1,1,"Needs Rights");var role=newRole("alice",A,"employee.profile.view");int before=LOGINS.created.size();
        for(String user:List.of("accounts-only","access-manager-only","recruiter","multi")){
            var denied=send("POST",loginAccess(A,employee.id()),token(user),loginBody(loginEmail(),"OWN",role.id()));
            assertThat(denied.statusCode()).as(user+": "+denied.body()).isIn(403,404);
        }
        assertThat(send("POST",loginAccess(A,employee.id()),null,loginBody(loginEmail(),"OWN",role.id())).statusCode()).isEqualTo(401);
        assertThat(LOGINS.created).hasSize(before);
    }
    @Test void loginAccessRefusesDraftsDuplicateEmailsBadRolesAndUnavailableProvider() throws Exception {
        var role=newRole("alice",A,"employee.profile.view");int before=LOGINS.created.size();
        var draft=json.readValue(send("POST",people(A),token("alice"),registration(1,1,"Draft Person",true,null)).body(),Employee.class);
        var refusedDraft=send("POST",loginAccess(A,draft.id()),token("alice"),loginBody(loginEmail(),"OWN",role.id()));
        assertThat(refusedDraft.statusCode()).isEqualTo(400);assertThat(refusedDraft.body()).contains("DRAFT_ACCOUNT_LINK");
        var employee=createEmployee(A,"alice",1,1,"Edge Cases");
        LOGINS.existing.add("taken@example.test");
        var taken=send("POST",loginAccess(A,employee.id()),token("alice"),loginBody("Taken@Example.test","OWN",role.id()));
        assertThat(taken.statusCode()).isEqualTo(409);assertThat(taken.body()).contains("LOGIN_EXISTS");
        assertThat(send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN")).statusCode()).isEqualTo(400);
        assertThat(send("POST",loginAccess(A,employee.id()),token("alice"),loginBody("not-an-email","OWN",role.id())).statusCode()).isEqualTo(400);
        assertThat(send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"EVERYTHING",role.id())).statusCode()).isEqualTo(400);
        assertThat(send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN",UUID.randomUUID())).body()).contains("ROLE_NOT_FOUND");
        var inactive=json.readValue(send("PUT",roles(A)+"/"+role.id(),token("alice"),roleBody(role.code(),role.name(),"INACTIVE",role.version(),"employee.profile.view")).body(),com.company.hrerp.identity.authorization.RoleService.Role.class);
        assertThat(send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN",inactive.id())).body()).contains("ROLE_INACTIVE");
        var active=newRole("alice",A,"employee.profile.view");
        LOGINS.enabled=false;
        try{
            var off=send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN",active.id()));
            assertThat(off.statusCode()).isEqualTo(503);assertThat(off.body()).contains("LOGIN_PROVIDER_NOT_CONFIGURED");
        }finally{LOGINS.enabled=true;}
        assertThat(LOGINS.created).hasSize(before);
        assertThat(get(people(A)+"/"+employee.id()+"/account-links",token("alice")).body()).doesNotContain("ACTIVE");
    }
    @Test void failedDatabaseStepRemovesTheLoginAgainAndLeavesNoLink() throws Exception {
        var employee=createEmployee(A,"alice",1,1,"Undo Person");var role=newRole("alice",A,"employee.profile.view");
        int deletedBefore=LOGINS.deleted.size();
        // The sign-in system hands back a user id that already exists in the application, so the database step must fail.
        LOGINS.forcedSubject="alice";
        try{
            var failed=send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN",role.id()));
            assertThat(failed.statusCode()).isEqualTo(409);assertThat(failed.body()).contains("LOGIN_CONFLICT").doesNotContain("temporaryPassword");
        }finally{LOGINS.forcedSubject=null;}
        assertThat(LOGINS.deleted).hasSize(deletedBefore+1);assertThat(LOGINS.deleted.get(LOGINS.deleted.size()-1)).isEqualTo("alice");
        assertThat(get(people(A)+"/"+employee.id()+"/account-links",token("alice")).body()).doesNotContain("ACTIVE");
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            assertThat(count(c,"SELECT count(*) FROM audit_logs WHERE target_id='"+employee.id()+"' AND action='employee.login.created'")).isZero();
        }
    }
    @Test void loginAccessCannotHandOutMoreThanTheAdminHolds() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,203,"limited-provisioner","LIMITED_PROV_TEST","employee.profile.view","employee.account.manage","access.manage","access.view");
        }
        var employee=createEmployee(A,"alice",1,1,"Escalation Person");var strong=newRole("alice",A,"organization.manage");var weak=newRole("alice",A,"employee.profile.view");int before=LOGINS.created.size();
        var escalation=send("POST",loginAccess(A,employee.id()),token("limited-provisioner"),loginBody(loginEmail(),"OWN",strong.id()));
        assertThat(escalation.statusCode()).isEqualTo(403);assertThat(escalation.body()).contains("ROLE_PERMISSION_NOT_HELD");
        // A person limited to one legal entity cannot give whole-company access.
        var scope=send("POST",loginAccess(A,employee.id()),token("entity"),loginBody(loginEmail(),"TENANT",weak.id()));
        assertThat(scope.statusCode()).isEqualTo(403);assertThat(scope.body()).contains("SCOPE_NOT_HELD");
        assertThat(LOGINS.created).hasSize(before);
    }
    @Test void loginAccessStaysInsideOwnCompany() throws Exception {
        var employee=createEmployee(A,"alice",1,1,"Company A Person");var roleA=newRole("alice",A,"employee.profile.view");var roleB=newRole("bob",B,"employee.profile.view");int before=LOGINS.created.size();
        var crossTenant=send("POST",loginAccess(A,employee.id()),token("bob"),loginBody(loginEmail(),"OWN",roleA.id()));
        assertThat(crossTenant.statusCode()).isEqualTo(403);assertThat(crossTenant.body()).contains("TENANT_ACCESS_DENIED");
        var foreignEmployee=send("POST",loginAccess(B,employee.id()),token("bob"),loginBody(loginEmail(),"OWN",roleB.id()));
        assertThat(foreignEmployee.statusCode()).isEqualTo(404);assertThat(foreignEmployee.body()).contains("EMPLOYEE_NOT_FOUND");
        var foreignRole=send("POST",loginAccess(A,employee.id()),token("alice"),loginBody(loginEmail(),"OWN",roleB.id()));
        assertThat(foreignRole.statusCode()).isEqualTo(400);assertThat(foreignRole.body()).contains("ROLE_NOT_FOUND");
        assertThat(LOGINS.created).hasSize(before);
    }
    @Test void databaseOnlyLetsAuthorizedAdminsCreateLoginRows() throws Exception {
        try(Connection c=DriverManager.getConnection(POSTGRES.getJdbcUrl(),"postgres","test-admin-only")){
            seedRoleUser(c,A,204,"half-rights-db","HALF_RIGHTS_DB_TEST","access.manage","access.view");
        }
        try(Connection c=dataSource.getConnection();Statement s=c.createStatement()){
            bind(c,"half-rights-db",A);
            assertThatThrownBy(()->s.executeQuery("SELECT provision_member_login('"+A+"','half-rights-attempt','Half','OWN')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("Login provisioning denied");
            c.rollback();
            bind(c,"alice",A);
            assertThatThrownBy(()->s.executeUpdate("INSERT INTO user_accounts(id,issuer,subject,display_name,status) VALUES(gen_random_uuid(),'"+ISSUER+"','direct-insert','Direct','ACTIVE')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
            c.rollback();
            bind(c,"alice",A);
            assertThatThrownBy(()->s.executeUpdate("INSERT INTO tenant_memberships(id,tenant_id,user_id,status,access_scope) VALUES(gen_random_uuid(),'"+A+"','20000000-0000-0000-0000-000000000001','ACTIVE','TENANT')"))
                .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
            c.rollback();
            for(Object[] attempt:new Object[][]{{"recruiter",A,"OWN"},{"entity",A,"TENANT"},{"alice",B,"OWN"},{"alice",A,"EVERYTHING"}}){
                bind(c,(String)attempt[0],A);
                assertThatThrownBy(()->s.executeQuery("SELECT provision_member_login('"+attempt[1]+"','db-attempt-"+UUID.randomUUID()+"','Attempt','"+attempt[2]+"')"))
                    .as(Arrays.toString(attempt)).isInstanceOf(SQLException.class).hasMessageContaining("Login provisioning denied");
                c.rollback();
            }
        }
    }

    private long count(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) { rs.next(); return rs.getLong(1); }
    }
    private void bind(Connection c, String subject, UUID tenant) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT set_config('app.issuer',?,true), set_config('app.subject',?,true), set_config('app.tenant_id',?,true)")) {
            p.setString(1, ISSUER); p.setString(2, subject); p.setString(3, tenant.toString()); p.execute();
        }
    }
    private String profile(UUID id) { return "/api/v1/tenant/" + id + "/organization/profile"; }
    private String base() { return "http://127.0.0.1:" + port; }
    private HttpResponse<String> get(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base() + path)).timeout(java.time.Duration.ofSeconds(90));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    private String token(String subject) throws Exception { return signed(subject, ISSUER, "hrerp-api", Instant.now().plusSeconds(300), KEY); }
    private String signed(String subject, String issuer, String audience, Instant expiry, RSAKey key) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).subject(subject).audience(audience)
                .issueTime(Date.from(Instant.now().minusSeconds(600))).expirationTime(Date.from(expiry)).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}



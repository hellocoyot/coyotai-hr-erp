package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.identity.domain.PlatformRole;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import ai.coyot.hr.jobs.JobRunner;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@Import(JobsTest.TestJobs.class)
class JobsTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final List<String> RAN = Collections.synchronizedList(new ArrayList<>());
    static final CountDownLatch STARTED = new CountDownLatch(1);
    static final CountDownLatch RELEASE = new CountDownLatch(1);

    @TestConfiguration
    static class TestJobs {
        @Bean
        Job quick() {
            return job("test.quick", ctx -> {
                RAN.add("quick");
                ctx.note("did the work");
            });
        }

        @Bean
        Job broken() {
            return job("test.broken", ctx -> {
                throw new IllegalStateException("boom");
            });
        }

        @Bean
        Job slow() {
            return job("test.slow", ctx -> {
                RAN.add("slow");
                STARTED.countDown();
                try {
                    RELEASE.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        @Bean
        Job perCompany() {
            return job("test.per-company", ctx -> ctx.forEachCompany(company -> {
                RAN.add("company:" + TenantContext.current().tenantId());
                if (company.equals(BAD.get())) {
                    throw new IllegalStateException("one company fails");
                }
            }));
        }

        @Bean
        Job withModule() {
            return job("test.with-module", ctx -> ctx.forEachCompany("leave",
                    company -> RAN.add("module:" + TenantContext.current().tenantId())));
        }

        private static Job job(String name, java.util.function.Consumer<JobContext> work) {
            return new Job() {
                public String name() { return name; }
                public String description() { return "A test job"; }
                public String cron() { return "0 0 3 * * *"; }
                public void run(JobContext context) { work.accept(context); }
            };
        }
    }

    static final java.util.concurrent.atomic.AtomicReference<UUID> BAD = new java.util.concurrent.atomic.AtomicReference<>();

    @Autowired
    JobRunner runner;
    @Autowired
    ai.coyot.hr.platform.application.PlatformCompanyService platform;
    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    CompanyService companies;
    @Autowired
    org.springframework.transaction.support.TransactionTemplate transaction;

    @Test
    void aJobOfAModuleSkipsTheCompaniesThatDoNotHaveIt() {
        var with = companies.createCompany("With " + UUID.randomUUID(), null);
        var without = companies.createCompany("Without " + UUID.randomUUID(), null);
        ModuleControl.off(platform, without, "leave");
        RAN.clear();
        runner.runNow("test.with-module");
        assertThat(RAN).contains("module:" + with).doesNotContain("module:" + without);
        ModuleControl.allOn(platform, without);
        runner.runNow("test.with-module");
        assertThat(RAN).contains("module:" + without);
    }

    @Test
    void aRunIsRecordedWithItsResult() {
        var run = runner.runNow("test.quick");
        assertThat(run.status()).isEqualTo("OK");
        assertThat(run.message()).isEqualTo("did the work");
        assertThat(run.trigger()).isEqualTo("MANUAL");
        assertThat(runner.history("test.quick", 5).get(0).status()).isEqualTo("OK");
        assertThat(runner.list()).anyMatch(info -> info.name().equals("test.quick") && info.lastRun() != null);
    }

    @Test
    void aFailingJobIsRecordedAsFailedAndKeepsWorkingNextTime() {
        var run = runner.runNow("test.broken");
        assertThat(run.status()).isEqualTo("FAILED");
        assertThat(run.message()).contains("boom");
        assertThat(runner.runNow("test.broken").status()).isEqualTo("FAILED");
        assertThat(runner.runNow("test.quick").status()).isEqualTo("OK");
    }

    @Test
    void onlyOneServerRunsAJobAtATime() throws Exception {
        RAN.clear();
        var pool = Executors.newSingleThreadExecutor();
        var first = pool.submit(() -> runner.runNow("test.slow"));
        assertThat(STARTED.await(10, TimeUnit.SECONDS)).isTrue();
        // Another server (or the "run now" button) tries while the first is still going.
        var second = runner.runNow("test.slow");
        assertThat(second.status()).isEqualTo("SKIPPED");
        RELEASE.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS).status()).isEqualTo("OK");
        pool.shutdown();
        assertThat(RAN).containsExactly("slow");
        // Once it has finished, the lock is free again.
        assertThat(runner.runNow("test.quick").status()).isEqualTo("OK");
    }

    @Test
    void companyJobsRunInsideEachCompanyAndOneFailureDoesNotStopTheRest() {
        RAN.clear();
        var a = companies.createCompany("Jobs A " + UUID.randomUUID(), null);
        var b = companies.createCompany("Jobs B " + UUID.randomUUID(), null);
        BAD.set(a);
        var run = runner.runNow("test.per-company");
        BAD.set(null);
        assertThat(run.status()).isEqualTo("FAILED");
        assertThat(RAN).contains("company:" + a, "company:" + b);
    }

    @Test
    void suspendedCompaniesAreLeftOut() {
        RAN.clear();
        var c = companies.createCompany("Jobs C " + UUID.randomUUID(), null);
        TenantContext.runAs(TenantContext.Scope.forPlatform(null), () -> transaction.execute(tx -> jdbc.update(
                "update tenants set status = 'SUSPENDED' where id = ?", c)));
        runner.runNow("test.per-company");
        assertThat(RAN).doesNotContain("company:" + c);
    }

    @Test
    void platformAdminsRunJobsAndSupportOnlyLooks() throws Exception {
        var admin = signIn(platformUser(PlatformRole.ADMIN));
        var support = signIn(platformUser(PlatformRole.SUPPORT));
        mvc.perform(get("/api/platform/v1/jobs").cookie(support)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='identity.token-cleanup')]").isNotEmpty());
        mvc.perform(post("/api/platform/v1/jobs/test.quick/run").cookie(support).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/platform/v1/jobs/test.quick/run").cookie(admin).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OK"));
        mvc.perform(post("/api/platform/v1/jobs/nope/run").cookie(admin).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/platform/v1/log").cookie(admin))
                .andExpect(jsonPath("$.items[?(@.action=='job.run')]").isNotEmpty());
        mvc.perform(get("/api/platform/v1/jobs/test.quick/runs").cookie(admin)).andExpect(status().isOk());
    }

    @Test
    void theTokenCleanupJobRemovesOnlyOldExpiredLinks() {
        var user = users.save(User.invited("t" + UUID.randomUUID() + "@example.test", "T", false, Instant.now()));
        jdbc.update("""
                insert into user_tokens (id, user_id, purpose, token_hash, created_at, expires_at)
                values (uuidv7(), ?, 'RESET', 'old-' || ?, now() - interval '60 days', now() - interval '59 days'),
                       (uuidv7(), ?, 'RESET', 'recent-' || ?, now() - interval '3 days', now() - interval '2 days'),
                       (uuidv7(), ?, 'RESET', 'live-' || ?, now(), now() + interval '1 day')
                """, user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId());
        assertThat(runner.runNow("identity.token-cleanup").status()).isEqualTo("OK");
        var left = jdbc.queryForList("select token_hash from user_tokens where user_id = ?", String.class, user.getId());
        assertThat(left).hasSize(2).noneMatch(hash -> hash.startsWith("old-"));
    }

    private String platformUser(PlatformRole role) {
        var email = "j" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Platform Person", role, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        users.save(user);
        return email;
    }

    private Cookie signIn(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}

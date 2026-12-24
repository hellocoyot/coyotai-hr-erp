package ai.coyot.hr.jobs;

import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.PostConstruct;
import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

/** Schedules every {@link Job}, runs it on one server at a time, and records each run. */
@Component
public class JobRunner {

    private static final Logger LOG = LoggerFactory.getLogger(JobRunner.class);
    private static final Duration LONGEST_RUN = Duration.ofMinutes(30);

    @Schema(name = "JobInfo")
    public record Info(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String description,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String cron,
            Run lastRun) {
    }

    @Schema(name = "JobRun")
    public record Run(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant startedAt,
            Instant finishedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            String message,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String trigger) {
    }

    private final List<Job> jobs;
    private final JdbcTemplate jdbc;
    private final CompanyService companies;
    private final Clock clock;
    private final ModuleLookup modules;
    private final boolean enabled;
    private final LockProvider locks;
    private final String server;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    JobRunner(List<Job> jobs, JdbcTemplate jdbc, CompanyService companies, Clock clock, ModuleLookup modules,
            @Value("${app.jobs.enabled:true}") boolean enabled) {
        this.jobs = jobs.stream().sorted(Comparator.comparing(Job::name)).toList();
        this.jdbc = jdbc;
        this.companies = companies;
        this.clock = clock;
        this.modules = modules;
        this.enabled = enabled;
        this.locks = new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbc).usingDbTime().build());
        this.server = host() + "/" + ProcessHandle.current().pid();
    }

    @PostConstruct
    void schedule() {
        var names = jobs.stream().map(Job::name).distinct().count();
        if (names != jobs.size()) {
            throw new IllegalStateException("Two jobs share a name");
        }
        if (!enabled) {
            return;
        }
        scheduler.setThreadNamePrefix("job-");
        scheduler.setPoolSize(2);
        scheduler.initialize();
        for (var job : jobs) {
            scheduler.schedule(() -> run(job, "SCHEDULE"), new CronTrigger(job.cron(), ZoneOffset.UTC));
        }
    }

    public List<Info> list() {
        return jobs.stream().map(job -> new Info(job.name(), job.description(), job.cron(), lastRun(job.name())))
                .toList();
    }

    public List<Run> history(String name, int limit) {
        find(name);
        return jdbc.query("""
                select started_at, finished_at, status, message, trigger from job_runs
                where job_name = ? order by started_at desc, id desc limit ?
                """, (row, i) -> toRun(row), name, limit);
    }

    /** Runs a job now. Returns SKIPPED if it is already running somewhere. */
    public Run runNow(String name) {
        return run(find(name), "MANUAL");
    }

    private Job find(String name) {
        return jobs.stream().filter(job -> job.name().equals(name)).findFirst()
                .orElseThrow(() -> new JobException("job.missing"));
    }

    private Run run(Job job, String trigger) {
        var started = clock.instant();
        var lock = locks.lock(new LockConfiguration(started, job.name(), LONGEST_RUN, Duration.ZERO));
        if (lock.isEmpty()) {
            var id = record(job, started, "SKIPPED", "Already running on another server", trigger);
            LOG.info("Job {} skipped: already running", job.name());
            return new Run(started, started, "SKIPPED", "Already running on another server", trigger);
        }
        var id = record(job, started, "RUNNING", null, trigger);
        var notes = new ArrayList<String>();
        var failed = new ArrayList<String>();
        try {
            job.run(new JobContext() {
                @Override
                public void forEachCompany(Consumer<UUID> work) {
                    for (var company : companies.activeCompanyIds()) {
                        try {
                            TenantContext.runAs(new TenantContext.Scope(null, company), () -> {
                                work.accept(company);
                                return null;
                            });
                        } catch (RuntimeException e) {
                            LOG.error("Job {} failed for company {}", job.name(), company, e);
                            failed.add(company.toString());
                        }
                    }
                }

                @Override
                public void forEachCompany(String module, Consumer<UUID> work) {
                    forEachCompany(company -> {
                        if (modules.enabledFor(company).contains(module)) {
                            work.accept(company);
                        }
                    });
                }

                @Override
                public void note(String message) {
                    notes.add(message);
                }
            });
            if (failed.isEmpty()) {
                return finish(id, started, "OK", String.join("; ", notes), trigger);
            }
            return finish(id, started, "FAILED", "Failed for " + failed.size() + " company(ies). "
                    + String.join("; ", notes), trigger);
        } catch (RuntimeException e) {
            LOG.error("Job {} failed", job.name(), e);
            return finish(id, started, "FAILED", e.getClass().getSimpleName() + ": " + e.getMessage(), trigger);
        } finally {
            lock.get().unlock();
        }
    }

    private UUID record(Job job, Instant started, String status, String message, String trigger) {
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        jdbc.update("""
                insert into job_runs (id, job_name, started_at, finished_at, status, message, trigger, server)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, job.name(), Timestamp.from(started),
                status.equals("RUNNING") ? null : Timestamp.from(started), status, message, trigger, server);
        return id;
    }

    private Run finish(UUID id, Instant started, String status, String message, String trigger) {
        var finished = clock.instant();
        var text = message == null || message.isBlank() ? null
                : message.length() > 500 ? message.substring(0, 500) : message;
        jdbc.update("update job_runs set finished_at = ?, status = ?, message = ? where id = ?",
                Timestamp.from(finished), status, text, id);
        return new Run(started, finished, status, text, trigger);
    }

    private Run lastRun(String name) {
        return jdbc.query("""
                select started_at, finished_at, status, message, trigger from job_runs
                where job_name = ? order by started_at desc, id desc limit 1
                """, (row, i) -> toRun(row), name).stream().findFirst().orElse(null);
    }

    private static Run toRun(java.sql.ResultSet row) throws java.sql.SQLException {
        return new Run(row.getTimestamp("started_at").toInstant(),
                Optional.ofNullable(row.getTimestamp("finished_at")).map(Timestamp::toInstant).orElse(null),
                row.getString("status"), row.getString("message"), row.getString("trigger"));
    }

    private static String host() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (java.io.IOException e) {
            return "unknown";
        }
    }
}

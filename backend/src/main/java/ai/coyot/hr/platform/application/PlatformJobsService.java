package ai.coyot.hr.platform.application;

import ai.coyot.hr.jobs.JobRunner;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The platform admin's view of the scheduled jobs. */
@Service
public class PlatformJobsService {

    private final JobRunner jobs;
    private final PlatformLog log;
    private final TransactionTemplate transaction;

    PlatformJobsService(JobRunner jobs, PlatformLog log, TransactionTemplate transaction) {
        this.jobs = jobs;
        this.log = log;
        this.transaction = transaction;
    }

    public List<JobRunner.Info> list() {
        return jobs.list();
    }

    public List<JobRunner.Run> history(String name) {
        return jobs.history(name, 20);
    }

    public JobRunner.Run runNow(UUID admin, String name) {
        var run = jobs.runNow(name);
        TenantContext.runAs(TenantContext.Scope.forPlatform(admin), () -> transaction.execute(tx -> {
            log.record(admin, "job.run", null, name + ": " + run.status(), null);
            return null;
        }));
        return run;
    }
}

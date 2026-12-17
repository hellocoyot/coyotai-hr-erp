package ai.coyot.hr.workflow;

import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import org.springframework.stereotype.Component;

/** Reminds people of requests waiting 2 days, and moves requests waiting 4 days up to the Company admins. */
@Component
class ApprovalReminderJob implements Job {

    private final Approvals approvals;

    ApprovalReminderJob(Approvals approvals) {
        this.approvals = approvals;
    }

    @Override
    public String name() {
        return "workflow.reminders";
    }

    @Override
    public String description() {
        return "Reminds approvers of requests waiting 2 days and moves requests waiting 4 days up to the Company admins.";
    }

    @Override
    public String cron() {
        return "0 20 * * * *";
    }

    @Override
    public void run(JobContext context) {
        var touched = new int[1];
        context.forEachCompany(company -> touched[0] += approvals.remind());
        context.note("Sent " + touched[0] + " reminders or escalations");
    }
}

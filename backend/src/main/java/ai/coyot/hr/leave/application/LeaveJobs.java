package ai.coyot.hr.leave.application;

import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import org.springframework.stereotype.Component;

/** Adds the leave credits whose date has come. Several times a day, because midnight differs from branch to branch. */
@Component
class LeaveJobs implements Job {

    private final LeaveBalances balances;

    LeaveJobs(LeaveBalances balances) {
        this.balances = balances;
    }

    @Override
    public String name() {
        return "leave.credit";
    }

    @Override
    public String description() {
        return "Adds the leave days that people get on this date to their balances.";
    }

    @Override
    public String cron() {
        return "0 40 */3 * * *";
    }

    @Override
    public void run(JobContext context) {
        var added = new int[1];
        context.forEachCompany("leave", company -> added[0] += balances.creditEveryone());
        context.note("Added " + added[0] + " credits");
    }
}

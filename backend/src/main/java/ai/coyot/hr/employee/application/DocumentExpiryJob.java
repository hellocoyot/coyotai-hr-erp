package ai.coyot.hr.employee.application;

import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import org.springframework.stereotype.Component;

/** Once a day: reminders about documents that expire in 30 days, in 7 days or today. */
@Component
class DocumentExpiryJob implements Job {

    private final DocumentReminders reminders;

    DocumentExpiryJob(DocumentReminders reminders) {
        this.reminders = reminders;
    }

    @Override
    public String name() {
        return "documents.expiry";
    }

    @Override
    public String description() {
        return "Reminds HR about employee documents that expire in 30 days, in 7 days or today, and tells the employee 30 days before.";
    }

    @Override
    public String cron() {
        return "0 30 2 * * *";
    }

    @Override
    public void run(JobContext context) {
        var reminded = new int[1];
        context.forEachCompany("documents", company -> reminded[0] += reminders.remind());
        context.note("Reminded about " + reminded[0] + " documents");
    }
}

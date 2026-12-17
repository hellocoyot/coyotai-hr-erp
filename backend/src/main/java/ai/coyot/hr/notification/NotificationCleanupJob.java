package ai.coyot.hr.notification;

import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Removes in-app messages after 90 days. */
@Component
class NotificationCleanupJob implements Job {

    private final Notifications notifications;
    private final Clock clock;

    NotificationCleanupJob(Notifications notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "notification.cleanup";
    }

    @Override
    public String description() {
        return "Removes in-app notifications older than 90 days.";
    }

    @Override
    public String cron() {
        return "0 30 2 * * *";
    }

    @Override
    public void run(JobContext context) {
        var removed = new int[1];
        context.forEachCompany(company -> removed[0] += notifications.removeOlderThan(
                clock.instant().minus(Duration.ofDays(90))));
        context.note("Removed " + removed[0] + " old notifications");
    }
}

package ai.coyot.hr.attendance.application;

import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import org.springframework.stereotype.Component;

/** The scheduled attendance work: calculating closed days, and the missing-punch alerts. */
final class AttendanceJobs {

    private AttendanceJobs() {
    }

    @Component
    static class Calculate implements Job {

        private final AttendanceBatch batch;

        Calculate(AttendanceBatch batch) {
            this.batch = batch;
        }

        @Override
        public String name() {
            return "attendance.calculate";
        }

        @Override
        public String description() {
            return "Works out each person's attendance for the days that have ended on their branch's clock (present, half day, absent, late, overtime).";
        }

        @Override
        public String cron() {
            return "0 10 * * * *";
        }

        @Override
        public void run(JobContext context) {
            var written = new int[1];
            context.forEachCompany("attendance", company -> written[0] += batch.calculateClosedDays());
            context.note("Calculated " + written[0] + " days");
        }
    }

    @Component
    static class Alerts implements Job {

        private final AttendanceBatch batch;

        Alerts(AttendanceBatch batch) {
            this.batch = batch;
        }

        @Override
        public String name() {
            return "attendance.alerts";
        }

        @Override
        public String description() {
            return "Tells people who have not punched in, or have not punched out, after their shift time.";
        }

        @Override
        public String cron() {
            return "0 */15 * * * *";
        }

        @Override
        public void run(JobContext context) {
            var sent = new int[1];
            context.forEachCompany("attendance", company -> sent[0] += batch.sendAlerts());
            context.note("Sent " + sent[0] + " alerts");
        }
    }
}

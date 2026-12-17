package ai.coyot.hr.jobs;

/**
 * A task that runs by itself on a schedule. A module declares one by making a Spring bean that implements
 * this; the engine schedules it, lets only one server run it at a time, and records every run.
 */
public interface Job {

    /** A short unique name, for example {@code notifications.cleanup}. */
    String name();

    /** What it does, in a sentence a platform admin can read. */
    String description();

    /** When it runs: a Spring cron expression, always in UTC (seconds first). */
    String cron();

    void run(JobContext context);
}

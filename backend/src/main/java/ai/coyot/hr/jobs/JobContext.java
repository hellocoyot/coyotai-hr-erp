package ai.coyot.hr.jobs;

import java.util.UUID;
import java.util.function.Consumer;

/** What a job may use while it runs. */
public interface JobContext {

    /**
     * Runs {@code work} once for every active company, each inside that company's own data scope, so the usual
     * isolation applies. A failure in one company is noted and the others still run.
     */
    void forEachCompany(Consumer<UUID> work);

    /** The same, but only for the companies that have this module switched on. */
    void forEachCompany(String module, Consumer<UUID> work);

    /** Adds a line to the run's result, for example "removed 12 old messages". */
    void note(String message);
}

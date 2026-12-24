package ai.coyot.hr.tenancy.application;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Which product modules a company may use. Answered by the platform module. */
public interface ModuleLookup {

    /** A time the module was off; {@code onAt} is empty while it still is. */
    record Break(Instant offAt, Instant onAt) {
    }

    Set<String> enabledFor(UUID companyId);

    /** The times this module was off for the company, oldest first. */
    List<Break> breaksOf(UUID companyId, String module);
}

package ai.coyot.hr.organization.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The company's people by name. The employee module provides it, so this module does not depend on that one. */
public interface StaffNames {

    /** The names of these employees of the current company; ids it does not have are left out. */
    Map<UUID, String> names(Collection<UUID> employeeIds);

    /** Whether this employee of the current company works there today (has a job and has not left). */
    boolean works(UUID employeeId);
}

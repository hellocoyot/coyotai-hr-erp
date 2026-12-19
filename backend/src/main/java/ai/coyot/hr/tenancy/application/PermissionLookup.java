package ai.coyot.hr.tenancy.application;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Answered by the access module, so that tenancy does not depend on it. */
public interface PermissionLookup {

    record Granted(Set<Permission> permissions, boolean companyAdmin, Map<Permission, Reach> limits) {
    }

    /** What this person may do in the current company. */
    Granted grantedTo(UUID userId);
}

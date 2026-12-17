package ai.coyot.hr.tenancy.application;

import java.util.Set;
import java.util.UUID;

/** Which product modules a company may use. Answered by the platform module. */
public interface ModuleLookup {

    Set<String> enabledFor(UUID companyId);
}

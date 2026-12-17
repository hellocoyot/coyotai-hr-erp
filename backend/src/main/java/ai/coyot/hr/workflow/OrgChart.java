package ai.coyot.hr.workflow;

import java.util.Optional;
import java.util.UUID;

/**
 * Who reports to whom. The employee module provides this in Phase 1 by registering a bean; until then steps that
 * need it go to the Company admins and the history says so.
 */
public interface OrgChart {

    Optional<UUID> reportingManager(UUID userId);

    Optional<UUID> departmentHead(UUID userId);
}

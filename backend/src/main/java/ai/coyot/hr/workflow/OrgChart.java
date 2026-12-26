package ai.coyot.hr.workflow;

import ai.coyot.hr.access.application.RoleLookup;
import java.util.Optional;
import java.util.UUID;

/**
 * Who reports to whom. The employee module provides this in Phase 1 by registering a bean; until then steps that
 * need it go to the Company admins and the history says so.
 */
public interface OrgChart {

    Optional<UUID> reportingManager(UUID userId);

    /** The head of the person's department; may be the person themselves. */
    Optional<UUID> departmentHead(UUID userId);

    /** Where the person works today; empty when they have no job in the company. */
    Optional<RoleLookup.Place> place(UUID userId);
}

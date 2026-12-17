package ai.coyot.hr.tenancy.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** A platform admin looking inside a company ("view as"). Answered by the platform module. */
public interface SupportAccess {

    record ViewAs(UUID companyId, String companyName, String reason, Instant expiresAt) {
    }

    /** The open, unexpired session of this person, if any. */
    Optional<ViewAs> activeFor(UUID userId);
}

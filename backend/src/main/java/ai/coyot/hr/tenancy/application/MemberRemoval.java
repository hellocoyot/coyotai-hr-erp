package ai.coyot.hr.tenancy.application;

import java.util.UUID;

/** Published before a member is deactivated, inside the same transaction. */
public record MemberRemoval(UUID membershipId) {
}

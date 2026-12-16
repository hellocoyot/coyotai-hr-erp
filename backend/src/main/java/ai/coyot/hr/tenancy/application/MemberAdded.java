package ai.coyot.hr.tenancy.application;

import java.util.UUID;

/** Published inside the transaction that adds a member. */
public record MemberAdded(UUID membershipId, boolean companyAdmin, UUID by) {
}

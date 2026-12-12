package com.company.hrerp.shared.workflow;

import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import java.util.UUID;

/** Domain effects execute in the same transaction as the final workflow decision. */
public interface WorkflowDomain {
    boolean supports(String domain);
    /** Domain-specific rights apply to every decision, including intermediate steps. */
    default void authorizeDecision(Membership actor,String domain,UUID resource) {}
    void decided(Membership actor,String domain,UUID resource,boolean approved);
    Object context(Membership actor,String domain,UUID resource);
}

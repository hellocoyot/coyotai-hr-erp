package ai.coyot.hr.workflow;

import java.util.Map;
import java.util.UUID;

/**
 * Announced when a request is finished. The module that sent the request listens for it (with
 * {@code @TransactionalEventListener}) and acts: grants the leave, applies the change, and so on.
 *
 * @param choice what the approver picked, when the request had {@link ApprovalChoices}; else {@code null}
 */
public record ApprovalFinished(UUID tenantId, UUID requestId, String type, String subjectRef, Outcome outcome,
        UUID requesterId, UUID decidedBy, Map<String, String> payload, String choice) {

    public enum Outcome { APPROVED, REJECTED, CANCELLED }
}

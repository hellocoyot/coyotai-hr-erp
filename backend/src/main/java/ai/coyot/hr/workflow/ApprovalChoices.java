package ai.coyot.hr.workflow;

import java.util.List;

/**
 * Lets a module offer the approver a choice, for example how to excuse a late arrival. When a request has choices, one
 * must be picked to approve it; with several approvers the last one's counts. The result comes with
 * {@link ApprovalFinished}. The screen's texts are {@code approvals.choice.<request type>.<code>}.
 */
public interface ApprovalChoices {

    /** The kind of request, as in {@link ApprovalType#code()}. */
    String type();

    /** The codes to choose from for this request; empty when there is nothing to choose. */
    List<String> choices(String subjectRef);
}

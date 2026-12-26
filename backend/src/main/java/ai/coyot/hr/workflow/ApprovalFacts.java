package ai.coyot.hr.workflow;

import java.util.Map;

/**
 * Lets a module show facts on an open request that change while it waits, for example the balance or who else is away.
 * They are worked out each time the request is opened and are not stored.
 */
public interface ApprovalFacts {

    /** The kind of request, as in {@link ApprovalType#code()}. */
    String type();

    /** In the order to show them. {@code own}: the reader is the person who sent the request. */
    Map<String, String> facts(String subjectRef, boolean own);
}

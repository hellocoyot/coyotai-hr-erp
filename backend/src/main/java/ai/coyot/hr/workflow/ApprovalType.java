package ai.coyot.hr.workflow;

import java.util.List;

/**
 * A kind of request a module sends for approval. Register one as a Spring bean.
 *
 * @param code            for example {@code leave.request}
 * @param label           what people see
 * @param startable       true if people may start this kind of request themselves from the Approvals screen
 * @param conditionFields the payload fields a company may use in a step's condition (for example "days")
 * @param defaultSteps    the chain used until the company sets its own
 * @param decideOnly      true if the app makes the request itself from what happened: it can only be approved or
 *                        rejected, never withdrawn by the person or sent back to them, for nothing would send it again
 */
public record ApprovalType(String code, String label, boolean startable, List<String> conditionFields,
        List<StepDef> defaultSteps, boolean decideOnly) {

    public ApprovalType(String code, String label, boolean startable, List<String> conditionFields,
            List<StepDef> defaultSteps) {
        this(code, label, startable, conditionFields, defaultSteps, false);
    }
}

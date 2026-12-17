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
 */
public record ApprovalType(String code, String label, boolean startable, List<String> conditionFields,
        List<StepDef> defaultSteps) {
}

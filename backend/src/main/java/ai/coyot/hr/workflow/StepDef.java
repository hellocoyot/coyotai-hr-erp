package ai.coyot.hr.workflow;

import java.util.UUID;

/**
 * One step of a chain. {@code builtin} or {@code roleId} go with ROLE, {@code userId} with PERSON. A condition
 * (field, operator GT/GTE/LT/LTE/EQ/NE, value) makes the step apply only to some requests, for example
 * "days GT 3".
 */
public record StepDef(StepKind kind, String builtin, UUID roleId, UUID userId, String conditionField,
        String conditionOp, String conditionValue) {

    public static StepDef of(StepKind kind) {
        return new StepDef(kind, null, null, null, null, null, null);
    }
}

package ai.coyot.hr.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Optional;

/**
 * Lets a module split its requests into kinds, for example the kinds of leave, so that a company can choose different
 * approval steps for each.
 */
public interface ApprovalKinds {

    @Schema(name = "ApprovalKind")
    record Kind(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active) {
    }

    /** The kinds of request, as in {@link ApprovalType#code()}, that are split this way. */
    List<String> types();

    /** The company's kinds, in the order to show them. */
    List<Kind> all();

    /** The kind of one request. */
    Optional<String> kindOf(String type, String subjectRef);
}

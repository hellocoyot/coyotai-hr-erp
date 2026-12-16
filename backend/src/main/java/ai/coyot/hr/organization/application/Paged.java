package ai.coyot.hr.organization.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record Paged<T>(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<T> items,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total) {
}

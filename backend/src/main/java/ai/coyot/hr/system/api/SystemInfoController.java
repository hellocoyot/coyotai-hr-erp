package ai.coyot.hr.system.api;

import ai.coyot.hr.config.AppProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
class SystemInfoController {

    private final AppProperties app;

    SystemInfoController(AppProperties app) {
        this.app = app;
    }

    @GetMapping("/info")
    SystemInfo info() {
        return new SystemInfo(app.name(), app.version());
    }

    record SystemInfo(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String version) {
    }
}

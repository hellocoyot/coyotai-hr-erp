package ai.coyot.hr.platform.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.platform.application.PlanService;
import ai.coyot.hr.platform.application.PlatformCompanyService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Platform admins only (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1/plans")
class PlanController {

    @Schema(name = "NewPlanRequest")
    record CreateRequest(@NotBlank @Size(max = 100) String name, @Min(1) Integer employeeLimit,
            @NotNull List<String> modules) {
    }

    @Schema(name = "ChangePlanRequest")
    record UpdateRequest(@NotBlank @Size(max = 100) String name, @Min(1) Integer employeeLimit,
            @NotNull List<String> modules, @NotNull Long version) {
    }

    @Schema(name = "PlanActiveRequest")
    record ActiveRequest(boolean active) {
    }

    private final PlatformCompanyService platform;

    PlanController(PlatformCompanyService platform) {
        this.platform = platform;
    }

    @GetMapping
    List<PlanService.Plan> list(@AuthenticationPrincipal AppPrincipal admin) {
        return platform.plans(admin.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PlatformCompanyController.Created create(@AuthenticationPrincipal AppPrincipal admin,
            @Valid @RequestBody CreateRequest body) {
        return new PlatformCompanyController.Created(
                platform.createPlan(admin.id(), body.name(), body.employeeLimit(), body.modules()));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id,
            @Valid @RequestBody UpdateRequest body) {
        platform.updatePlan(admin.id(), id, body.name(), body.employeeLimit(), body.modules(), body.version());
    }

    @PostMapping("/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void active(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id,
            @RequestBody ActiveRequest body) {
        platform.setPlanActive(admin.id(), id, body.active());
    }
}

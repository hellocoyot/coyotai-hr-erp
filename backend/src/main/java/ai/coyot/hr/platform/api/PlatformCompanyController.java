package ai.coyot.hr.platform.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.platform.application.PlatformCompanyService;
import ai.coyot.hr.tenancy.application.CompanyAdministration;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Platform admins only (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1")
class PlatformCompanyController {

    @Schema(name = "NewCompanyRequest")
    record CreateRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull UUID planId,
            @Min(1) Integer employeeLimit,
            @NotBlank @Size(max = 200) String adminName,
            @NotBlank @Email @Size(max = 254) String adminEmail) {
    }

    @Schema(name = "ChangeCompanyRequest")
    record UpdateRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull UUID planId,
            @Min(1) Integer employeeLimit,
            @NotNull Set<String> modules,
            @NotNull Long version) {
    }

    @Schema(name = "CompanyStatusRequest")
    record StatusRequest(@NotBlank String status) {
    }

    @Schema(name = "AddMemberRequest")
    record MemberRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String fullName,
            boolean companyAdmin) {
    }

    @Schema(name = "CreatedId")
    record Created(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final PlatformCompanyService platform;

    PlatformCompanyController(PlatformCompanyService platform) {
        this.platform = platform;
    }

    @GetMapping("/companies")
    CompanyAdministration.Found list(@AuthenticationPrincipal AppPrincipal admin,
            @RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "") String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return platform.list(admin.id(), search, status, page, size);
    }

    @PostMapping("/companies")
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@AuthenticationPrincipal AppPrincipal admin, @Valid @RequestBody CreateRequest body) {
        return new Created(platform.create(admin.id(), body.name(), body.planId(), body.employeeLimit(),
                body.adminName(), body.adminEmail()));
    }

    @GetMapping("/companies/{id}")
    PlatformCompanyService.Detail detail(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id) {
        return platform.detail(admin.id(), id);
    }

    @PutMapping("/companies/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id,
            @Valid @RequestBody UpdateRequest body) {
        platform.update(admin.id(), id, body.name(), body.planId(), body.employeeLimit(), body.modules(),
                body.version());
    }

    @PostMapping("/companies/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void status(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID id,
            @Valid @RequestBody StatusRequest body) {
        platform.setStatus(admin.id(), id, body.status());
    }

    @PostMapping("/companies/{companyId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    Created addMember(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID companyId,
            @Valid @RequestBody MemberRequest body) {
        return new Created(platform.addMember(companyId, body.email(), body.fullName(), body.companyAdmin(),
                admin.id()));
    }

    @GetMapping("/usage")
    PlatformCompanyService.Usage usage(@AuthenticationPrincipal AppPrincipal admin) {
        return platform.usage(admin.id());
    }

    @GetMapping("/log")
    ai.coyot.hr.platform.application.PlatformLog.Entries log(@AuthenticationPrincipal AppPrincipal admin,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return platform.log(admin.id(), page, size);
    }

    @GetMapping("/modules")
    List<String> modules(@AuthenticationPrincipal AppPrincipal admin) {
        return platform.moduleCodes(admin.id());
    }
}

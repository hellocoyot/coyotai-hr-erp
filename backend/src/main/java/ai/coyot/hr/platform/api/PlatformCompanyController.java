package ai.coyot.hr.platform.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.platform.application.PlatformCompanyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Platform admins only (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/platform/v1/companies")
class PlatformCompanyController {

    record CompanyRequest(@NotBlank @Size(max = 200) String name) {
    }

    record MemberRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String fullName,
            boolean companyAdmin) {
    }

    record Created(UUID id) {
    }

    private final PlatformCompanyService platform;

    PlatformCompanyController(PlatformCompanyService platform) {
        this.platform = platform;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Created create(@AuthenticationPrincipal AppPrincipal admin, @Valid @RequestBody CompanyRequest body) {
        return new Created(platform.createCompany(body.name(), admin.id()));
    }

    @PostMapping("/{companyId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    Created addMember(@AuthenticationPrincipal AppPrincipal admin, @PathVariable UUID companyId,
            @Valid @RequestBody MemberRequest body) {
        return new Created(platform.addMember(companyId, body.email(), body.fullName(), body.companyAdmin(),
                admin.id()));
    }
}

package ai.coyot.hr.tenancy.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class CompanyController {

    record Mine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CompanyService.MyCompany> companies,
            UUID activeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> permissions) {
    }

    record InviteRequest(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 200) String fullName) {
    }

    record Invited(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record ActiveRequest(@NotNull UUID companyId) {
    }

    private final CompanyService companies;

    CompanyController(CompanyService companies) {
        this.companies = companies;
    }

    @GetMapping("/api/v1/companies/mine")
    Mine mine(@AuthenticationPrincipal AppPrincipal user) {
        var scope = TenantContext.current();
        return new Mine(companies.companiesOf(user.id()), scope.tenantId(),
                scope.permissions().stream().map(Permission::code).sorted().toList());
    }

    @PostMapping("/api/v1/companies/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void choose(@AuthenticationPrincipal AppPrincipal user, @Valid @RequestBody ActiveRequest body,
            HttpServletRequest request) {
        if (companies.companiesOf(user.id()).stream().noneMatch(c -> c.id().equals(body.companyId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        request.getSession().setAttribute(ActiveCompanyInterceptor.SESSION_KEY, body.companyId());
    }

    @GetMapping("/api/v1/company/members")
    CompanyService.Members members(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return companies.members(page, size);
    }

    @PostMapping("/api/v1/company/members")
    @ResponseStatus(HttpStatus.CREATED)
    Invited invite(@Valid @RequestBody InviteRequest body) {
        return new Invited(companies.invite(body.email(), body.fullName()));
    }

    @PostMapping("/api/v1/company/members/{id}/deactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivate(@PathVariable UUID id) {
        companies.deactivate(id);
    }
}

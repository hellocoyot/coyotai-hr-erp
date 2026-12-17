package ai.coyot.hr.organization.api;

import ai.coyot.hr.organization.application.CompanySettingsService;
import ai.coyot.hr.organization.application.OrganizationException;
import ai.coyot.hr.organization.domain.CompanySettings.DateFormat;
import ai.coyot.hr.organization.domain.CompanySettings.TimeFormat;
import ai.coyot.hr.organization.domain.CompanySettings.WeekStart;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The company's profile and settings. Everyone in the company may read; changing needs organization.edit. */
@RestController
@RequestMapping("/api/v1/company")
class CompanySettingsController {

    record SettingsRequest(
            @Size(max = 200) String displayName,
            @Email @Size(max = 254) String contactEmail,
            @Size(max = 40) String phone,
            @Size(max = 200) String website,
            @NotNull DateFormat dateFormat,
            @NotNull TimeFormat timeFormat,
            @NotBlank @Size(max = 10) String language,
            @NotNull WeekStart weekStartsOn,
            @NotNull @Pattern(regexp = "[A-Za-z0-9]{0,10}") String employeeIdPrefix,
            @Min(3) @Max(8) int employeeIdDigits,
            Long version) {
    }

    record HideRequest(boolean hidden) {
    }

    private final CompanySettingsService settings;

    CompanySettingsController(CompanySettingsService settings) {
        this.settings = settings;
    }

    @GetMapping("/settings")
    CompanySettingsService.View get() {
        return settings.get();
    }

    @PutMapping("/settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void save(@Valid @RequestBody SettingsRequest body) {
        settings.save(new CompanySettingsService.Details(body.displayName(), body.contactEmail(), body.phone(),
                body.website(), body.dateFormat(), body.timeFormat(), body.language(), body.weekStartsOn(),
                body.employeeIdPrefix(), body.employeeIdDigits()), body.version());
    }

    @GetMapping("/checklist")
    CompanySettingsService.Checklist checklist() {
        return settings.checklist();
    }

    @PostMapping("/checklist/hidden")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hide(@RequestBody HideRequest body) {
        settings.hideChecklist(body.hidden());
    }

    @ExceptionHandler
    ProblemDetail handle(OrganizationException error) {
        var problem = ProblemDetail.forStatus(
                error.code().equals("record.changed") ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

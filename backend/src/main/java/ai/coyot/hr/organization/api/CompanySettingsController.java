package ai.coyot.hr.organization.api;

import ai.coyot.hr.organization.application.CompanySettingsService;
import ai.coyot.hr.organization.application.OrganizationException;
import ai.coyot.hr.organization.domain.CompanySettings.DateFormat;
import ai.coyot.hr.organization.domain.CompanySettings.TimeFormat;
import ai.coyot.hr.organization.domain.CompanySettings.WeekStart;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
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

    @PostMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void uploadLogo(@RequestParam("file") MultipartFile file) throws IOException {
        settings.saveLogo(file.getOriginalFilename(), file.getBytes());
    }

    @DeleteMapping("/logo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeLogo() {
        settings.removeLogo();
    }

    @GetMapping("/logo")
    ResponseEntity<byte[]> logo() {
        return settings.logo()
                .map(file -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(file.contentType()))
                        .header("X-Content-Type-Options", "nosniff")
                        .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                        .body(file.bytes()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @ExceptionHandler
    ProblemDetail handle(OrganizationException error) {
        var problem = ProblemDetail.forStatus(
                error.code().equals("record.changed") ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

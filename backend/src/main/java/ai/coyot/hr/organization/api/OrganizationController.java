package ai.coyot.hr.organization.api;

import ai.coyot.hr.organization.application.DepartmentService;
import ai.coyot.hr.organization.application.LegalEntityService;
import ai.coyot.hr.organization.application.ListKind;
import ai.coyot.hr.organization.application.ListService;
import ai.coyot.hr.organization.application.LocationService;
import ai.coyot.hr.organization.application.OrganizationException;
import ai.coyot.hr.organization.application.Paged;
import ai.coyot.hr.organization.application.ReferenceData;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A company's structure. Permissions are checked in the services. */
@RestController
@RequestMapping("/api/v1/organization")
class OrganizationController {

    record LegalEntityRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank String countryCode,
            @NotBlank String currency,
            @Min(1) @Max(12) int fiscalYearStartMonth,
            @Size(max = 500) String address,
            @Size(max = 500) String letterhead,
            Map<String, String> registrations,
            Long version) {

        LegalEntityService.Details details() {
            return new LegalEntityService.Details(name, countryCode, currency, fiscalYearStartMonth, address,
                    letterhead, registrations);
        }
    }

    record BranchRequest(
            @NotBlank @Size(max = 200) String name,
            @NotNull UUID legalEntityId,
            @Size(max = 500) String address,
            @NotBlank String timeZone,
            @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
            @Min(10) @Max(5000) Integer radiusM,
            List<LocationService.@NotNull @Valid Off> weeklyOffs,
            java.time.LocalDate weeklyOffsFrom,
            Long version) {

        LocationService.Details details() {
            return new LocationService.Details(name, legalEntityId, address, timeZone, latitude, longitude, radiusM,
                    weeklyOffs, weeklyOffsFrom);
        }
    }

    record DepartmentRequest(@NotBlank @Size(max = 100) String name, UUID parentId, UUID headId, Long version) {
    }

    record ListRequest(@NotBlank @Size(max = 100) String name, @Min(0) @Max(100000) int sortOrder, Long version) {
    }

    record SwitchRequest(boolean active) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record Reference(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ReferenceData.Country> countries,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ReferenceData.RegistrationType> registrationTypes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> timeZones) {
    }

    private final LegalEntityService legalEntities;
    private final LocationService branches;
    private final DepartmentService departments;
    private final ListService lists;
    private final ReferenceData reference;

    OrganizationController(LegalEntityService legalEntities, LocationService branches, DepartmentService departments,
            ListService lists, ReferenceData reference) {
        this.legalEntities = legalEntities;
        this.branches = branches;
        this.departments = departments;
        this.lists = lists;
        this.reference = reference;
    }

    @GetMapping("/reference")
    Reference reference() {
        TenantContext.require(Permission.ORGANIZATION_VIEW);
        return new Reference(reference.countries(), reference.registrationTypes(),
                ZoneId.getAvailableZoneIds().stream().filter(z -> z.contains("/") && !z.startsWith("Etc/"))
                        .sorted().toList());
    }

    @GetMapping("/legal-entities")
    Paged<LegalEntityService.View> legalEntities(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "200") @Min(1) @Max(500) int size) {
        return legalEntities.list(page, size);
    }

    @PostMapping("/legal-entities")
    @ResponseStatus(HttpStatus.CREATED)
    Saved addLegalEntity(@Valid @RequestBody LegalEntityRequest body) {
        return new Saved(legalEntities.save(null, null, body.details()));
    }

    @PutMapping("/legal-entities/{id}")
    Saved changeLegalEntity(@PathVariable UUID id, @Valid @RequestBody LegalEntityRequest body) {
        return new Saved(legalEntities.save(id, body.version(), body.details()));
    }

    @PostMapping("/legal-entities/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void legalEntityActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        legalEntities.setActive(id, body.active());
    }

    @GetMapping("/branches")
    Paged<LocationService.View> branches(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "200") @Min(1) @Max(500) int size) {
        return branches.list(page, size);
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    Saved addBranch(@Valid @RequestBody BranchRequest body) {
        return new Saved(branches.save(null, null, body.details()));
    }

    @PutMapping("/branches/{id}")
    Saved changeBranch(@PathVariable UUID id, @Valid @RequestBody BranchRequest body) {
        return new Saved(branches.save(id, body.version(), body.details()));
    }

    @PostMapping("/branches/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void branchActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        branches.setActive(id, body.active());
    }

    @GetMapping("/departments")
    Paged<DepartmentService.View> departments(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "200") @Min(1) @Max(500) int size) {
        return departments.list(page, size);
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    Saved addDepartment(@Valid @RequestBody DepartmentRequest body) {
        return new Saved(departments.save(null, null, body.name(), body.parentId(), body.headId()));
    }

    @PutMapping("/departments/{id}")
    Saved changeDepartment(@PathVariable UUID id, @Valid @RequestBody DepartmentRequest body) {
        return new Saved(departments.save(id, body.version(), body.name(), body.parentId(), body.headId()));
    }

    @PostMapping("/departments/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void departmentActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        departments.setActive(id, body.active());
    }

    @GetMapping("/lists/{kind}")
    Paged<ListService.View> list(@PathVariable ListKind kind, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "200") @Min(1) @Max(500) int size) {
        return lists.list(kind, page, size);
    }

    @PostMapping("/lists/{kind}")
    @ResponseStatus(HttpStatus.CREATED)
    Saved addItem(@PathVariable ListKind kind, @Valid @RequestBody ListRequest body) {
        return new Saved(lists.save(kind, null, null, body.name(), body.sortOrder()));
    }

    @PutMapping("/lists/{kind}/{id}")
    Saved changeItem(@PathVariable ListKind kind, @PathVariable UUID id, @Valid @RequestBody ListRequest body) {
        return new Saved(lists.save(kind, id, body.version(), body.name(), body.sortOrder()));
    }

    @PostMapping("/lists/{kind}/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void itemActive(@PathVariable ListKind kind, @PathVariable UUID id, @RequestBody SwitchRequest body) {
        lists.setActive(kind, id, body.active());
    }

    @ExceptionHandler
    ProblemDetail handle(OrganizationException error) {
        var conflict = error.code().equals("name.taken") || error.code().equals("record.changed");
        var problem = ProblemDetail.forStatus(conflict ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

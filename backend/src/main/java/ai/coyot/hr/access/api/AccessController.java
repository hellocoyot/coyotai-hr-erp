package ai.coyot.hr.access.api;

import ai.coyot.hr.access.application.AccessException;
import ai.coyot.hr.access.application.RoleService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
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
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestController
@RequestMapping("/api/v1/access")
class AccessController {

    record RoleRequest(@NotBlank @Size(max = 100) String name, @NotNull List<@NotNull String> permissions,
            Long version) {
    }

    record RoleSwitch(boolean active) {
    }

    record RoleSaved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record AssignRequest(@NotNull List<RoleService.@NotNull Assignment> roles) {
    }

    record Roles(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<RoleService.View> items) {
    }

    private final RoleService service;

    AccessController(RoleService service) {
        this.service = service;
    }

    @GetMapping("/roles")
    Roles roles() {
        return new Roles(service.roles());
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    RoleSaved add(@Valid @RequestBody RoleRequest body) {
        return new RoleSaved(service.save(null, null, body.name(), body.permissions()));
    }

    @PutMapping("/roles/{id}")
    RoleSaved change(@PathVariable UUID id, @Valid @RequestBody RoleRequest body) {
        return new RoleSaved(service.save(id, body.version(), body.name(), body.permissions()));
    }

    @PostMapping("/roles/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void active(@PathVariable UUID id, @RequestBody RoleSwitch body) {
        service.setActive(id, body.active());
    }

    @GetMapping("/people")
    RoleService.People people(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "100") @Min(1) @Max(500) int size) {
        return service.people(page, size);
    }

    @PutMapping("/people/{membershipId}/roles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void assign(@PathVariable UUID membershipId, @Valid @RequestBody AssignRequest body) {
        service.assign(membershipId, body.roles());
    }
}

/** For every controller: removing the last administrator can be refused from the members screen too. */
@RestControllerAdvice
class AccessErrorHandler {

    @ExceptionHandler
    ProblemDetail handle(AccessException error) {
        var conflict = List.of("name.taken", "record.changed", "admin.last").contains(error.code());
        var problem = ProblemDetail.forStatus(conflict ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

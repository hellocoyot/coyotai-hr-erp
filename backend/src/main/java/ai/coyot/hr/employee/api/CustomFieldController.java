package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.CustomFieldService;
import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.domain.CustomField;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The company's own fields on employee profiles. */
@RestController
@RequestMapping("/api/v1/custom-fields")
class CustomFieldController {

    record FieldRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull CustomField.Type type,
            List<@Size(max = 100) String> choices,
            Boolean required,
            @Min(0) @Max(100000) Integer sortOrder,
            Long version) {
    }

    record SwitchRequest(boolean active) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private static final Set<String> CONFLICTS = Set.of("record.changed", "customfield.name-taken");

    private final CustomFieldService fields;

    CustomFieldController(CustomFieldService fields) {
        this.fields = fields;
    }

    @GetMapping
    List<CustomFieldService.View> list() {
        return fields.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Saved create(@Valid @RequestBody FieldRequest body) {
        return new Saved(fields.save(null, null, details(body)));
    }

    @PutMapping("/{id}")
    Saved change(@PathVariable UUID id, @Valid @RequestBody FieldRequest body) {
        if (body.version() == null) {
            throw new EmployeeException("record.changed");
        }
        return new Saved(fields.save(id, body.version(), details(body)));
    }

    @PutMapping("/{id}/active")
    void setActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        fields.setActive(id, body.active());
    }

    private static CustomFieldService.Details details(FieldRequest body) {
        return new CustomFieldService.Details(body.name(), body.type(), body.choices(),
                Boolean.TRUE.equals(body.required()), body.sortOrder() == null ? 0 : body.sortOrder());
    }

    @ExceptionHandler
    ProblemDetail handle(EmployeeException error) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(error.code()) ? HttpStatus.CONFLICT
                : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

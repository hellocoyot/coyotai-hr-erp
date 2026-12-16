package com.company.hrerp.organization.customfield;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class CustomFieldController {
    public record Values(@NotNull @Size(max = 100) Map<String, String> values) {}
    private final CustomFieldService service;
    public CustomFieldController(CustomFieldService service) { this.service = service; }

    @GetMapping("/configuration/custom-fields") public List<CustomFieldService.Field> list(@PathVariable UUID tenantId) {
        return service.list(tenantId);
    }
    @PostMapping("/configuration/custom-fields") @ResponseStatus(HttpStatus.CREATED) public CustomFieldService.Field create(
            @PathVariable UUID tenantId, @Valid @RequestBody CustomFieldService.Input input) {
        return service.save(tenantId, null, input);
    }
    @PutMapping("/configuration/custom-fields/{id}") public CustomFieldService.Field update(@PathVariable UUID tenantId,
            @PathVariable UUID id, @Valid @RequestBody CustomFieldService.Input input) {
        return service.save(tenantId, id, input);
    }
    @GetMapping("/employees/{employeeId}/custom-fields") public CustomFieldService.EmployeeFields employee(
            @PathVariable UUID tenantId, @PathVariable UUID employeeId) {
        return service.employee(tenantId, employeeId);
    }
    @PutMapping("/employees/{employeeId}/custom-fields") public CustomFieldService.EmployeeFields saveEmployee(
            @PathVariable UUID tenantId, @PathVariable UUID employeeId, @Valid @RequestBody Values input) {
        return service.saveEmployee(tenantId, employeeId, input.values());
    }
}

package com.company.hrerp.employee;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/employees/{employeeId}/login-access")
public class EmployeeLoginController {
    private final EmployeeLoginService service;
    public EmployeeLoginController(EmployeeLoginService service) { this.service = service; }
    /** The response carries a one-time temporary password, so it must never be cached anywhere. */
    @PostMapping public ResponseEntity<EmployeeLoginService.Result> create(@PathVariable UUID tenantId,
            @PathVariable UUID employeeId, @Valid @RequestBody EmployeeLoginService.Input body) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .header("Pragma", "no-cache").body(service.provision(tenantId, employeeId, body));
    }
}

package com.company.hrerp.shared.audit;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/audit-logs")
public class AuditLogController {
    private final AuditLogService service;
    public AuditLogController(AuditLogService service) { this.service = service; }
    @GetMapping public AuditLogService.Page search(@PathVariable UUID tenantId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String action, @RequestParam(required = false) UUID actorId,
            @RequestParam(defaultValue = "0") int page) {
        return service.search(tenantId, from, to, action, actorId, page);
    }
}

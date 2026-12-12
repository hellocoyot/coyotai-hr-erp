package com.company.hrerp.shared.notification;

import com.company.hrerp.employee.EmployeeDtos.Page;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/me/notifications")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service){this.service=service;}
    @GetMapping public Page<NotificationService.Notice> list(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.own(tenantId,page,size);}
    @PostMapping("/{id}/read") public void read(@PathVariable UUID tenantId,@PathVariable UUID id){service.read(tenantId,id);}
}

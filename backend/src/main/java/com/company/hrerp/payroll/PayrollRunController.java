package com.company.hrerp.payroll;

import com.company.hrerp.payroll.PayrollRunDtos.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/payroll/runs")
public class PayrollRunController {
    private final PayrollRunService service;
    public PayrollRunController(PayrollRunService service){this.service=service;}
    @GetMapping public List<Run> list(@PathVariable UUID tenantId){return service.list(tenantId);}
    @PostMapping public Run create(@PathVariable UUID tenantId,@Valid @RequestBody Create in){return service.create(tenantId,in);}
    @GetMapping("/{id}") public Detail detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id);}
    @PostMapping("/{id}/calculate") public Detail calculate(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command in){return service.calculate(tenantId,id,in);}
    @PostMapping("/{id}/submit") public Detail submit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command in){return service.submit(tenantId,id,in);}
    @PostMapping("/{id}/finalize") public Detail finalizeRun(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command in){return service.finalizeRun(tenantId,id,in);}
}

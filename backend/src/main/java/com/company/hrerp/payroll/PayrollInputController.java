package com.company.hrerp.payroll;

import com.company.hrerp.payroll.PayrollRunDtos.InputCreate;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/payroll/inputs")
public class PayrollInputController {
    private final PayrollInputService service;
    public PayrollInputController(PayrollInputService service){this.service=service;}
    @GetMapping public List<Map<String,Object>> list(@PathVariable UUID tenantId){return service.list(tenantId);}
    @PostMapping public Map<String,Object> create(@PathVariable UUID tenantId,@Valid @RequestBody InputCreate in){return service.create(tenantId,in);}
}

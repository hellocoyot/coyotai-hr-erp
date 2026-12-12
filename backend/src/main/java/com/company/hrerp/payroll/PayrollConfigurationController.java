package com.company.hrerp.payroll;

import com.company.hrerp.payroll.PayrollDtos.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/payroll")
public class PayrollConfigurationController {
    private final PayrollConfigurationService service;
    public PayrollConfigurationController(PayrollConfigurationService service){this.service=service;}
    @GetMapping("/definitions") public List<Definition> definitions(@PathVariable UUID tenantId){return service.definitions(tenantId);}
    @PostMapping("/definitions") public Definition create(@PathVariable UUID tenantId,@Valid @RequestBody DefinitionInput in){return service.publish(tenantId,null,in);}
    @PostMapping("/definitions/{id}/versions") public Definition revise(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody DefinitionInput in){return service.publish(tenantId,id,in);}
    @PatchMapping("/definitions/{id}/status") public Definition status(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody StatusInput in){return service.status(tenantId,id,in);}
    @GetMapping("/periods") public List<Period> periods(@PathVariable UUID tenantId){return service.periods(tenantId);}
    @PostMapping("/periods") public Period createPeriod(@PathVariable UUID tenantId,@Valid @RequestBody PeriodInput in){return service.createPeriod(tenantId,in);}
    @PostMapping("/salary-preview") public SalaryCalculator.Result preview(@PathVariable UUID tenantId,@Valid @RequestBody PreviewInput in){return service.preview(tenantId,in);}
    @GetMapping("/salaries") public List<Assignment> salaries(@PathVariable UUID tenantId){return service.assignments(tenantId);}
    @PostMapping("/salaries") public Assignment assign(@PathVariable UUID tenantId,@Valid @RequestBody AssignmentInput in){return service.assign(tenantId,in);}
}

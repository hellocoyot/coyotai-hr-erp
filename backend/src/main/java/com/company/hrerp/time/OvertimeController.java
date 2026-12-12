package com.company.hrerp.time;

import com.company.hrerp.time.OvertimeService.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class OvertimeController {
    private final OvertimeService service;
    public OvertimeController(OvertimeService service){this.service=service;}
    @GetMapping("/overtime-policies") public List<Policy> policies(@PathVariable UUID tenantId){return service.policies(tenantId,false);}
    @GetMapping("/me/overtime-policies") public List<Policy> ownPolicies(@PathVariable UUID tenantId){return service.policies(tenantId,true);}
    @PostMapping("/overtime-policies") public Policy createPolicy(@PathVariable UUID tenantId,@Valid @RequestBody PolicyInput in){return service.publish(tenantId,null,in);}
    @PostMapping("/overtime-policies/{id}/versions") public Policy version(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody PolicyInput in){return service.publish(tenantId,id,in);}
    @PatchMapping("/overtime-policies/{id}/status") public Policy status(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody TimeDtos.DefinitionStatus in){return service.status(tenantId,id,in);}
    @GetMapping("/overtime-requests") public List<Request> requests(@PathVariable UUID tenantId){return service.list(tenantId,false);}
    @GetMapping("/me/overtime-requests") public List<Request> own(@PathVariable UUID tenantId){return service.list(tenantId,true);}
    @PostMapping("/me/overtime-requests") public Request create(@PathVariable UUID tenantId,@Valid @RequestBody Input in){return service.create(tenantId,in);}
}

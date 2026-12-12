package com.company.hrerp.shared.workflow;

import com.company.hrerp.shared.workflow.WorkflowService.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/workflows")
public class WorkflowController {
    private final WorkflowService service;
    public WorkflowController(WorkflowService service){this.service=service;}
    @GetMapping("/routes") public List<Route> routes(@PathVariable UUID tenantId){return service.routes(tenantId);}
    @GetMapping("/route-versions") public List<Route> versions(@PathVariable UUID tenantId){return service.routeVersions(tenantId);}
    @PostMapping("/routes") public Route create(@PathVariable UUID tenantId,@Valid @RequestBody RouteInput input){return service.publish(tenantId,null,input);}
    @PostMapping("/routes/{id}/versions") public Route version(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RouteInput input){return service.publish(tenantId,id,input);}
    @GetMapping("/inbox") public List<Request> inbox(@PathVariable UUID tenantId){return service.inbox(tenantId);}
    @GetMapping("/{id}/history") public List<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,id);}
    @GetMapping("/{id}/context") public Object context(@PathVariable UUID tenantId,@PathVariable UUID id){return service.context(tenantId,id);}
    @PostMapping("/{id}/decisions") public Request decide(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Decision input){return service.decide(tenantId,id,input);}
}

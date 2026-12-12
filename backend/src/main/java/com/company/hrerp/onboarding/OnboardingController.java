package com.company.hrerp.onboarding;

import com.company.hrerp.onboarding.OnboardingDtos.*;
import com.company.hrerp.employee.EmployeeDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class OnboardingController {
    private final OnboardingService service;
    public OnboardingController(OnboardingService service){this.service=service;}
    @GetMapping("/onboarding/templates") public List<Template> templates(@PathVariable UUID tenantId){return service.templates(tenantId);}
    @PostMapping("/onboarding/templates") public Template createTemplate(@PathVariable UUID tenantId,@Valid @RequestBody TemplateInput body){return service.publish(tenantId,null,body);}
    @PostMapping("/onboarding/templates/{id}/versions") public Template publish(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody TemplateInput body){return service.publish(tenantId,id,body);}
    @PatchMapping("/onboarding/templates/{id}/status") public Template status(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody TemplateStatus body){return service.status(tenantId,id,body);}
    @GetMapping("/onboarding") public Page<Instance> list(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String status,@RequestParam(required=false) UUID branchId,@RequestParam(required=false) UUID departmentId){return service.list(tenantId,false,page,size,status,branchId,departmentId);}
    @PostMapping("/onboarding") public Detail start(@PathVariable UUID tenantId,@Valid @RequestBody Start body){return service.start(tenantId,body);}
    @GetMapping("/onboarding/{id}") public Detail detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id,false);}
    @PostMapping("/onboarding/{id}/complete") public Detail complete(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Complete body){return service.complete(tenantId,id,body);}
    @PostMapping("/onboarding/{id}/cancel") public Detail cancel(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Complete body){return service.cancel(tenantId,id,body);}
    @PostMapping("/onboarding/tasks/{id}/actions") public Task action(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Action body){return service.action(tenantId,id,body);}
    @GetMapping("/me/onboarding") public Page<Instance> ownList(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(tenantId,true,page,size,null,null,null);}
    @GetMapping("/me/onboarding/{id}") public Detail ownDetail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id,true);}
    @GetMapping("/me/onboarding-tasks") public List<Task> assigned(@PathVariable UUID tenantId){return service.assignedTasks(tenantId);}
}

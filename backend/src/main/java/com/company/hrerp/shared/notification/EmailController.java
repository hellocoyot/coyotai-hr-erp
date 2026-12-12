package com.company.hrerp.shared.notification;

import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class EmailController {
    private final EmailService service;
    public EmailController(EmailService service){this.service=service;}
    @GetMapping("/notifications/email-templates") public List<Map<String,Object>> templates(@PathVariable UUID tenantId){return service.templates(tenantId);}
    @PostMapping("/notifications/email-templates") public Map<String,Object> publish(@PathVariable UUID tenantId,@Valid @RequestBody EmailService.TemplateInput in){return service.publish(tenantId,in);}
    @GetMapping("/recruitment/candidates/{id}/communications") public Page<Map<String,Object>> list(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.list(tenantId,id,page,size);}
    @PostMapping("/recruitment/candidates/{id}/communications") public Map<String,Object> queue(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody EmailService.Queue in){return service.queue(tenantId,id,in);}
    @PostMapping("/notifications/emails/{id}/dispatch") public Map<String,Object> dispatch(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody EmailService.Command in){return service.dispatch(tenantId,id,in);}
    @PostMapping("/notifications/emails/{id}/cancel-or-recover") public Map<String,Object> recover(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody EmailService.Command in){return service.cancelOrRecover(tenantId,id,in);}
    @GetMapping("/notifications/emails/{id}/history") public List<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,id);}
}

package com.company.hrerp.recruitment;
import com.company.hrerp.recruitment.InterviewDtos.*;
import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/recruitment/interviews")
public class InterviewController {
    private final InterviewService service;
    public InterviewController(InterviewService service){this.service=service;}
    @PostMapping("/{id}/invitation") public Map<String,Object> invitation(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Invitation in){return service.invitation(tenantId,id,in);}
    @GetMapping public Page<Interview> list(@PathVariable UUID tenantId,@RequestParam(required=false) UUID applicationId,@RequestParam(defaultValue="false") boolean mine,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.list(tenantId,applicationId,mine,page,size);}
    @PostMapping public Interview schedule(@PathVariable UUID tenantId,@Valid @RequestBody Schedule in){return service.schedule(tenantId,in);}
    @GetMapping("/{id}") public Map<String,Object> detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id);}
    @PostMapping("/{id}/reschedule") public Interview reschedule(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Reschedule in){return service.reschedule(tenantId,id,in);}
    @PostMapping("/{id}/actions") public Interview action(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Action in){return service.action(tenantId,id,in);}
    @PostMapping("/{id}/evaluations") public Map<String,Object> evaluate(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Evaluation in){return service.evaluate(tenantId,id,in);}
    @GetMapping("/{id}/history") public Page<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.history(tenantId,id,page,size);}
}

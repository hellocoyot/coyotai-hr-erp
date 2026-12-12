package com.company.hrerp.recruitment;
import com.company.hrerp.recruitment.AssessmentDtos.*;
import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/recruitment/assessments")
public class AssessmentController {
    private final AssessmentService service;
    public AssessmentController(AssessmentService service){this.service=service;}
    @GetMapping public Page<Assessment> list(@PathVariable UUID tenantId,@RequestParam(required=false) UUID applicationId,@RequestParam(defaultValue="false") boolean mine,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.list(tenantId,applicationId,mine,page,size);}
    @PostMapping public Assessment assign(@PathVariable UUID tenantId,@Valid @RequestBody Assignment in){return service.assign(tenantId,in);}
    @GetMapping("/{id}") public Map<String,Object> detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id);}
    @PostMapping("/{id}/reschedule") public Assessment reschedule(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Reschedule in){return service.reschedule(tenantId,id,in);}
    @PostMapping("/{id}/cancel") public Assessment cancel(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.cancel(tenantId,id,in);}
    @PostMapping("/{id}/results") public Map<String,Object> result(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Result in){return service.evaluate(tenantId,id,in);}
    @GetMapping("/{id}/history") public Page<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.history(tenantId,id,page,size);}
}

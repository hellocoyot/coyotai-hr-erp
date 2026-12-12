package com.company.hrerp.recruitment;

import com.company.hrerp.recruitment.RecruitmentDtos.*;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/recruitment")
public class RecruitmentController {
    private final RecruitmentService service;
    public RecruitmentController(RecruitmentService service){this.service=service;}
    @GetMapping("/manpower-requests/{id}/history-page") public Page<Map<String,Object>> requestHistoryPage(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.historyPage(tenantId,"REQUISITION",id,page,size);}
    @GetMapping("/job-openings/{id}/history-page") public Page<Map<String,Object>> jobHistoryPage(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.historyPage(tenantId,"JOB",id,page,size);}
    @PostMapping("/definitions/versions/{id}/availability") public Definition availability(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Availability in){return service.availability(tenantId,id,in);}
    @PostMapping("/manpower-requests/{id}/status") public Requisition requestStatus(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RequestStatus in){return service.requestStatus(tenantId,id,in);}
    @PostMapping("/manpower-requests/{id}/capacity") public Requisition requestCapacity(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Capacity in){return service.requestCapacity(tenantId,id,in);}
    @GetMapping("/manpower-requests/{id}/capacity") public Map<String,Object> requestCapacity(@PathVariable UUID tenantId,@PathVariable UUID id){return service.requestCapacitySummary(tenantId,id);}
    @PostMapping("/job-openings/{id}/capacity") public Job jobCapacity(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Capacity in){return service.jobCapacity(tenantId,id,in);}
    @PatchMapping("/job-openings/{id}") public Job editJob(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody JobEdit in){return service.editJob(tenantId,id,in);}
    @GetMapping("/definitions") public List<Definition> definitions(@PathVariable UUID tenantId){return service.definitions(tenantId);}
    @PostMapping("/definitions") public Definition publish(@PathVariable UUID tenantId,@Valid @RequestBody DefinitionInput in){return service.publish(tenantId,null,in);}
    @PostMapping("/definitions/{id}/versions") public Definition revise(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody DefinitionInput in){return service.publish(tenantId,id,in);}
    @GetMapping("/manpower-requests") public Page<Requisition> requisitions(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.requisitions(tenantId,page,size);}
    @PostMapping("/manpower-requests") public Requisition create(@PathVariable UUID tenantId,@Valid @RequestBody RequisitionInput in){return service.saveRequest(tenantId,null,in);}
    @PatchMapping("/manpower-requests/{id}") public Requisition edit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RequisitionInput in){return service.saveRequest(tenantId,id,in);}
    @PostMapping("/manpower-requests/{id}/submit") public Requisition submit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command in){return service.submit(tenantId,id,in);}
    @GetMapping("/manpower-requests/{id}/history") public List<Map<String,Object>> requestHistory(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,"REQUISITION",id);}
    @GetMapping("/job-openings") public Page<Job> jobs(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.jobs(tenantId,page,size);}
    @PostMapping("/job-openings") public Job createJob(@PathVariable UUID tenantId,@Valid @RequestBody JobInput in){return service.createJob(tenantId,in);}
    @PostMapping("/job-openings/{id}/status") public Job status(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody StatusCommand in){return service.jobStatus(tenantId,id,in);}
    @GetMapping("/job-openings/{id}/history") public List<Map<String,Object>> jobHistory(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,"JOB",id);}
}

package com.company.hrerp.recruitment;

import com.company.hrerp.recruitment.CandidateDtos.*;
import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/recruitment")
public class CandidateController {
    private final CandidateService service;
    public CandidateController(CandidateService service){this.service=service;}
    @GetMapping("/candidates/{id}/history-page") public Page<Map<String,Object>> historyPage(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(required=false) UUID applicationId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.historyPage(tenantId,id,applicationId,page,size);}
    @GetMapping("/candidates/{id}/merge-review") public Map<String,Object> mergeReview(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam UUID secondaryId){return service.mergeReview(tenantId,id,secondaryId);}
    @PostMapping("/candidates/{id}/merge") public Candidate merge(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Merge in){return service.merge(tenantId,id,in);}
    @PostMapping("/candidates/{id}/notes") @ResponseStatus(HttpStatus.NO_CONTENT) public void note(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Note in){service.note(tenantId,id,in);}
    @GetMapping("/candidates/{id}/documents") public List<Map<String,Object>> documents(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(required=false) UUID applicationId){return service.documents(tenantId,id,applicationId);}
    @PostMapping("/candidates/{id}/documents") public Map<String,Object> upload(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Upload in){return service.upload(tenantId,id,in);}
    @GetMapping(value="/candidates/{id}/documents/{versionId}/download",produces="application/pdf") public ResponseEntity<byte[]> download(@PathVariable UUID tenantId,@PathVariable UUID id,@PathVariable UUID versionId){var file=service.download(tenantId,id,versionId);return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.filename()).build().toString()).body(file.bytes());}
    @PostMapping("/applications/{id}/documents") @ResponseStatus(HttpStatus.NO_CONTENT) public void attach(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody DocumentLink in){service.attachDocument(tenantId,id,in);}
    @PostMapping("/applications/{id}/withdraw") public Application withdraw(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody com.company.hrerp.recruitment.RecruitmentDtos.Command in){return service.withdraw(tenantId,id,in);}
    @GetMapping("/candidates") public Page<Candidate> list(@PathVariable UUID tenantId,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.list(tenantId,search,page,size);}
    @GetMapping("/candidates/{id}") public Candidate get(@PathVariable UUID tenantId,@PathVariable UUID id){return service.get(tenantId,id);}
    @PostMapping("/candidates") public Candidate create(@PathVariable UUID tenantId,@Valid @RequestBody Input in){return service.save(tenantId,null,in);}
    @PatchMapping("/candidates/{id}") public Candidate edit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Input in){return service.save(tenantId,id,in);}
    @GetMapping("/candidates/{id}/history") public List<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam(required=false) UUID applicationId){return service.history(tenantId,id,applicationId);}
    @GetMapping("/applications") public Page<Application> applications(@PathVariable UUID tenantId,@RequestParam(required=false) UUID jobId,@RequestParam(required=false) UUID candidateId,@RequestParam(required=false) String stage,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size){return service.applications(tenantId,jobId,candidateId,stage,page,size);}
    @PostMapping("/applications") public Application apply(@PathVariable UUID tenantId,@Valid @RequestBody ApplicationInput in){return service.apply(tenantId,in);}
    @GetMapping("/applications/{id}") public Map<String,Object> detail(@PathVariable UUID tenantId,@PathVariable UUID id){return service.detail(tenantId,id);}
    @PostMapping("/applications/{id}/stage-transition") public Application move(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Move in){return service.move(tenantId,id,in);}
    @GetMapping("/dashboard") public Map<String,Object> dashboard(@PathVariable UUID tenantId){return service.dashboard(tenantId);}
}

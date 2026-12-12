package com.company.hrerp.recruitment;
import com.company.hrerp.recruitment.OfferDtos.*;
import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/job-offers")
public class OfferController {
    private final OfferService service;
    public OfferController(OfferService service){this.service=service;}
    @ExceptionHandler(IllegalArgumentException.class) public ProblemDetail invalid(IllegalArgumentException ex){return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,ex.getMessage());}
    @GetMapping public Page<Offer> list(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size,@RequestParam(required=false) String status,@RequestParam(required=false) String search,@RequestParam(required=false) UUID jobId,@RequestParam(required=false) UUID branchId,@RequestParam(required=false) UUID legalEntityId,@RequestParam(required=false) LocalDate fromDate,@RequestParam(required=false) LocalDate toDate,@RequestParam(required=false) String approvalStatus){return service.list(tenantId,page,size,status,search,jobId,branchId,legalEntityId,fromDate,toDate,approvalStatus);}
    @GetMapping("/options/{id}") public Map<String,Object> options(@PathVariable UUID tenantId,@PathVariable UUID id){return service.options(tenantId,id);}
    @PostMapping public Offer create(@PathVariable UUID tenantId,@Valid @RequestBody Input in){return service.save(tenantId,null,in,false);}
    @PostMapping("/draft-preview") public ResponseEntity<Map<String,Object>> draftPreview(@PathVariable UUID tenantId,@Valid @RequestBody Input in){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.draftPreview(tenantId,in));}
    @GetMapping("/{id}") public Offer get(@PathVariable UUID tenantId,@PathVariable UUID id){return service.get(tenantId,id);}
    @PatchMapping("/{id}") public Offer edit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Input in){return service.save(tenantId,id,in,false);}
    @PostMapping("/{id}/revisions") public Offer revise(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Input in){return service.save(tenantId,id,in,true);}
    @GetMapping("/{id}/versions") public List<Offer> versions(@PathVariable UUID tenantId,@PathVariable UUID id){return service.versions(tenantId,id);}
    @GetMapping("/{id}/history") public List<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,id);}
    @GetMapping("/{id}/evidence") public Map<String,Object> evidence(@PathVariable UUID tenantId,@PathVariable UUID id){return service.evidence(tenantId,id);}
    @PostMapping("/{id}/submit") public Offer submit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.submit(tenantId,id,in);}
    @PostMapping("/{id}/generate-letter") public Offer generate(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.generate(tenantId,id,in);}
    @PostMapping("/{id}/release") public Offer release(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Release in){return service.release(tenantId,id,in);}
    @PostMapping("/{id}/responses") public Offer respond(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Response in){return service.respond(tenantId,id,in);}
    @PostMapping("/{id}/withdraw") public Offer withdraw(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.terminate(tenantId,id,in,false);}
    @PostMapping("/{id}/expire") public Offer expire(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody RecruitmentDtos.Command in){return service.terminate(tenantId,id,in,true);}
    @PostMapping(value="/{id}/preview",produces="application/pdf") public ResponseEntity<byte[]> preview(@PathVariable UUID tenantId,@PathVariable UUID id){return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").body(service.preview(tenantId,id));}
    @GetMapping(value="/{id}/versions/{versionId}/document",produces="application/pdf") public ResponseEntity<byte[]> document(@PathVariable UUID tenantId,@PathVariable UUID id,@PathVariable UUID versionId){var file=service.document(tenantId,id,versionId);return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.filename()).build().toString()).body(file.bytes());}
}


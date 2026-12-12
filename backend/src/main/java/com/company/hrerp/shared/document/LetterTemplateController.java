package com.company.hrerp.shared.document;
import com.company.hrerp.shared.document.LetterDtos.*;
import com.company.hrerp.recruitment.RecruitmentDtos.Page;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}/hr-letter-templates")
public class LetterTemplateController {
    private final LetterTemplateService service;
    public LetterTemplateController(LetterTemplateService service){this.service=service;}
    @ExceptionHandler(IllegalArgumentException.class) public ProblemDetail invalid(IllegalArgumentException ex){return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,ex.getMessage());}
    @GetMapping public Page<Template> list(@PathVariable UUID tenantId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="25") int size,@RequestParam(required=false) String type){return service.list(tenantId,page,size,type);}
    @GetMapping("/variables") public List<String> variables(@PathVariable UUID tenantId){return service.variables(tenantId);}
    @PostMapping public Template create(@PathVariable UUID tenantId,@Valid @RequestBody Input body){return service.create(tenantId,null,body);}
    @PostMapping("/{id}/versions") public Template revise(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Input body){return service.create(tenantId,id,body);}
    @GetMapping("/{id}/versions") public List<Template> versions(@PathVariable UUID tenantId,@PathVariable UUID id){return service.versions(tenantId,id);}
    @GetMapping("/{id}/history") public List<Map<String,Object>> history(@PathVariable UUID tenantId,@PathVariable UUID id){return service.history(tenantId,id);}
    @PatchMapping("/versions/{id}") public Template edit(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Input body){return service.edit(tenantId,id,body);}
    @PostMapping("/versions/{id}/publish") public Template publish(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command body){return service.action(tenantId,id,body,true);}
    @PostMapping("/versions/{id}/archive") public Template archive(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Command body){return service.action(tenantId,id,body,false);}
    @PostMapping(value="/versions/{id}/preview",produces="application/pdf") public ResponseEntity<byte[]> preview(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Preview body){return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").header(HttpHeaders.CONTENT_DISPOSITION,"inline; filename=hr-letter-preview.pdf").body(service.preview(tenantId,id,body));}
}

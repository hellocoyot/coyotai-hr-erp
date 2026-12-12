package com.company.hrerp.payroll;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class PayslipController {
    public record Release(@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    private final PayslipService service;
    public PayslipController(PayslipService service){this.service=service;}
    @GetMapping("/payroll/payslips") public List<Map<String,Object>> list(@PathVariable UUID tenantId){return service.list(tenantId,false);}
    @GetMapping("/me/payslips") public List<Map<String,Object>> own(@PathVariable UUID tenantId){return service.list(tenantId,true);}
    @PostMapping("/payroll/runs/{id}/generate-payslips") public List<Map<String,Object>> generate(@PathVariable UUID tenantId,@PathVariable UUID id){return service.generate(tenantId,id);}
    @PostMapping("/payroll/payslips/{id}/release") @ResponseStatus(HttpStatus.NO_CONTENT) public void release(@PathVariable UUID tenantId,@PathVariable UUID id,@Valid @RequestBody Release in){service.release(tenantId,id,in.reason());}
    @GetMapping(value="/payroll/payslips/{id}/download",produces="application/pdf") public ResponseEntity<byte[]> download(@PathVariable UUID tenantId,@PathVariable UUID id){return response(tenantId,id,false);}
    @GetMapping(value="/me/payslips/{id}/download",produces="application/pdf") public ResponseEntity<byte[]> ownDownload(@PathVariable UUID tenantId,@PathVariable UUID id){return response(tenantId,id,true);}
    private ResponseEntity<byte[]> response(UUID tenant,UUID id,boolean own){var file=service.download(tenant,id,own);return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.filename()).build().toString()).body(file.bytes());}
}

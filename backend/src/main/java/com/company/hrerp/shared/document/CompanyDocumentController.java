package com.company.hrerp.shared.document;

import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tenant/{tenantId}")
public class CompanyDocumentController {
    private final CompanyDocumentService service;
    public CompanyDocumentController(CompanyDocumentService service) { this.service = service; }

    @GetMapping("/documents") public CompanyDocumentService.Listing list(@PathVariable UUID tenantId) {
        return service.list(tenantId);
    }
    @PostMapping("/documents") @ResponseStatus(HttpStatus.CREATED) public CompanyDocumentService.Item upload(
            @PathVariable UUID tenantId, @Valid @RequestBody CompanyDocumentService.Upload input) {
        return service.upload(tenantId, input);
    }
    @PutMapping("/documents/{id}") public CompanyDocumentService.Item update(@PathVariable UUID tenantId,
            @PathVariable UUID id, @Valid @RequestBody CompanyDocumentService.Change input) {
        return service.update(tenantId, id, input);
    }
    @GetMapping("/documents/{id}/file") public ResponseEntity<byte[]> download(@PathVariable UUID tenantId, @PathVariable UUID id) {
        return attachment(service.download(tenantId, id));
    }
    @GetMapping("/self-service/documents") public CompanyDocumentService.Listing shared(@PathVariable UUID tenantId) {
        return service.shared(tenantId);
    }
    @GetMapping("/self-service/documents/{id}/file") public ResponseEntity<byte[]> downloadShared(@PathVariable UUID tenantId,
            @PathVariable UUID id) {
        return attachment(service.downloadShared(tenantId, id));
    }
    // Always a download, never shown inside the application, and never guessed to be something else.
    private ResponseEntity<byte[]> attachment(CompanyDocumentService.File file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(file.bytes());
    }
}

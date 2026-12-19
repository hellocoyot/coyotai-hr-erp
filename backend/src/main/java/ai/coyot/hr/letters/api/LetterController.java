package ai.coyot.hr.letters.api;

import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.letters.application.LetterException;
import ai.coyot.hr.letters.application.LetterKind;
import ai.coyot.hr.letters.application.LetterService;
import ai.coyot.hr.letters.application.LetterSigningService;
import ai.coyot.hr.letters.application.LetterTemplateService;
import ai.coyot.hr.organization.application.LegalEntityService;
import ai.coyot.hr.organization.application.Paged;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Letter templates, signing details, and making and listing letters. Permissions are checked in the services. */
@RestController
@RequestMapping("/api/v1")
class LetterController {

    record LetterTemplateRequest(
            @NotNull Long version,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 20000) String body) {
    }

    record LetterWordingRequest(@NotBlank @Size(max = 20000) String body) {
    }

    record LetterSigningRequest(Long version, @Size(max = 120) String signerName, @Size(max = 120) String signerTitle) {
    }

    record MakeLetterRequest(@NotNull LetterKind kind, Map<String, String> extras, Boolean email) {
    }

    record LetterPreviewRequest(@NotNull LetterKind kind, Map<String, String> extras) {
    }

    record BulkLettersRequest(@NotNull LetterKind kind, @NotNull List<UUID> employeeIds, Map<String, String> extras,
            Boolean email) {
    }

    private static final java.util.Set<String> CONFLICTS = java.util.Set.of("record.changed");

    private final LetterTemplateService templates;
    private final LetterSigningService signing;
    private final LetterService letters;
    private final LegalEntityService legalEntities;

    LetterController(LetterTemplateService templates, LetterSigningService signing, LetterService letters,
            LegalEntityService legalEntities) {
        this.templates = templates;
        this.signing = signing;
        this.letters = letters;
        this.legalEntities = legalEntities;
    }

    // ----- templates -----

    @GetMapping("/letter-templates")
    List<LetterTemplateService.View> templates() {
        return templates.list();
    }

    @PutMapping("/letter-templates/{kind}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveTemplate(@PathVariable LetterKind kind, @Valid @RequestBody LetterTemplateRequest body) {
        templates.save(kind, body.version(), body.name(), body.body());
    }

    @PostMapping("/letter-templates/{kind}/preview")
    ResponseEntity<byte[]> previewWording(@PathVariable LetterKind kind, @Valid @RequestBody LetterWordingRequest body) {
        return pdf(letters.previewWording(kind, body.body()), "preview.pdf");
    }

    // ----- signing -----

    @GetMapping("/letter-signing")
    List<LetterSigningService.View> signing() {
        var ids = legalEntities.list(0, 200).items().stream().map(LegalEntityService.View::id).toList();
        return signing.list(ids);
    }

    @PutMapping("/letter-signing/{legalEntityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveSigning(@PathVariable UUID legalEntityId, @Valid @RequestBody LetterSigningRequest body) {
        signing.save(legalEntityId, body.version(), body.signerName(), body.signerTitle());
    }

    @PostMapping(value = "/letter-signing/{legalEntityId}/{picture}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void savePicture(@PathVariable UUID legalEntityId, @PathVariable String picture,
            @RequestParam("file") MultipartFile file) throws IOException {
        signing.savePicture(legalEntityId, which(picture), file.getOriginalFilename(), file.getBytes());
    }

    @DeleteMapping("/letter-signing/{legalEntityId}/{picture}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removePicture(@PathVariable UUID legalEntityId, @PathVariable String picture) {
        signing.removePicture(legalEntityId, which(picture));
    }

    @GetMapping("/letter-signing/{legalEntityId}/{picture}")
    ResponseEntity<byte[]> picture(@PathVariable UUID legalEntityId, @PathVariable String picture) {
        var file = signing.picture(legalEntityId, which(picture)).orElse(null);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    // ----- letters -----

    @GetMapping("/employees/{id}/letters")
    Paged<LetterService.View> ofEmployee(@PathVariable UUID id) {
        return letters.list(null, id, 0, 100);
    }

    @PostMapping("/employees/{id}/letters")
    LetterService.Made make(@PathVariable UUID id, @Valid @RequestBody MakeLetterRequest body) {
        return letters.generate(id, body.kind(), body.extras(), Boolean.TRUE.equals(body.email()));
    }

    @PostMapping("/employees/{id}/letters/preview")
    ResponseEntity<byte[]> preview(@PathVariable UUID id, @Valid @RequestBody LetterPreviewRequest body) {
        return pdf(letters.preview(id, body.kind(), body.extras()), "preview.pdf");
    }

    @PostMapping("/letters/bulk")
    List<LetterService.BulkResult> bulk(@Valid @RequestBody BulkLettersRequest body) {
        return letters.bulk(body.kind(), body.employeeIds(), body.extras(), Boolean.TRUE.equals(body.email()));
    }

    @GetMapping("/letters")
    Paged<LetterService.View> list(@RequestParam(required = false) LetterKind kind,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return letters.list(kind, null, Math.max(0, page), Math.min(100, Math.max(1, size)));
    }

    @GetMapping("/letters/{id}/file")
    ResponseEntity<byte[]> download(@PathVariable UUID id) {
        var file = letters.download(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    private static LetterSigningService.Picture which(String name) {
        try {
            return LetterSigningService.Picture.valueOf(name.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static ResponseEntity<byte[]> pdf(byte[] bytes, String name) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(name).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(bytes);
    }

    @ExceptionHandler
    ProblemDetail handle(LetterException error) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(error.code()) ? HttpStatus.CONFLICT
                : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        if (error.field() != null) {
            problem.setProperty("field", error.field());
        }
        return problem;
    }

    @ExceptionHandler
    ProblemDetail handle(EmployeeException error) {
        var problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

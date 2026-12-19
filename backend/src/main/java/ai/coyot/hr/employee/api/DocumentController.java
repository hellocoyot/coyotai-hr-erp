package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.DocumentService;
import ai.coyot.hr.employee.application.DocumentTypeService;
import ai.coyot.hr.employee.application.EmployeeException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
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

/** Employee documents and the company's document types. Permissions are checked in the services. */
@RestController
@RequestMapping("/api/v1")
class DocumentController {

    record TypeRequest(
            @NotBlank @Size(max = 100) String name,
            Boolean hasExpiry,
            Boolean confidential,
            @Min(0) @Max(100000) Integer sortOrder,
            List<UUID> mandatoryFor,
            Long version) {
    }

    record SwitchRequest(boolean active) {
    }

    record RejectRequest(@NotBlank @Size(max = 300) String reason) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private static final Set<String> CONFLICTS = Set.of("record.changed", "documenttype.name-taken");

    private final DocumentService documents;
    private final DocumentTypeService types;

    DocumentController(DocumentService documents, DocumentTypeService types) {
        this.documents = documents;
        this.types = types;
    }

    // ----- document types -----

    @GetMapping("/document-types")
    List<DocumentTypeService.View> types() {
        return types.list();
    }

    @PostMapping("/document-types")
    @ResponseStatus(HttpStatus.CREATED)
    Saved createType(@Valid @RequestBody TypeRequest body) {
        return new Saved(types.save(null, null, details(body)));
    }

    @PutMapping("/document-types/{id}")
    Saved changeType(@PathVariable UUID id, @Valid @RequestBody TypeRequest body) {
        if (body.version() == null) {
            throw new EmployeeException("record.changed");
        }
        return new Saved(types.save(id, body.version(), details(body)));
    }

    @PutMapping("/document-types/{id}/active")
    void setTypeActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        types.setActive(id, body.active());
    }

    private static DocumentTypeService.Details details(TypeRequest body) {
        return new DocumentTypeService.Details(body.name(), Boolean.TRUE.equals(body.hasExpiry()),
                Boolean.TRUE.equals(body.confidential()), body.sortOrder() == null ? 0 : body.sortOrder(),
                body.mandatoryFor());
    }

    // ----- a person's documents -----

    @GetMapping("/employees/{id}/documents")
    DocumentService.Overview list(@PathVariable UUID id) {
        return documents.list(id);
    }

    @PostMapping(value = "/employees/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Saved add(@PathVariable UUID id, @RequestParam UUID typeId, @RequestParam(required = false) String title,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
            @RequestParam(required = false) String remark, @RequestParam("file") MultipartFile file) throws IOException {
        return new Saved(documents.add(id, new DocumentService.Fields(typeId, title, issueDate, expiryDate, remark),
                file.getOriginalFilename(), file.getBytes()));
    }

    @PutMapping("/employees/{id}/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable UUID id, @PathVariable UUID documentId, @RequestParam long version,
            @RequestParam(required = false) String title, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate, @RequestParam(required = false) String remark) {
        documents.update(id, documentId, version, new DocumentService.Fields(null, title, issueDate, expiryDate, remark));
    }

    @PostMapping(value = "/employees/{id}/documents/{documentId}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void replace(@PathVariable UUID id, @PathVariable UUID documentId, @RequestParam long version,
            @RequestParam(required = false) String title, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate, @RequestParam(required = false) String remark,
            @RequestParam("file") MultipartFile file) throws IOException {
        documents.replace(id, documentId, version, new DocumentService.Fields(null, title, issueDate, expiryDate, remark),
                file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/employees/{id}/documents/{documentId}/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@PathVariable UUID id, @PathVariable UUID documentId) {
        documents.verify(id, documentId);
    }

    @PostMapping("/employees/{id}/documents/{documentId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@PathVariable UUID id, @PathVariable UUID documentId, @Valid @RequestBody RejectRequest body) {
        documents.reject(id, documentId, body.reason());
    }

    @PostMapping("/employees/{id}/documents/{documentId}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@PathVariable UUID id, @PathVariable UUID documentId) {
        documents.withdraw(id, documentId);
    }

    @GetMapping("/employees/{id}/documents/{documentId}/file")
    ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID documentId,
            @RequestParam(required = false) UUID older) {
        var file = documents.download(id, documentId, older);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }

    @ExceptionHandler
    ProblemDetail handle(EmployeeException error) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(error.code()) ? HttpStatus.CONFLICT
                : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

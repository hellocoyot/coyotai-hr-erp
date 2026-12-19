package ai.coyot.hr.selfservice.api;

import ai.coyot.hr.employee.application.DocumentService;
import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.application.EmployeeService;
import ai.coyot.hr.employee.application.EmployeeService.SelfField;
import ai.coyot.hr.letters.application.LetterService;
import ai.coyot.hr.organization.application.Paged;
import ai.coyot.hr.selfservice.application.MySummaryService;
import ai.coyot.hr.selfservice.application.ProfileChangeService;
import ai.coyot.hr.selfservice.application.SelfServiceException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Employee self-service: everything here is about the signed-in person's own record. No id of a person is ever
 * taken from the request, so nobody can reach another person's data through these paths.
 */
@RestController
@RequestMapping("/api/v1/me")
class SelfServiceController {

    record ChangeRequest(@NotNull @Size(min = 1, max = 20) Map<SelfField, @Size(max = 500) String> changes) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private static final Set<String> CONFLICTS = Set.of("selfservice.change-open", "record.changed");

    private final MySummaryService summary;
    private final ProfileChangeService changes;
    private final EmployeeService employees;
    private final DocumentService documents;
    private final LetterService letters;

    SelfServiceController(MySummaryService summary, ProfileChangeService changes, EmployeeService employees,
            DocumentService documents, LetterService letters) {
        this.summary = summary;
        this.changes = changes;
        this.employees = employees;
        this.documents = documents;
        this.letters = letters;
    }

    @GetMapping("/summary")
    MySummaryService.Summary summary() {
        return summary.get();
    }

    // ----- my details -----

    @GetMapping("/change-options")
    ProfileChangeService.Options changeOptions() {
        return changes.options();
    }

    @PostMapping("/changes")
    @ResponseStatus(HttpStatus.CREATED)
    Saved requestChange(@Valid @RequestBody ChangeRequest body) {
        return new Saved(changes.request(body.changes()));
    }

    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void uploadPhoto(@RequestParam("file") MultipartFile file) throws IOException {
        employees.saveOwnPhoto(file.getOriginalFilename(), file.getBytes());
    }

    @DeleteMapping("/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removePhoto() {
        employees.removeOwnPhoto();
    }

    // ----- my letters -----

    @GetMapping("/letters")
    Paged<LetterService.View> myLetters(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return letters.mine(Math.max(0, page), Math.min(100, Math.max(1, size)));
    }

    @GetMapping("/letters/{id}/file")
    ResponseEntity<byte[]> letterFile(@PathVariable UUID id) {
        var file = letters.downloadMine(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    // ----- my documents -----

    @GetMapping("/documents")
    DocumentService.Overview myDocuments() {
        return documents.list(employees.me().id());
    }

    @GetMapping("/document-types")
    List<DocumentService.UploadType> uploadTypes() {
        return documents.uploadTypes();
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Saved upload(@RequestParam UUID typeId, @RequestParam(required = false) String title,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
            @RequestParam(required = false) String remark, @RequestParam("file") MultipartFile file)
            throws IOException {
        return new Saved(documents.addOwn(new DocumentService.Fields(typeId, title, issueDate, expiryDate, remark),
                file.getOriginalFilename(), file.getBytes()));
    }

    @PostMapping("/documents/{id}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@PathVariable UUID id) {
        documents.withdrawOwn(id);
    }

    @GetMapping("/documents/{id}/file")
    ResponseEntity<byte[]> documentFile(@PathVariable UUID id) {
        var file = documents.download(employees.me().id(), id, null);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    @ExceptionHandler
    ProblemDetail handle(SelfServiceException error) {
        return problem(error.code());
    }

    @ExceptionHandler
    ProblemDetail handle(EmployeeException error) {
        return problem(error.code());
    }

    private static ProblemDetail problem(String code) {
        var problem = ProblemDetail.forStatus(CONFLICTS.contains(code) ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", code);
        return problem;
    }
}

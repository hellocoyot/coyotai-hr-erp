package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.AnnouncementService;
import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.domain.Policy.Scope;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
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

/** Company announcements: HR posts them, every employee reads their part. Rules are in the service. */
@RestController
@RequestMapping("/api/v1/announcements")
class AnnouncementController {

    record SwitchRequest(boolean active) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private static final Set<String> CONFLICTS = Set.of("record.changed");

    private final AnnouncementService announcements;

    AnnouncementController(AnnouncementService announcements) {
        this.announcements = announcements;
    }

    @GetMapping
    List<AnnouncementService.View> list() {
        return announcements.list();
    }

    @GetMapping("/mine")
    List<AnnouncementService.Mine> mine() {
        return announcements.mine();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Saved add(@RequestParam String title, @RequestParam String body, @RequestParam @NotNull Scope scopeType,
            @RequestParam(required = false) UUID scopeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresOn,
            @RequestParam(defaultValue = "false") boolean alsoEmail,
            @RequestParam(value = "file", required = false) MultipartFile file) throws IOException {
        var hasFile = file != null && !file.isEmpty();
        return new Saved(announcements.add(new AnnouncementService.Fields(title, body, scopeType, scopeId, expiresOn),
                alsoEmail, hasFile ? file.getOriginalFilename() : null, hasFile ? file.getBytes() : null));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable UUID id, @RequestParam long version, @RequestParam String title,
            @RequestParam String body, @RequestParam @NotNull Scope scopeType,
            @RequestParam(required = false) UUID scopeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiresOn) {
        announcements.update(id, version, new AnnouncementService.Fields(title, body, scopeType, scopeId, expiresOn));
    }

    @PutMapping("/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        announcements.setActive(id, body.active());
    }

    @GetMapping("/{id}/readers")
    AnnouncementService.Readers readers(@PathVariable UUID id) {
        return announcements.readers(id);
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@PathVariable UUID id) {
        announcements.markRead(id);
    }

    @GetMapping("/{id}/file")
    ResponseEntity<byte[]> download(@PathVariable UUID id) {
        var file = announcements.download(id);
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

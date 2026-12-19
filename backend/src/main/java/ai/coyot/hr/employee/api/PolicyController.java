package ai.coyot.hr.employee.api;

import ai.coyot.hr.employee.application.EmployeeException;
import ai.coyot.hr.employee.application.PolicyService;
import ai.coyot.hr.employee.domain.Policy.Scope;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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

/** The company policy library: HR sets it up, every employee reads their part. Rules are in the service. */
@RestController
@RequestMapping("/api/v1/policies")
class PolicyController {

    record SwitchRequest(boolean active) {
    }

    record Saved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private static final Set<String> CONFLICTS = Set.of("record.changed");

    private final PolicyService policies;

    PolicyController(PolicyService policies) {
        this.policies = policies;
    }

    @GetMapping
    List<PolicyService.View> list() {
        return policies.list();
    }

    @GetMapping("/mine")
    List<PolicyService.Mine> mine() {
        return policies.mine();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Saved add(@RequestParam String title, @RequestParam(required = false) String note,
            @RequestParam @NotNull Scope scopeType, @RequestParam(required = false) UUID scopeId,
            @RequestParam("file") MultipartFile file) throws IOException {
        return new Saved(policies.add(new PolicyService.Fields(title, note, scopeType, scopeId),
                file.getOriginalFilename(), file.getBytes()));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable UUID id, @RequestParam long version, @RequestParam String title,
            @RequestParam(required = false) String note, @RequestParam @NotNull Scope scopeType,
            @RequestParam(required = false) UUID scopeId) {
        policies.update(id, version, new PolicyService.Fields(title, note, scopeType, scopeId));
    }

    @PostMapping(value = "/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void replace(@PathVariable UUID id, @RequestParam long version, @RequestParam("file") MultipartFile file)
            throws IOException {
        policies.replace(id, version, file.getOriginalFilename(), file.getBytes());
    }

    @PutMapping("/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setActive(@PathVariable UUID id, @RequestBody SwitchRequest body) {
        policies.setActive(id, body.active());
    }

    @GetMapping("/{id}/file")
    ResponseEntity<byte[]> download(@PathVariable UUID id, @RequestParam(required = false) UUID older) {
        var file = policies.download(id, older);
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

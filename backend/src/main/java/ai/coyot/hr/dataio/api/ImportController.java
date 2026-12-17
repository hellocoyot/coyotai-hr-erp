package ai.coyot.hr.dataio.api;

import ai.coyot.hr.dataio.ImportException;
import ai.coyot.hr.dataio.Imports;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Excel import: what can be imported, the template, checking a file, applying it. */
@RestController
@RequestMapping("/api/v1/imports")
class ImportController {

    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final Imports imports;

    ImportController(Imports imports) {
        this.imports = imports;
    }

    @GetMapping
    List<Imports.KindView> kinds() {
        return imports.kinds();
    }

    @GetMapping("/{kind}/template")
    ResponseEntity<byte[]> template(@PathVariable String kind) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(XLSX))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(kind + "-template.xlsx").build().toString())
                .header("X-Content-Type-Options", "nosniff").body(imports.template(kind));
    }

    @PostMapping(value = "/{kind}/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Imports.BatchView check(@PathVariable String kind, @RequestParam("file") MultipartFile file) throws IOException {
        return imports.check(kind, file.getOriginalFilename(), file.getBytes());
    }

    @PostMapping("/batches/{id}/apply")
    Imports.BatchView apply(@PathVariable UUID id) {
        return imports.apply(id);
    }

    @ExceptionHandler
    ProblemDetail handle(ImportException error) {
        var status = switch (error.code()) {
            case "import.missing", "import.unknown" -> HttpStatus.NOT_FOUND;
            case "import.already-applied", "import.changed" -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        var problem = ProblemDetail.forStatus(status);
        problem.setProperty("code", error.code());
        if (error.detail() != null) {
            problem.setProperty("columns", error.detail());
        }
        return problem;
    }
}

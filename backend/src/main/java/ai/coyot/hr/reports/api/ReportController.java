package ai.coyot.hr.reports.api;

import ai.coyot.hr.reports.ReportException;
import ai.coyot.hr.reports.Reports;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

/**
 * Reports. Filters travel as {@code f.<name>=value} query parameters and columns as a comma-separated
 * {@code columns} list, so a report or its file can be opened with a plain link.
 */
@RestController
@RequestMapping("/api/v1/reports")
class ReportController {

    record SaveRequest(@NotBlank @Size(max = 100) String name, Map<String, String> filters, List<String> columns) {
    }

    record Created(UUID id) {
    }

    private final Reports reports;

    ReportController(Reports reports) {
        this.reports = reports;
    }

    @GetMapping
    List<Reports.Info> list() {
        return reports.list();
    }

    @GetMapping("/{code}")
    Reports.Info info(@PathVariable String code) {
        return reports.info(code);
    }

    @GetMapping("/{code}/run")
    Reports.Result run(@PathVariable String code, @RequestParam(required = false) String columns,
            @RequestParam(required = false) String sort, @RequestParam(defaultValue = "asc") String dir,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
            @RequestParam Map<String, String> all) {
        return reports.run(code, filters(all), columns(columns), sort, dir.equals("desc"), Math.max(0, page),
                Math.min(200, Math.max(1, size)));
    }

    @GetMapping("/{code}/export")
    ResponseEntity<byte[]> export(@PathVariable String code, @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) String columns, @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "asc") String dir, @RequestParam Map<String, String> all) {
        var file = reports.export(code, filters(all), columns(columns), sort, dir.equals("desc"), format);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.name()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    @GetMapping("/{code}/saved")
    List<Reports.Saved> saved(@PathVariable String code) {
        return reports.saved(code);
    }

    @PostMapping("/{code}/saved")
    @ResponseStatus(HttpStatus.CREATED)
    Created save(@PathVariable String code, @Valid @RequestBody SaveRequest body) {
        return new Created(reports.save(code, body.name(), body.filters(), body.columns()));
    }

    @DeleteMapping("/saved/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeSaved(@PathVariable UUID id) {
        reports.removeSaved(id);
    }

    private static Map<String, String> filters(Map<String, String> all) {
        var out = new LinkedHashMap<String, String>();
        all.forEach((key, value) -> {
            if (key.startsWith("f.")) {
                out.put(key.substring(2), value);
            }
        });
        return out;
    }

    private static List<String> columns(String text) {
        return text == null || text.isBlank() ? List.of() : List.of(text.split(","));
    }

    @ExceptionHandler
    ProblemDetail handle(ReportException error) {
        var problem = ProblemDetail.forStatus(error.code().equals("report.missing") ? HttpStatus.NOT_FOUND
                : error.code().equals("report.name-taken") ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST);
        problem.setProperty("code", error.code());
        return problem;
    }
}

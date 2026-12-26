package ai.coyot.hr.leave.api;

import ai.coyot.hr.leave.application.LeaveCalendar;
import ai.coyot.hr.leave.application.MyLeaveService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

/** Me → My leave: only ever the signed-in person's own leave. */
@RestController
@RequestMapping("/api/v1/me/leave")
class MyLeaveController {

    record LeaveAsked(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record LeaveCancelRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate to,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
    }

    /** {@code done}: cancelled at once; else the reporting manager decides. */
    record LeaveCancelled(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean done) {
    }

    private final MyLeaveService leave;

    private final LeaveCalendar calendar;

    MyLeaveController(MyLeaveService leave, LeaveCalendar calendar) {
        this.calendar = calendar;
        this.leave = leave;
    }

    @GetMapping("/kinds")
    List<MyLeaveService.Kind> kinds() {
        return leave.kinds();
    }

    @GetMapping("/kinds/{typeId}/lines")
    List<MyLeaveService.Line> lines(@PathVariable UUID typeId) {
        return leave.lines(typeId);
    }

    @GetMapping("/requests")
    List<MyLeaveService.View> requests() {
        return leave.requests();
    }

    @PostMapping("/preview")
    MyLeaveService.Preview preview(@RequestBody MyLeaveService.Ask body, @RequestParam(required = false) UUID changing) {
        return leave.preview(body, changing);
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    LeaveAsked ask(@RequestBody MyLeaveService.Ask body) {
        return new LeaveAsked(leave.ask(body));
    }

    @PutMapping("/requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@PathVariable UUID id, @RequestBody MyLeaveService.Ask body) {
        leave.change(id, body);
    }

    @PostMapping("/requests/{id}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@PathVariable UUID id) {
        leave.withdraw(id);
    }

    @PostMapping("/requests/{id}/cancel")
    LeaveCancelled cancel(@PathVariable UUID id, @RequestBody LeaveCancelRequest body) {
        return new LeaveCancelled(leave.cancel(id, body.from(), body.to(), body.reason()));
    }

    @PostMapping("/requests/{id}/cancellation/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdrawCancellation(@PathVariable UUID id) {
        leave.withdrawCancellation(id);
    }

    @PostMapping(value = "/requests/{id}/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void giveDocument(@PathVariable UUID id, @RequestParam("file") MultipartFile file) throws IOException {
        leave.giveDocument(id, file.getOriginalFilename(), file.getBytes());
    }

    @GetMapping("/requests/{id}/document")
    ResponseEntity<byte[]> document(@PathVariable UUID id) {
        var file = leave.document(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    /** Which colleagues of the own department and branch are away in a month. */
    @GetMapping("/away")
    LeaveCalendar.AwayMonth away(@RequestParam(required = false) LocalDate month) {
        return calendar.colleagues(month);
    }
}

package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.ExtraWork;
import ai.coyot.hr.attendance.application.ExtraWorkViews;
import ai.coyot.hr.attendance.application.NoShift;
import ai.coyot.hr.attendance.domain.ExtraShift;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Asking for extra work, answering, and confirming it for people without a sign-in; and who still needs a shift. */
@RestController
@RequestMapping("/api/v1")
class ExtraWorkController {

    /** {@code version}: only when changing a request. {@code id}: only when checking a change. */
    record ExtraWorkRequest(UUID id, Long version, @NotNull UUID employeeId, @NotNull ExtraShift.Kind kind, @NotNull LocalDate date,
            UUID shiftId, LocalTime startTime, LocalTime endTime, String reason) {

        ExtraWork.Ask ask() {
            return new ExtraWork.Ask(employeeId, kind, date, shiftId, startTime, endTime, reason);
        }
    }

    record ExtraWorkAnswer(boolean accept, ExtraShift.Benefit benefit, String note) {
    }

    record ExtraWorkCancel(String reason) {
    }

    record ExtraWorkDecision(boolean approve, String reason) {
    }

    @Schema(name = "ExtraWorkCreated")
    record Created(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final ExtraWork work;
    private final ExtraWorkViews views;
    private final NoShift noShift;

    ExtraWorkController(ExtraWork work, ExtraWorkViews views, NoShift noShift) {
        this.work = work;
        this.views = views;
        this.noShift = noShift;
    }

    @GetMapping("/attendance/extra-work")
    ExtraWorkViews.Page extraWork(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) ExtraShift.Kind kind, @RequestParam(required = false) ExtraWorkViews.Status status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return views.page(from, to, kind, status, page, size);
    }

    @GetMapping("/me/attendance/extra-work")
    List<ExtraWorkViews.View> myExtraWork() {
        return views.mine();
    }

    /** For the person themself and for whoever may see their attendance. */
    @GetMapping("/attendance/extra-work/{id}")
    ExtraWorkViews.Detail extraWorkDetail(@PathVariable UUID id) {
        return views.detail(id);
    }

    @GetMapping("/attendance/extra-work/day")
    ExtraWork.Day extraWorkDay(@RequestParam UUID employeeId, @RequestParam LocalDate date) {
        return work.day(employeeId, date);
    }

    @PostMapping("/attendance/extra-work/check")
    ExtraWork.Check checkExtraWork(@Valid @RequestBody ExtraWorkRequest body) {
        return work.check(body.ask(), body.id());
    }

    @PostMapping("/attendance/extra-work")
    @ResponseStatus(HttpStatus.CREATED)
    Created askForExtraWork(@Valid @RequestBody ExtraWorkRequest body) {
        return new Created(work.ask(body.ask()));
    }

    @PutMapping("/attendance/extra-work/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeExtraWork(@PathVariable UUID id, @Valid @RequestBody ExtraWorkRequest body) {
        work.change(id, body.version() == null ? -1 : body.version(), body.ask());
    }

    @PostMapping("/attendance/extra-work/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelExtraWork(@PathVariable UUID id, @RequestBody ExtraWorkCancel body) {
        work.cancel(id, body.reason());
    }

    @PostMapping("/attendance/extra-work/{id}/answer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void answerExtraWork(@PathVariable UUID id, @RequestBody ExtraWorkAnswer body) {
        work.answer(id, body.accept(), body.benefit(), body.note());
    }

    @PostMapping("/attendance/extra-work/{id}/decide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decideExtraWork(@PathVariable UUID id, @RequestBody ExtraWorkDecision body) {
        work.decide(id, body.approve(), body.reason());
    }

    @GetMapping("/attendance/no-shift")
    List<NoShift.Person> withoutShift() {
        return noShift.list();
    }
}

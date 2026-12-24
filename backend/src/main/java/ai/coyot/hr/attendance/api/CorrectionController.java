package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.AttendanceCorrections;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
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

/** My requests to correct or regularize a day. Approving them happens in the approvals inbox. */
@RestController
@RequestMapping("/api/v1/me/corrections")
class CorrectionController {

    record Created(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final AttendanceCorrections corrections;

    CorrectionController(AttendanceCorrections corrections) {
        this.corrections = corrections;
    }

    @GetMapping
    List<AttendanceCorrections.View> mine(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return corrections.mine(from, to);
    }

    @GetMapping("/day")
    AttendanceCorrections.Day day(@RequestParam LocalDate date) {
        return corrections.day(date);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Created ask(@RequestBody AttendanceCorrections.Ask body) {
        return new Created(corrections.ask(body));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@PathVariable UUID id, @RequestBody AttendanceCorrections.Ask body) {
        corrections.change(id, body);
    }

    @PostMapping("/{id}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@PathVariable UUID id) {
        corrections.withdraw(id);
    }
}

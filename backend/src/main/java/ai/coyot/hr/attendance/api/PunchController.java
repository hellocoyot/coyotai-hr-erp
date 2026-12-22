package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.PunchRuleService;
import ai.coyot.hr.attendance.application.PunchService;
import ai.coyot.hr.attendance.domain.Punch;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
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

/** Punching in and out, the HR list of punches, and the punching rules. The rules themselves are in the services. */
@RestController
@RequestMapping("/api/v1")
class PunchController {

    /** A punch from my phone or computer. The place is sent only when the branch needs it. */
    record MyPunchRequest(@NotNull Punch.Kind kind, Double latitude, Double longitude, Double accuracyMetres) {
    }

    record HrPunchRequest(@NotNull UUID employeeId, @NotNull Punch.Kind kind, @NotNull LocalDate date,
            @NotNull LocalTime time, @NotNull String reason) {
    }

    record CancelPunchRequest(@NotNull String reason) {
    }

    record PunchRuleRequest(boolean gpsRequired, boolean computerAllowed, String officeNetworks) {
    }

    record PunchExemptRequest(boolean exempt) {
    }

    record PunchSaved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final PunchService punches;
    private final PunchRuleService rules;

    PunchController(PunchService punches, PunchRuleService rules) {
        this.punches = punches;
        this.rules = rules;
    }

    private static PunchService.Device device(HttpServletRequest request) {
        return new PunchService.Device(request.getHeader("User-Agent"), request.getRemoteAddr());
    }

    // ----- me -----

    @GetMapping("/me/punches/today")
    PunchService.MyDay today(HttpServletRequest request) {
        return punches.today(device(request));
    }

    @PostMapping("/me/punches")
    @ResponseStatus(HttpStatus.CREATED)
    PunchService.Result punch(@RequestBody MyPunchRequest body, HttpServletRequest request) {
        return punches.punch(body.kind(), new PunchService.Place(body.latitude(), body.longitude(),
                body.accuracyMetres()), device(request));
    }

    @GetMapping("/me/punches")
    List<PunchService.View> mine(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return punches.mine(from, to);
    }

    // ----- HR -----

    @GetMapping("/punches")
    PunchService.Page list(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID employeeId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return punches.list(from, to, branchId, departmentId, employeeId, page, size);
    }

    @PostMapping("/punches")
    @ResponseStatus(HttpStatus.CREATED)
    PunchSaved add(@RequestBody HrPunchRequest body) {
        return new PunchSaved(punches.add(body.employeeId(), body.kind(), body.date(), body.time(), body.reason()));
    }

    @PostMapping("/punches/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable UUID id, @RequestBody CancelPunchRequest body) {
        punches.cancel(id, body.reason());
    }

    // ----- Setup → Punching rules -----

    @GetMapping("/punch-rules")
    List<PunchRuleService.View> rules() {
        return rules.list();
    }

    @PutMapping("/punch-rules/{locationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveRule(@PathVariable UUID locationId, @RequestBody PunchRuleRequest body) {
        rules.save(locationId, body.gpsRequired(), body.computerAllowed(), body.officeNetworks());
    }

    @GetMapping("/punch-exemptions")
    List<PunchRuleService.Exempt> exempt() {
        return rules.exempt();
    }

    @PutMapping("/punch-exemptions/{employeeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setExempt(@PathVariable UUID employeeId, @RequestBody PunchExemptRequest body) {
        rules.setExempt(employeeId, body.exempt());
    }
}

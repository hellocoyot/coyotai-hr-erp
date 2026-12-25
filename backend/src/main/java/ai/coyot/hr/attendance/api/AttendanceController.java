package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.AttendanceDays;
import ai.coyot.hr.attendance.application.AttendanceLocks;
import ai.coyot.hr.attendance.application.AttendanceRules;
import ai.coyot.hr.attendance.application.ExtraShiftService;
import ai.coyot.hr.attendance.application.SetupCheck;
import ai.coyot.hr.attendance.domain.ExtraShift;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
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

/** Calculated attendance: my month, the people list, calculating again, the attendance rules and the month locks. */
@RestController
@RequestMapping("/api/v1")
class AttendanceController {

    record RecalculateRequest(UUID employeeId, @NotNull LocalDate from, @NotNull LocalDate to) {
    }

    record Recalculated(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int changed) {
    }

    record RulesRequest(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            @NotNull BigDecimal overtimeRateWorking,
            int missingInAlertMinutes, int missingOutAlertMinutes, Long version, Integer correctionMonthlyLimit,
            Boolean dayOffNeedsApproval, LocalDate rulesFrom, Boolean extraShifts, ExtraShift.CountsAs extraShiftCounts,
            Boolean extraShiftLimited, Integer longDutyMinutes) {
    }

    record ExtraShiftRequest(@NotNull UUID employeeId, @NotNull LocalDate date, @NotNull UUID shiftId, String note) {
    }

    record ExtraShiftDecision(boolean approve, String reason) {
    }

    @Schema(name = "ExtraShiftCreated")
    record Created(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record AbsentRequest(@NotNull UUID employeeId, @NotNull LocalDate date, @NotNull String reason) {
    }

    record DayDecision(@NotNull UUID employeeId, @NotNull LocalDate date, boolean approve, String reason) {
    }

    record LockRequest(@NotNull UUID legalEntityId, @NotNull LocalDate month) {
    }

    record UnlockRequest(@NotNull UUID legalEntityId, @NotNull LocalDate month, @NotNull String reason) {
    }

    private final AttendanceDays days;
    private final AttendanceRules rules;
    private final AttendanceLocks locks;
    private final SetupCheck setup;
    private final ExtraShiftService extras;

    AttendanceController(AttendanceDays days, AttendanceRules rules, AttendanceLocks locks, SetupCheck setup,
            ExtraShiftService extras) {
        this.extras = extras;
        this.setup = setup;
        this.days = days;
        this.rules = rules;
        this.locks = locks;
    }

    @GetMapping("/me/attendance")
    List<AttendanceDays.View> mine(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return days.mine(from, to);
    }

    @GetMapping("/attendance/days")
    AttendanceDays.Page list(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID employeeId, @RequestParam(defaultValue = "false") boolean waiting,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return days.list(from, to, branchId, departmentId, employeeId, waiting, page, size);
    }

    @PostMapping("/attendance/days/absent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void absent(@RequestBody AbsentRequest body) {
        days.markAbsent(body.employeeId(), body.date(), body.reason());
    }

    @PostMapping("/attendance/days/overtime")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void overtime(@RequestBody DayDecision body) {
        days.decideOvertime(body.employeeId(), body.date(), body.approve(), body.reason());
    }

    @PostMapping("/attendance/days/day-off")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dayOff(@RequestBody DayDecision body) {
        days.decideDayOff(body.employeeId(), body.date(), body.approve(), body.reason());
    }

    @GetMapping("/attendance/extra-shifts")
    ExtraShiftService.Overview extraShifts() {
        return extras.overview();
    }

    @GetMapping("/me/attendance/extra-shifts")
    List<ExtraShiftService.View> myExtraShifts() {
        return extras.mine();
    }

    @PostMapping("/attendance/extra-shifts")
    @ResponseStatus(HttpStatus.CREATED)
    Created addExtraShift(@RequestBody ExtraShiftRequest body) {
        return new Created(extras.add(body.employeeId(), body.date(), body.shiftId(), body.note()));
    }

    @PostMapping("/attendance/extra-shifts/{id}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeExtraShift(@PathVariable UUID id) {
        extras.remove(id);
    }

    @PostMapping("/attendance/extra-shifts/{id}/decide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decideExtraShift(@PathVariable UUID id, @RequestBody ExtraShiftDecision body) {
        extras.decide(id, body.approve(), body.reason());
    }

    @GetMapping("/attendance/setup-check")
    List<SetupCheck.Problem> setupCheck() {
        return setup.problems();
    }

    @GetMapping("/attendance/totals")
    List<AttendanceDays.Totals> totals(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) UUID departmentId) {
        return days.totals(from, to, branchId, departmentId);
    }

    @PostMapping("/attendance/recalculate")
    Recalculated recalculate(@RequestBody RecalculateRequest body) {
        return new Recalculated(days.recalculate(body.employeeId(), body.from(), body.to()));
    }

    @GetMapping("/attendance/rules")
    AttendanceRules.View rules() {
        return rules.get();
    }

    @PutMapping("/attendance/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveRules(@RequestBody RulesRequest body) {
        rules.save(new AttendanceRules.Details(body.overtimeMinMinutes(), body.overtimeDailyLimitMinutes(),
                body.overtimeNeedsApproval(), body.overtimeRateWorking(),
                body.missingInAlertMinutes(), body.missingOutAlertMinutes(), body.version(),
                body.correctionMonthlyLimit(), body.dayOffNeedsApproval(), body.rulesFrom(), body.extraShifts(),
                body.extraShiftCounts(), body.extraShiftLimited(), body.longDutyMinutes()));
    }

    @GetMapping("/attendance/months")
    AttendanceLocks.Overview months(@RequestParam int year) {
        return locks.overview(year);
    }

    @PostMapping("/attendance/months/lock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void lock(@RequestBody LockRequest body) {
        locks.lock(body.legalEntityId(), body.month());
    }

    @PostMapping("/attendance/months/unlock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlock(@RequestBody UnlockRequest body) {
        locks.unlock(body.legalEntityId(), body.month(), body.reason());
    }
}

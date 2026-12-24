package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.ShiftService;
import io.swagger.v3.oas.annotations.media.Schema;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Shifts, the default shift of each branch, and giving people their shift. Rules are in the service. */
@RestController
@RequestMapping("/api/v1")
class ShiftController {

    record ShiftRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean flexible,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime startTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime endTime,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int breakMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int fullDayMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int halfDayMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int lateGraceMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int earlyGraceMinutes,
            Long version,
            LocalDate appliesFrom) {

        ShiftService.Details details() {
            return new ShiftService.Details(name, code, flexible, startTime, endTime, breakMinutes, fullDayMinutes,
                    halfDayMinutes, lateGraceMinutes, earlyGraceMinutes, appliesFrom);
        }
    }

    record ShiftSwitchRequest(boolean active) {
    }

    record BranchDefaultShiftRequest(UUID shiftId, java.time.LocalDate validFrom) {
    }

    /** {@code shiftId} empty: the person follows the branch's default shift from that date. */
    record ShiftAssignRequest(UUID shiftId, @NotNull LocalDate validFrom) {
    }

    record ShiftAssignManyRequest(@NotNull List<UUID> employeeIds, UUID shiftId, @NotNull LocalDate validFrom) {
    }

    record ShiftSaved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final ShiftService shifts;

    ShiftController(ShiftService shifts) {
        this.shifts = shifts;
    }

    @GetMapping("/shifts")
    List<ShiftService.View> list() {
        return shifts.list();
    }

    @PostMapping("/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    ShiftSaved add(@RequestBody ShiftRequest body) {
        return new ShiftSaved(shifts.save(null, null, body.details()));
    }

    @PutMapping("/shifts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable UUID id, @RequestBody ShiftRequest body) {
        shifts.save(id, body.version(), body.details());
    }

    @PutMapping("/shifts/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setActive(@PathVariable UUID id, @RequestBody ShiftSwitchRequest body) {
        shifts.setActive(id, body.active());
    }

    @GetMapping("/shifts/branch-defaults")
    List<ShiftService.BranchDefault> branchDefaults() {
        return shifts.branchDefaults();
    }

    @PutMapping("/shifts/branch-defaults/{locationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setBranchDefault(@PathVariable UUID locationId, @RequestBody BranchDefaultShiftRequest body) {
        shifts.setBranchDefault(locationId, body.shiftId(), body.validFrom());
    }

    @PostMapping("/shifts/assign")
    List<ShiftService.AssignResult> assignMany(@RequestBody ShiftAssignManyRequest body) {
        return shifts.assignMany(body.employeeIds(), body.shiftId(), body.validFrom());
    }

    @GetMapping("/employees/{employeeId}/shifts")
    ShiftService.PersonShifts forEmployee(@PathVariable UUID employeeId) {
        return shifts.forEmployee(employeeId);
    }

    @PutMapping("/employees/{employeeId}/shifts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void assign(@PathVariable UUID employeeId, @RequestBody ShiftAssignRequest body) {
        shifts.assign(employeeId, body.shiftId(), body.validFrom());
    }
}

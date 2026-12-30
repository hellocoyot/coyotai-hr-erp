package ai.coyot.hr.leave.api;

import ai.coyot.hr.leave.application.MyLeaveService;
import ai.coyot.hr.leave.application.LeaveCalendar;
import ai.coyot.hr.leave.application.LeaveDashboard;
import ai.coyot.hr.leave.application.TeamLeaveService;
import ai.coyot.hr.leave.domain.LeaveRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** People → Leave, and the Leave tab of an employee. Who may see or change what is decided in the service. */
@RestController
@RequestMapping("/api/v1")
class TeamLeaveController {

    record LeaveEntry(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MyLeaveService.Ask leave,
            /** HR knows that the leave goes past limits of the policy. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean breakLimits) {
    }

    record LeaveEntered(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record LeaveEntryCancel(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate to,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
    }

    record LeaveAdjustment(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID leaveTypeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
    }

    record LeaveCase(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID leaveTypeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
    }

    record CompOffEntry(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID leaveTypeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate worked,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            /** The last day it can be used; empty: as the policy says. */
            LocalDate until,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
    }

    record LeaveOpeningBalance(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days) {
    }

    record LeavePayoutWish(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate yearStart,
            /** Empty: the person does not want days paid out any more. */
            BigDecimal days) {
    }

    private final TeamLeaveService leave;

    private final LeaveCalendar calendar;
    private final LeaveDashboard dashboard;

    TeamLeaveController(TeamLeaveService leave, LeaveCalendar calendar, LeaveDashboard dashboard) {
        this.dashboard = dashboard;
        this.calendar = calendar;
        this.leave = leave;
    }

    @GetMapping("/leave-requests")
    TeamLeaveService.Page list(@RequestParam(required = false) UUID typeId,
            @RequestParam(required = false) LeaveRequest.Status status, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID departmentId, @RequestParam(required = false) UUID employeeId,
            @RequestParam(defaultValue = "false") boolean documentMissing, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return leave.list(new TeamLeaveService.Filter(typeId, status, from, to, branchId, departmentId, employeeId,
                documentMissing), page, size);
    }

    @GetMapping("/leave-requests/{id}/document")
    ResponseEntity<byte[]> document(@PathVariable UUID id) {
        var file = leave.document(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(file.bytes());
    }

    @PostMapping("/leave-requests/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable UUID id, @RequestBody LeaveEntryCancel body) {
        leave.cancel(id, body.from(), body.to(), body.reason());
    }

    @GetMapping("/leave-year-ends")
    TeamLeaveService.YearEndPage yearEnds(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID departmentId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return leave.yearEnds(branchId, departmentId, page, size);
    }

    @GetMapping("/employees/{employeeId}/leave")
    TeamLeaveService.Overview of(@PathVariable UUID employeeId) {
        return leave.of(employeeId);
    }

    @GetMapping("/employees/{employeeId}/leave/kinds/{typeId}/lines")
    List<MyLeaveService.Line> lines(@PathVariable UUID employeeId, @PathVariable UUID typeId) {
        return leave.lines(employeeId, typeId);
    }

    @PostMapping("/employees/{employeeId}/leave/preview")
    MyLeaveService.Preview preview(@PathVariable UUID employeeId, @RequestBody MyLeaveService.Ask body) {
        return leave.preview(employeeId, body);
    }

    @PostMapping("/employees/{employeeId}/leave/requests")
    @ResponseStatus(HttpStatus.CREATED)
    LeaveEntered enter(@PathVariable UUID employeeId, @RequestBody LeaveEntry body) {
        return new LeaveEntered(leave.enter(employeeId, body.leave(), body.breakLimits()));
    }

    @PostMapping("/employees/{employeeId}/leave/adjustments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void adjust(@PathVariable UUID employeeId, @RequestBody LeaveAdjustment body) {
        leave.adjust(employeeId, body.leaveTypeId(), body.days(), body.reason());
    }

    @PostMapping("/employees/{employeeId}/leave/comp-off")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void giveCompOff(@PathVariable UUID employeeId, @RequestBody CompOffEntry body) {
        leave.giveCompOff(employeeId, body.leaveTypeId(), body.worked(), body.days(), body.until(), body.reason());
    }

    @PostMapping("/employees/{employeeId}/leave/cases")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void giveCase(@PathVariable UUID employeeId, @RequestBody LeaveCase body) {
        leave.giveCase(employeeId, body.leaveTypeId(), body.days(), body.from(), body.reason());
    }

    @PutMapping("/employees/{employeeId}/leave/payouts/{typeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void payOut(@PathVariable UUID employeeId, @PathVariable UUID typeId, @RequestBody LeavePayoutWish body) {
        leave.payOut(employeeId, typeId, body.yearStart(), body.days());
    }

    @PutMapping("/employees/{employeeId}/leave/openings/{typeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void open(@PathVariable UUID employeeId, @PathVariable UUID typeId, @RequestBody LeaveOpeningBalance body) {
        if (body.days() == null) {
            throw new ai.coyot.hr.leave.application.LeaveException("leave.balance-days");
        }
        leave.open(employeeId, typeId, body.date(), body.days());
    }

    @DeleteMapping("/employees/{employeeId}/leave/openings/{typeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeOpening(@PathVariable UUID employeeId, @PathVariable UUID typeId) {
        leave.open(employeeId, typeId, null, null);
    }

    /** Who is away in a month. {@code month}: any day of it; empty: this month. */
    @GetMapping("/dashboard/leave")
    LeaveDashboard.Dashboard dashboard(@RequestParam(required = false) UUID legalEntityId, @RequestParam(required = false) UUID branchId) {
        return dashboard.onLeaveToday(legalEntityId, branchId);
    }

    @GetMapping("/leave-calendar")
    LeaveCalendar.Month calendar(@RequestParam(required = false) LocalDate month, @RequestParam(required = false) UUID branch,
            @RequestParam(required = false) UUID department, @RequestParam(defaultValue = "false") boolean team) {
        return calendar.team(month, branch, department, team);
    }
}

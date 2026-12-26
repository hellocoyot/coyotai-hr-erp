package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.HolidayService;
import ai.coyot.hr.attendance.application.MyTimeService;
import ai.coyot.hr.attendance.application.OptionalHolidays;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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

/** Holiday calendars and holidays (Setup), and a person's own time (Me). Rules are in the services. */
@RestController
@RequestMapping("/api/v1")
class HolidayController {

    record CalendarRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int year,
            String country,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int optionalLimit,
            Long version) {

        HolidayService.CalendarDetails details() {
            return new HolidayService.CalendarDetails(name, year, country, optionalLimit);
        }
    }

    record HolidayRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean optional,
            Long version) {

        HolidayService.HolidayDetails details() {
            return new HolidayService.HolidayDetails(date, name, optional);
        }
    }

    record CalendarSwitchRequest(boolean active) {
    }

    record SampleCalendarRequest(int year) {
    }

    record CalendarBranchesRequest(List<UUID> branchIds, LocalDate validFrom) {
    }

    record CalendarSaved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final HolidayService holidays;
    private final MyTimeService myTime;

    private final OptionalHolidays optional;

    HolidayController(HolidayService holidays, MyTimeService myTime, OptionalHolidays optional) {
        this.optional = optional;
        this.holidays = holidays;
        this.myTime = myTime;
    }

    @GetMapping("/holiday-calendars")
    List<HolidayService.CalendarView> list() {
        return holidays.list();
    }

    @PostMapping("/holiday-calendars")
    @ResponseStatus(HttpStatus.CREATED)
    CalendarSaved add(@RequestBody CalendarRequest body) {
        return new CalendarSaved(holidays.saveCalendar(null, null, body.details()));
    }

    @PutMapping("/holiday-calendars/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void update(@PathVariable UUID id, @RequestBody CalendarRequest body) {
        holidays.saveCalendar(id, body.version(), body.details());
    }

    @PutMapping("/holiday-calendars/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setActive(@PathVariable UUID id, @RequestBody CalendarSwitchRequest body) {
        holidays.setCalendarActive(id, body.active());
    }

    @PostMapping("/holiday-calendars/{id}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirm(@PathVariable UUID id) {
        holidays.confirm(id);
    }

    @PostMapping("/holiday-calendars/{id}/copy")
    HolidayService.CopyResult copy(@PathVariable UUID id) {
        return holidays.copyToNextYear(id);
    }

    @PostMapping("/holiday-calendars/sample")
    @ResponseStatus(HttpStatus.CREATED)
    CalendarSaved sample(@RequestBody SampleCalendarRequest body) {
        return new CalendarSaved(holidays.addSample(body.year()));
    }

    @PutMapping("/holiday-calendars/{id}/branches")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setBranches(@PathVariable UUID id, @RequestBody CalendarBranchesRequest body) {
        holidays.setBranches(id, body.branchIds(), body.validFrom());
    }

    @GetMapping("/holiday-calendars/{id}/holidays")
    List<HolidayService.HolidayView> holidays(@PathVariable UUID id) {
        return holidays.holidays(id);
    }

    @PostMapping("/holiday-calendars/{id}/holidays")
    @ResponseStatus(HttpStatus.CREATED)
    CalendarSaved addHoliday(@PathVariable UUID id, @RequestBody HolidayRequest body) {
        return new CalendarSaved(holidays.saveHoliday(id, null, null, body.details()));
    }

    @PutMapping("/holiday-calendars/{id}/holidays/{holidayId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateHoliday(@PathVariable UUID id, @PathVariable UUID holidayId, @RequestBody HolidayRequest body) {
        holidays.saveHoliday(id, holidayId, body.version(), body.details());
    }

    @DeleteMapping("/holiday-calendars/{id}/holidays/{holidayId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeHoliday(@PathVariable UUID id, @PathVariable UUID holidayId) {
        holidays.removeHoliday(id, holidayId);
    }

    @GetMapping("/me/time")
    MyTimeService.View myTime(@RequestParam(required = false) Integer year) {
        return myTime.mine(year);
    }

    @PutMapping("/me/time/optional-holidays/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pick(@PathVariable LocalDate date) {
        optional.pickMine(date);
    }

    @DeleteMapping("/me/time/optional-holidays/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void undo(@PathVariable LocalDate date) {
        optional.undoMine(date);
    }

    @GetMapping("/employees/{employeeId}/optional-holidays")
    OptionalHolidays.Year optionalHolidays(@PathVariable UUID employeeId, @RequestParam int year) {
        return optional.of(employeeId, year);
    }

    @PutMapping("/employees/{employeeId}/optional-holidays/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pickFor(@PathVariable UUID employeeId, @PathVariable LocalDate date) {
        optional.change(employeeId, date, true);
    }

    @DeleteMapping("/employees/{employeeId}/optional-holidays/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void undoFor(@PathVariable UUID employeeId, @PathVariable LocalDate date) {
        optional.change(employeeId, date, false);
    }
}

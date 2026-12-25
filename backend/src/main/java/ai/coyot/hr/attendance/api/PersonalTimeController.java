package ai.coyot.hr.attendance.api;

import ai.coyot.hr.attendance.application.PersonalTimeService;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A person's own weekly offs, and whether they need to punch. */
@RestController
@RequestMapping("/api/v1/employees/{employeeId}/working-time")
class PersonalTimeController {

    /** {@code weeklyOffs} left out: the person follows the branch's weekly offs from that date. */
    record PersonWeeklyOffsRequest(List<PersonalTimeService.Off> weeklyOffs, @NotNull LocalDate validFrom) {
    }

    record PersonPunchingRequest(boolean punchNeeded, @NotNull LocalDate validFrom) {
    }

    private final PersonalTimeService service;

    PersonalTimeController(PersonalTimeService service) {
        this.service = service;
    }

    @GetMapping
    PersonalTimeService.View workingTime(@PathVariable UUID employeeId) {
        return service.forEmployee(employeeId);
    }

    @PutMapping("/weekly-offs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setWeeklyOffs(@PathVariable UUID employeeId, @RequestBody PersonWeeklyOffsRequest body) {
        service.setWeeklyOffs(employeeId, body.weeklyOffs(), body.validFrom());
    }

    @PutMapping("/punching")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setPunching(@PathVariable UUID employeeId, @RequestBody PersonPunchingRequest body) {
        service.setPunchNeeded(employeeId, body.punchNeeded(), body.validFrom());
    }
}

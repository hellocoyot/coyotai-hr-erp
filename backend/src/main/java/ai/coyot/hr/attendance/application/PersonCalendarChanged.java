package ai.coyot.hr.attendance.application;

import java.time.LocalDate;
import java.util.UUID;

/** A person's own weekly offs changed from a day on. */
public record PersonCalendarChanged(UUID employeeId, LocalDate from) {
}

package ai.coyot.hr.employee.application;

import java.time.LocalDate;
import java.util.UUID;

/** A person's job (branch, legal company, leaving) changed from this day on. Listeners run in the same transaction. */
public record JobChanged(UUID employeeId, LocalDate from) {
}

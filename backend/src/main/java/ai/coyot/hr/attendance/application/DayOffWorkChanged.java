package ai.coyot.hr.attendance.application;

import java.time.LocalDate;
import java.util.UUID;

/** Work on a weekly off or holiday was found, changed, decided about or taken away. Listeners run in the same transaction. */
public record DayOffWorkChanged(UUID employeeId, LocalDate date) {
}

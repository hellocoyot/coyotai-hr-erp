package ai.coyot.hr.organization.application;

import java.time.LocalDate;
import java.util.UUID;

/** A branch's weekly offs changed from this day on. Listeners run in the same transaction and may refuse. */
public record WeeklyOffsChanged(UUID locationId, LocalDate from) {
}

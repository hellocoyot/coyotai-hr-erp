package ai.coyot.hr.attendance.application;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/** Dates that were or are optional holidays changed for these branches. Listeners run in the same transaction and may refuse. */
public record OptionalHolidaysChanged(Set<UUID> branchIds, Set<LocalDate> dates) {
}

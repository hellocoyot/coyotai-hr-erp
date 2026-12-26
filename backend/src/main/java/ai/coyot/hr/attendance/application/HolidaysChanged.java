package ai.coyot.hr.attendance.application;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/** The public holidays of some branches changed on some dates. */
public record HolidaysChanged(Set<UUID> branchIds, Set<LocalDate> dates) {
}

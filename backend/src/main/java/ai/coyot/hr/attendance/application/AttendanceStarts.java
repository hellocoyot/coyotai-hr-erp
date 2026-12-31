package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceStart;
import ai.coyot.hr.attendance.infrastructure.AttendanceStartRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Attendance starts on" (docs/specs/2.3b-attendance-start-date.md): one date for each legal company. The days before it
 * stay empty, whatever was punched, planned or asked for them. Which company counts is that of the person's branch on the
 * day. No permission checks here.
 */
@Service
@Transactional(readOnly = true)
class AttendanceStarts {

    static final String NOT_STARTED = "attendance.not-started";

    private final AttendanceStartRepository starts;
    private final PeopleLookup people;
    private final OrganizationLookup organization;

    AttendanceStarts(AttendanceStartRepository starts, PeopleLookup people, OrganizationLookup organization) {
        this.starts = starts;
        this.people = people;
        this.organization = organization;
    }

    /** The dates as they are now, for work that looks at many days. Branches are looked up once. */
    final class Dates {

        private final Map<UUID, LocalDate> byEntity;
        private final Map<UUID, Optional<LocalDate>> byBranch = new HashMap<>();

        private Dates(List<AttendanceStart> rows) {
            byEntity = rows.stream().collect(Collectors.toMap(AttendanceStart::getLegalEntityId, AttendanceStart::getStartsOn));
        }

        /** The start date, when this day at this branch is before it. */
        Optional<LocalDate> after(UUID locationId, LocalDate day) {
            if (byEntity.isEmpty() || locationId == null) {
                return Optional.empty();
            }
            return byBranch.computeIfAbsent(locationId, id -> organization.branch(id).map(b -> byEntity.get(b.legalEntityId())))
                    .filter(day::isBefore);
        }

        boolean isBefore(UUID locationId, LocalDate day) {
            return after(locationId, day).isPresent();
        }
    }

    Dates dates() {
        return new Dates(starts.findByStartsOnIsNotNull());
    }

    /** The start date, when this day of this person is before it. */
    Optional<LocalDate> after(UUID employeeId, LocalDate day) {
        var dates = dates();
        return dates.byEntity.isEmpty() ? Optional.empty()
                : people.placementOn(employeeId, day).flatMap(p -> dates.after(p.branchId(), day));
    }

    /** Refuses a change to a day before the start, and names the date. */
    void requireStarted(UUID employeeId, LocalDate day) {
        after(employeeId, day).ifPresent(start -> {
            throw new AttendanceException(NOT_STARTED, List.of(start.toString()));
        });
    }
}

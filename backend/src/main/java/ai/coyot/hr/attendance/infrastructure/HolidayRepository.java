package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.Holiday;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, UUID> {

    List<Holiday> findByCalendarIdOrderByHolidayDateAscIdAsc(UUID calendarId);

    List<Holiday> findByCalendarIdInAndActiveTrueOrderByHolidayDateAsc(Collection<UUID> calendarIds);

    Optional<Holiday> findByCalendarIdAndHolidayDate(UUID calendarId, LocalDate holidayDate);
}

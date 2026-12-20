package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.LocationHolidayCalendar;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationHolidayCalendarRepository extends JpaRepository<LocationHolidayCalendar, UUID> {

    List<LocationHolidayCalendar> findByCalendarId(UUID calendarId);

    Optional<LocationHolidayCalendar> findByLocationIdAndYear(UUID locationId, short year);

    List<LocationHolidayCalendar> findByLocationIdAndYearIn(UUID locationId, Collection<Short> years);
}

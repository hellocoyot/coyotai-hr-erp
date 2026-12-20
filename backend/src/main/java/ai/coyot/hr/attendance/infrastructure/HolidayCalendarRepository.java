package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.HolidayCalendar;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayCalendarRepository extends JpaRepository<HolidayCalendar, UUID> {

    List<HolidayCalendar> findAllByOrderByYearDescNameAscIdAsc();
}

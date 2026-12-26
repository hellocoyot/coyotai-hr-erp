package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.OptionalHolidayPick;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OptionalHolidayPickRepository extends JpaRepository<OptionalHolidayPick, UUID> {

    Optional<OptionalHolidayPick> findByEmployeeIdAndHolidayDate(UUID employeeId, LocalDate date);

    List<OptionalHolidayPick> findByEmployeeIdAndActiveTrueAndHolidayDateBetween(UUID employeeId, LocalDate from, LocalDate to);

    List<OptionalHolidayPick> findByActiveTrueAndHolidayDateBetweenOrderByHolidayDateAsc(LocalDate from, LocalDate to);

    List<OptionalHolidayPick> findByActiveTrueAndHolidayDateIn(Collection<LocalDate> dates);

    List<OptionalHolidayPick> findByActiveTrueAndHolidayDateGreaterThanEqual(LocalDate from);

    List<OptionalHolidayPick> findByEmployeeIdAndActiveTrueAndHolidayDateGreaterThanEqual(UUID employeeId, LocalDate from);
}

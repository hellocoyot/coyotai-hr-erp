package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceLock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceLockRepository extends JpaRepository<AttendanceLock, UUID> {

    Optional<AttendanceLock> findByLegalEntityIdAndMonthStart(UUID legalEntityId, LocalDate monthStart);

    List<AttendanceLock> findByLegalEntityIdAndMonthStartBetween(UUID legalEntityId, LocalDate from, LocalDate to);

    List<AttendanceLock> findByMonthStartBetweenOrderByMonthStartDesc(LocalDate from, LocalDate to);
}

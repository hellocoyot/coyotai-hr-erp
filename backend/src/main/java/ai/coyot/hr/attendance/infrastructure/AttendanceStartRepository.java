package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceStart;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceStartRepository extends JpaRepository<AttendanceStart, UUID> {

    Optional<AttendanceStart> findByLegalEntityId(UUID legalEntityId);

    List<AttendanceStart> findByStartsOnIsNotNull();
}

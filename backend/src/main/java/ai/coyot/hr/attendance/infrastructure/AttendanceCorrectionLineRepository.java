package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceCorrectionLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceCorrectionLineRepository extends JpaRepository<AttendanceCorrectionLine, UUID> {

    List<AttendanceCorrectionLine> findByCorrectionIdOrderByLocalAtAsc(UUID correctionId);
}

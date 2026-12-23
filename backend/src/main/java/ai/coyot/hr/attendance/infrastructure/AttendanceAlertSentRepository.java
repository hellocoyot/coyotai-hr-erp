package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceAlertSent;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceAlertSentRepository extends JpaRepository<AttendanceAlertSent, UUID> {

    boolean existsByEmployeeIdAndWorkDateAndKind(UUID employeeId, LocalDate workDate, AttendanceAlertSent.Kind kind);
}

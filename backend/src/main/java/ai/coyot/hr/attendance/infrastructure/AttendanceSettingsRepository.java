package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceSettings;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceSettingsRepository extends JpaRepository<AttendanceSettings, UUID> {
}

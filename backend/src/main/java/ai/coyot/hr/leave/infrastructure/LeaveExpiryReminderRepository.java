package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveExpiryReminder;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveExpiryReminderRepository extends JpaRepository<LeaveExpiryReminder, UUID> {

    boolean existsByEmployeeIdAndLeaveTypeIdAndLastDay(UUID employeeId, UUID leaveTypeId, LocalDate lastDay);
}

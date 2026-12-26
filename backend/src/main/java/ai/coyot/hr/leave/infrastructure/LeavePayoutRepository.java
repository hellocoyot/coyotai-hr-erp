package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeavePayout;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeavePayoutRepository extends JpaRepository<LeavePayout, UUID> {

    Optional<LeavePayout> findByEmployeeIdAndLeaveTypeIdAndYearStart(UUID employeeId, UUID leaveTypeId, LocalDate yearStart);
}

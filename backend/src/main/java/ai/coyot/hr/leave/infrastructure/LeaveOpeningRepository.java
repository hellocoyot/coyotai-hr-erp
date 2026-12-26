package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveOpening;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveOpeningRepository extends JpaRepository<LeaveOpening, UUID> {

    Optional<LeaveOpening> findByEmployeeIdAndLeaveTypeId(UUID employeeId, UUID leaveTypeId);
}

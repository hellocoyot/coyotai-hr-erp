package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, UUID>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<LeaveRequest> {

    List<LeaveRequest> findByEmployeeIdOrderByFromDateDescCreatedAtDesc(UUID employeeId);

    Optional<LeaveRequest> findByApprovalRequestId(UUID approvalRequestId);

    List<LeaveRequest> findByStatus(LeaveRequest.Status status);

    boolean existsByLeaveTypeId(UUID leaveTypeId);

    List<LeaveRequest> findByLeaveTypeIdInAndStatus(java.util.Collection<UUID> leaveTypeIds, LeaveRequest.Status status);
}

package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveBalanceLineRepository extends JpaRepository<LeaveBalanceLine, UUID> {

    List<LeaveBalanceLine> findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(UUID employeeId,
            UUID leaveTypeId, LocalDate yearStart);

    List<LeaveBalanceLine> findByEmployeeIdAndLeaveTypeIdAndKind(UUID employeeId, UUID leaveTypeId, LeaveBalanceLine.Kind kind);

    List<LeaveBalanceLine> findByRequestId(UUID requestId);

    List<LeaveBalanceLine> findByEmployeeId(UUID employeeId);

    List<LeaveBalanceLine> findByEmployeeIdIn(java.util.Collection<UUID> employeeIds);

    boolean existsByEmployeeIdAndYearStart(UUID employeeId, LocalDate yearStart);
}

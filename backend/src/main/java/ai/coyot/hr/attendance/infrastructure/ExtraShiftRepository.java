package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExtraShiftRepository extends JpaRepository<ExtraShift, UUID> {

    List<ExtraShift> findByEmployeeIdAndWorkDateBetweenAndRemovedFalse(UUID employeeId, LocalDate from, LocalDate to);

    List<ExtraShift> findByWorkDateBetweenAndRemovedFalse(LocalDate from, LocalDate to);

    List<ExtraShift> findByEmployeeIdInAndWorkDateBetweenAndRemovedFalse(Collection<UUID> employeeIds, LocalDate from, LocalDate to);

    List<ExtraShift> findByApprovalStatusAndWorkDateBetweenAndRemovedFalse(AttendanceDay.OvertimeStatus status, LocalDate from, LocalDate to);

    List<ExtraShift> findByShiftIdAndWorkDateGreaterThanEqualAndRemovedFalse(UUID shiftId, LocalDate from);

    boolean existsByWorkDateGreaterThanEqualAndRemovedFalse(LocalDate from);

    Optional<ExtraShift> findByApprovalRequestId(UUID requestId);
}

package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, UUID> {

    List<AttendanceCorrection> findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscCreatedAtAsc(UUID employeeId,
            LocalDate from, LocalDate to);

    Optional<AttendanceCorrection> findByApprovalRequestId(UUID requestId);

    List<AttendanceCorrection> findByStatusAndWorkDateBetween(AttendanceCorrection.Status status, LocalDate from,
            LocalDate to);

    long countByEmployeeIdAndWorkDateBetweenAndStatusNot(UUID employeeId, LocalDate from, LocalDate to,
            AttendanceCorrection.Status status);
}

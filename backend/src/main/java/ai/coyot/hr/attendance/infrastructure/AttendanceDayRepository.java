package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AttendanceDayRepository extends JpaRepository<AttendanceDay, UUID>, JpaSpecificationExecutor<AttendanceDay> {

    Optional<AttendanceDay> findByEmployeeIdAndWorkDate(UUID employeeId, LocalDate workDate);

    List<AttendanceDay> findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(UUID employeeId, LocalDate from, LocalDate to);

    List<AttendanceDay> findByEmployeeIdInAndWorkDateBetween(Collection<UUID> employeeIds, LocalDate from, LocalDate to);

    List<AttendanceDay> findByEmployeeIdAndWorkedOnOffDayTrueAndWorkDateBetweenOrderByWorkDateAsc(UUID employeeId, LocalDate from, LocalDate to);

    Optional<AttendanceDay> findByOvertimeRequestId(UUID requestId);

    Optional<AttendanceDay> findByDayOffRequestId(UUID requestId);

    boolean existsByEmployeeId(UUID employeeId);

    List<AttendanceDay> findByWorkDate(LocalDate workDate);

    List<AttendanceDay> findByWorkDateBetween(LocalDate from, LocalDate to);

    List<AttendanceDay> findByLocationIdAndWorkDateGreaterThanEqual(UUID locationId, LocalDate from);

    @org.springframework.data.jpa.repository.Query("select distinct d.employeeId from AttendanceDay d where d.shiftId = :shiftId and d.workDate >= :from")
    List<UUID> employeesWithShiftSince(@org.springframework.data.repository.query.Param("shiftId") UUID shiftId,
            @org.springframework.data.repository.query.Param("from") LocalDate from);

    Optional<AttendanceDay> findFirstByEmployeeIdOrderByWorkDateDesc(UUID employeeId);

    Optional<AttendanceDay> findFirstByEmployeeIdAndStatusOrderByWorkDateAsc(UUID employeeId, AttendanceDay.Status status);

    List<AttendanceDay> findByStatusAndWorkDateBetween(AttendanceDay.Status status, LocalDate from, LocalDate to);

    /** Work on a day off of someone who had no shift. */
    List<AttendanceDay> findByWorkedOnOffDayTrueAndShiftIdIsNullAndWorkDateBetween(LocalDate from, LocalDate to);
}

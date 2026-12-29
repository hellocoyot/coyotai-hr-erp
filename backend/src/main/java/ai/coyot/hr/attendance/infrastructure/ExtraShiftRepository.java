package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Requests for extra work. "Agreed" means accepted and not cancelled: only those count in the calculation. */
public interface ExtraShiftRepository extends JpaRepository<ExtraShift, UUID> {

    @Query("select e from ExtraShift e where e.employeeId = :employeeId and e.workDate between :from and :to and not e.removed "
            + "and e.answer = ACCEPTED")
    List<ExtraShift> agreed(UUID employeeId, LocalDate from, LocalDate to);

    @Query("select e from ExtraShift e where e.workDate between :from and :to and not e.removed and e.answer = ACCEPTED")
    List<ExtraShift> agreed(LocalDate from, LocalDate to);

    @Query("select e from ExtraShift e where e.employeeId in :employeeIds and e.workDate between :from and :to and not e.removed "
            + "and e.answer = ACCEPTED")
    List<ExtraShift> agreed(Collection<UUID> employeeIds, LocalDate from, LocalDate to);

    @Query("select e from ExtraShift e where e.shiftId = :shiftId and e.workDate >= :from and not e.removed and e.answer = ACCEPTED")
    List<ExtraShift> agreedWithShift(UUID shiftId, LocalDate from);

    /** Accepted or still to be answered. */
    @Query("select e from ExtraShift e where e.employeeId = :employeeId and e.workDate between :from and :to and not e.removed "
            + "and e.answer in (ACCEPTED, WAITING)")
    List<ExtraShift> standing(UUID employeeId, LocalDate from, LocalDate to);

    @Query("select count(e) > 0 from ExtraShift e where e.kind = EXTRA_SHIFT and e.workDate >= :from and not e.removed "
            + "and e.answer in (ACCEPTED, WAITING)")
    boolean anyExtraShiftSince(LocalDate from);

    @Query("select e from ExtraShift e where e.answer = WAITING and not e.removed and e.endsAt <= :latest")
    List<ExtraShift> unanswered(LocalDateTime latest);

    /** Everything ever asked, for the lists. */
    List<ExtraShift> findByWorkDateBetween(LocalDate from, LocalDate to);

    List<ExtraShift> findByEmployeeIdAndWorkDateBetween(UUID employeeId, LocalDate from, LocalDate to);

    List<ExtraShift> findByApprovalStatusAndWorkDateBetweenAndRemovedFalse(AttendanceDay.OvertimeStatus status, LocalDate from, LocalDate to);

    Optional<ExtraShift> findByApprovalRequestId(UUID requestId);
}

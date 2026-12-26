package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveRequestDay;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveRequestDayRepository extends JpaRepository<LeaveRequestDay, UUID> {

    List<LeaveRequestDay> findByRequestIdOrderByLeaveDateAsc(UUID requestId);

    List<LeaveRequestDay> findByRequestIdInOrderByLeaveDateAsc(Collection<UUID> requestIds);

    List<LeaveRequestDay> findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(UUID employeeId,
            LocalDate from, LocalDate to);

    List<LeaveRequestDay> findByLeaveDateBetweenAndCancelledFalse(LocalDate from, LocalDate to);

    List<LeaveRequestDay> findByLeaveDateGreaterThanEqualAndCancelledFalse(LocalDate from);
}

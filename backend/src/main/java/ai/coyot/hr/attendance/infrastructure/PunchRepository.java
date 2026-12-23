package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.Punch;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PunchRepository extends JpaRepository<Punch, UUID>, JpaSpecificationExecutor<Punch> {

    /** One person's punches on given business days, oldest first. Cancelled ones are included. */
    List<Punch> findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(UUID employeeId, LocalDate from,
            LocalDate to);

    List<Punch> findByEmployeeIdInAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(Collection<UUID> employeeIds,
            LocalDate from, LocalDate to);

    java.util.Optional<Punch> findFirstByEmployeeIdAndCancelledFalseOrderByBusinessDateAscPunchedAtAsc(UUID employeeId);
}

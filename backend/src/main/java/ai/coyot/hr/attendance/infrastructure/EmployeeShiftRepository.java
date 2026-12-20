package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.EmployeeShift;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeShiftRepository extends JpaRepository<EmployeeShift, UUID> {

    List<EmployeeShift> findByEmployeeIdOrderByValidFromAsc(UUID employeeId);

    Optional<EmployeeShift> findByEmployeeIdAndValidFrom(UUID employeeId, LocalDate validFrom);

    List<EmployeeShift> findByEmployeeIdIn(Collection<UUID> employeeIds);

    boolean existsByShiftId(UUID shiftId);
}

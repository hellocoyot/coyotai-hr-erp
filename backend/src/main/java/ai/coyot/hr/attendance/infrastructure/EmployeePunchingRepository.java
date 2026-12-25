package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.EmployeePunching;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeePunchingRepository extends JpaRepository<EmployeePunching, UUID> {

    List<EmployeePunching> findByEmployeeIdOrderByValidFromAsc(UUID employeeId);

    List<EmployeePunching> findByEmployeeIdInOrderByValidFromAsc(Collection<UUID> employeeIds);

    Optional<EmployeePunching> findByEmployeeIdAndValidFrom(UUID employeeId, LocalDate validFrom);
}

package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.EmployeeWeeklyOffs;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeWeeklyOffsRepository extends JpaRepository<EmployeeWeeklyOffs, UUID> {

    List<EmployeeWeeklyOffs> findByEmployeeIdOrderByValidFromAsc(UUID employeeId);

    List<EmployeeWeeklyOffs> findByEmployeeIdInOrderByValidFromAsc(Collection<UUID> employeeIds);

    Optional<EmployeeWeeklyOffs> findByEmployeeIdAndValidFrom(UUID employeeId, LocalDate validFrom);
}

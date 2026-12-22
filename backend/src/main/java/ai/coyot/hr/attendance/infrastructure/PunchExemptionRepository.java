package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.PunchExemption;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PunchExemptionRepository extends JpaRepository<PunchExemption, UUID> {

    Optional<PunchExemption> findByEmployeeId(UUID employeeId);
}

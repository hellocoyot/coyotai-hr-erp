package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveYear;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveYearRepository extends JpaRepository<LeaveYear, UUID> {

    List<LeaveYear> findByLegalEntityIdOrderByValidFromAsc(UUID legalEntityId);
}

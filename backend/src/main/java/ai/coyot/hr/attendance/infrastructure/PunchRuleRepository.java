package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.PunchRule;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PunchRuleRepository extends JpaRepository<PunchRule, UUID> {

    Optional<PunchRule> findByLocationId(UUID locationId);
}

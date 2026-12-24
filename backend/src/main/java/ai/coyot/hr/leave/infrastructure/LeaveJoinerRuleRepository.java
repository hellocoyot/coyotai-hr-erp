package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveJoinerRule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveJoinerRuleRepository extends JpaRepository<LeaveJoinerRule, UUID> {

    List<LeaveJoinerRule> findByLegalEntityIdOrderByValidFromAsc(UUID legalEntityId);
}

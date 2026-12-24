package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeavePolicyPeople;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeavePolicyPeopleRepository extends JpaRepository<LeavePolicyPeople, UUID> {

    List<LeavePolicyPeople> findAllByOrderByValidFromAsc();

    List<LeavePolicyPeople> findByPolicyIdOrderByValidFromAsc(UUID policyId);
}

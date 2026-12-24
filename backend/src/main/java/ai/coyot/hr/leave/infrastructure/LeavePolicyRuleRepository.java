package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeavePolicyRule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeavePolicyRuleRepository extends JpaRepository<LeavePolicyRule, UUID> {

    List<LeavePolicyRule> findAllByOrderByValidFromAsc();

    List<LeavePolicyRule> findByPolicyIdOrderByValidFromAsc(UUID policyId);

    List<LeavePolicyRule> findByLeaveTypeIdOrderByValidFromAsc(UUID leaveTypeId);

    boolean existsByLeaveTypeId(UUID leaveTypeId);
}

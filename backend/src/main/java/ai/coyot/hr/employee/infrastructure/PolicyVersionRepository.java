package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.PolicyVersion;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyVersionRepository extends JpaRepository<PolicyVersion, UUID> {

    List<PolicyVersion> findByPolicyIdInOrderByReplacedAtDesc(Collection<UUID> policyIds);
}

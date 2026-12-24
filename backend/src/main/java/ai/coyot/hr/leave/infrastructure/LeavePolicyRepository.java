package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeavePolicy;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeavePolicyRepository extends JpaRepository<LeavePolicy, UUID> {

    List<LeavePolicy> findAllByOrderByCreatedAtAscIdAsc();

    boolean existsByLegalEntityId(UUID legalEntityId);
}

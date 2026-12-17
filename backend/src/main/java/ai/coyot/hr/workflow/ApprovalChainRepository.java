package ai.coyot.hr.workflow;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ApprovalChainRepository extends JpaRepository<ApprovalChain, UUID> {

    Optional<ApprovalChain> findByType(String type);
}

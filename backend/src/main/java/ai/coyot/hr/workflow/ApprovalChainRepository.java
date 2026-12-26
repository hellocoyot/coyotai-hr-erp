package ai.coyot.hr.workflow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ApprovalChainRepository extends JpaRepository<ApprovalChain, UUID> {

    /** With position 0: the company's standard steps. */
    Optional<ApprovalChain> findByTypeAndPosition(String type, int position);

    /** The standard steps (position 0), then the different steps for some requests, in order. */
    List<ApprovalChain> findByTypeOrderByPositionAscIdAsc(String type);
}

package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeaveCancellation;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeaveCancellationRepository extends JpaRepository<LeaveCancellation, UUID> {

    List<LeaveCancellation> findByRequestIdInOrderByCreatedAtAsc(Collection<UUID> requestIds);

    Optional<LeaveCancellation> findByApprovalRequestId(UUID approvalRequestId);

    List<LeaveCancellation> findByStatus(LeaveCancellation.Status status);
}

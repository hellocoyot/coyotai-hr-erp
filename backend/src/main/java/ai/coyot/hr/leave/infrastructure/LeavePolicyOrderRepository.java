package ai.coyot.hr.leave.infrastructure;

import ai.coyot.hr.leave.domain.LeavePolicyOrder;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeavePolicyOrderRepository extends JpaRepository<LeavePolicyOrder, UUID> {

    List<LeavePolicyOrder> findAllByOrderByValidFromAsc();

    List<LeavePolicyOrder> findByLegalEntityIdOrderByValidFromAsc(UUID legalEntityId);
}

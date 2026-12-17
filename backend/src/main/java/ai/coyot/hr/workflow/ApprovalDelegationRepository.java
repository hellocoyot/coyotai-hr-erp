package ai.coyot.hr.workflow;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ApprovalDelegationRepository extends JpaRepository<ApprovalDelegation, UUID> {

    List<ApprovalDelegation> findByFromUserIdAndRevokedAtIsNullAndEndsOnGreaterThanEqualOrderByStartsOn(
            UUID from, LocalDate today);

    List<ApprovalDelegation> findByToUserIdAndRevokedAtIsNullAndEndsOnGreaterThanEqualOrderByStartsOn(
            UUID to, LocalDate today);
}

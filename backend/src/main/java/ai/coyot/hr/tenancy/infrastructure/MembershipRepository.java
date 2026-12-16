package ai.coyot.hr.tenancy.infrastructure;

import ai.coyot.hr.tenancy.domain.Membership;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    Page<Membership> findAllByOrderByCreatedAtAscIdAsc(Pageable page);

    Optional<Membership> findByUserId(UUID userId);
}

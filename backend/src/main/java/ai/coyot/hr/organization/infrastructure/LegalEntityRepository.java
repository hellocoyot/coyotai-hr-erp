package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.LegalEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LegalEntityRepository extends JpaRepository<LegalEntity, UUID> {

    long countByActiveTrue();
}

package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.Registration;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RegistrationRepository extends JpaRepository<Registration, UUID> {

    List<Registration> findByLegalEntityIdIn(Collection<UUID> legalEntityIds);

    List<Registration> findByLegalEntityId(UUID legalEntityId);
}

package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.Location;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationRepository extends JpaRepository<Location, UUID> {

    long countByActiveTrue();
}

package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.Designation;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DesignationRepository extends JpaRepository<Designation, UUID> {
}

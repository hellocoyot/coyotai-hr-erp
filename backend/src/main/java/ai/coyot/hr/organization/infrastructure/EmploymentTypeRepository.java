package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.EmploymentType;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmploymentTypeRepository extends JpaRepository<EmploymentType, UUID> {
}

package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.EmployeeCategory;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeCategoryRepository extends JpaRepository<EmployeeCategory, UUID> {
}

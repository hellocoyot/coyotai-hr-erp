package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.Department;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

    long countByActiveTrue();
}

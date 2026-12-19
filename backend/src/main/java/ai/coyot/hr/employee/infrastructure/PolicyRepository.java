package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.Policy;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyRepository extends JpaRepository<Policy, UUID> {

    List<Policy> findAllByOrderByTitleAscIdAsc();

    List<Policy> findByActiveTrueOrderByTitleAscIdAsc();
}

package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.CustomField;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomFieldRepository extends JpaRepository<CustomField, UUID> {

    List<CustomField> findAllByOrderBySortOrderAscNameAscIdAsc();
}

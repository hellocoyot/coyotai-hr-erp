package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.DocumentType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentTypeRepository extends JpaRepository<DocumentType, UUID> {

    List<DocumentType> findAllByOrderBySortOrderAscNameAscIdAsc();
}

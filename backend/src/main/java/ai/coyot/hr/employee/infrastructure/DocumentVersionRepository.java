package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.DocumentVersion;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersion, UUID> {

    List<DocumentVersion> findByDocumentIdInOrderByReplacedAtDesc(Collection<UUID> documentIds);
}

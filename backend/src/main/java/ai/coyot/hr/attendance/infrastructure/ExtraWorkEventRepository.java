package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.ExtraWorkEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExtraWorkEventRepository extends JpaRepository<ExtraWorkEvent, UUID> {

    List<ExtraWorkEvent> findByExtraWorkIdOrderByCreatedAtAscIdAsc(UUID extraWorkId);
}

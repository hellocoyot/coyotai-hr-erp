package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.OvertimeVersion;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OvertimeVersionRepository extends JpaRepository<OvertimeVersion, UUID> {

    List<OvertimeVersion> findAllByOrderByValidFromAsc();
}

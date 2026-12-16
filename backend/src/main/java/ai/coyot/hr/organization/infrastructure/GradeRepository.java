package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.Grade;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradeRepository extends JpaRepository<Grade, UUID> {
}

package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.PersonRecord;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersonRecordRepository extends JpaRepository<PersonRecord, UUID> {

    List<PersonRecord> findByEmployeeIdOrderByRecordDateDescCreatedAtDesc(UUID employeeId);
}

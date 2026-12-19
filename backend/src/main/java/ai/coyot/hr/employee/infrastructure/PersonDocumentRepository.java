package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.PersonDocument;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PersonDocumentRepository extends JpaRepository<PersonDocument, UUID> {

    List<PersonDocument> findByEmployeeIdOrderByCreatedAtDesc(UUID employeeId);

    List<PersonDocument> findByEmployeeIdIn(Collection<UUID> employeeIds);

    /** Documents that still count (not withdrawn) and expire on or before {@code last}. */
    @Query("select d from PersonDocument d where d.active = true and d.status <> "
            + "ai.coyot.hr.employee.domain.PersonDocument.Status.REJECTED and d.expiryDate is not null "
            + "and d.expiryDate <= :last")
    List<PersonDocument> expiringBy(LocalDate last);
}

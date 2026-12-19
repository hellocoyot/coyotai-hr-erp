package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.Employee;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {

    /** {@code like} is a lower-case pattern such as {@code %asha%}, or {@code %} for everyone. */
    @Query("""
            select e from Employee e
            where lower(e.name) like :like or lower(e.employeeNumber) like :like
               or lower(coalesce(e.workEmail, '')) like :like
            """)
    Page<Employee> search(String like, Pageable page);

    Optional<Employee> findByUserId(UUID userId);

    boolean existsByWorkEmailIgnoreCase(String workEmail);

    boolean existsByWorkEmailIgnoreCaseAndIdNot(String workEmail, UUID id);
}

package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.Employee;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface EmployeeRepository extends JpaRepository<Employee, UUID>, JpaSpecificationExecutor<Employee> {

    /** People who count toward the plan's employee limit: everyone except those whose job on {@code day} is Exited. */
    @Query("""
            select count(e) from Employee e where not exists (
                select 1 from EmployeeJob j where j.employeeId = e.id
                  and j.employmentStatus = ai.coyot.hr.employee.domain.EmployeeJob.Status.EXITED
                  and j.validFrom <= :day and (j.validTo is null or j.validTo >= :day))
            """)
    long countCounted(java.time.LocalDate day);

    Optional<Employee> findByUserId(UUID userId);

    Optional<Employee> findByEmployeeNumberIgnoreCase(String employeeNumber);

    boolean existsByWorkEmailIgnoreCase(String workEmail);

    boolean existsByWorkEmailIgnoreCaseAndIdNot(String workEmail, UUID id);
}

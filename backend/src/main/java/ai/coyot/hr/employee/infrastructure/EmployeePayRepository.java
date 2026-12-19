package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.EmployeePay;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeePayRepository extends JpaRepository<EmployeePay, UUID> {

    List<EmployeePay> findByEmployeeIdOrderByValidFromAsc(UUID employeeId);
}

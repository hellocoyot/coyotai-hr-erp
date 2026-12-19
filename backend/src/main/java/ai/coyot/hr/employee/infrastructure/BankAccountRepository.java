package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.BankAccount;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BankAccountRepository extends JpaRepository<BankAccount, UUID> {

    List<BankAccount> findByEmployeeIdOrderByActiveDescCreatedAtAscIdAsc(UUID employeeId);
}

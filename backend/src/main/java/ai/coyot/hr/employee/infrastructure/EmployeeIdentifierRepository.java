package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.EmployeeIdentifier;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeIdentifierRepository extends JpaRepository<EmployeeIdentifier, UUID> {

    List<EmployeeIdentifier> findByEmployeeId(UUID employeeId);

    Optional<EmployeeIdentifier> findByEmployeeIdAndCountryCodeAndTypeCode(UUID employeeId, String countryCode,
            String typeCode);

    List<EmployeeIdentifier> findByCountryCodeAndTypeCodeAndValueIndexAndEmployeeIdNot(String countryCode,
            String typeCode, String valueIndex, UUID employeeId);
}

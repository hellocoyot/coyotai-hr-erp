package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** One government ID number of an employee. The value is encrypted; the log never shows it. */
@Audited(value = "Employee ID number", hide = {"valueEncrypted", "valueIndex"})
@Entity
@Table(name = "employee_identifiers")
public class EmployeeIdentifier extends EmployeeRecord {

    private UUID employeeId;
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
    private String countryCode;
    private String typeCode;
    private String valueEncrypted;
    private String valueIndex;

    protected EmployeeIdentifier() {
    }

    public EmployeeIdentifier(UUID employeeId, String countryCode, String typeCode) {
        this.employeeId = employeeId;
        this.countryCode = countryCode;
        this.typeCode = typeCode;
    }

    public void setValue(String encrypted, String index) {
        valueEncrypted = encrypted;
        valueIndex = index;
    }

    public UUID getEmployeeId() { return employeeId; }
    public String getCountryCode() { return countryCode; }
    public String getTypeCode() { return typeCode; }
    public String getValueEncrypted() { return valueEncrypted; }
    public String getValueIndex() { return valueIndex; }
}

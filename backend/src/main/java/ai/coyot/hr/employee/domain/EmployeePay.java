package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** One period of agreed pay (annual cost to company). The amount is encrypted and never written to the audit log. */
@Audited(value = "Employee pay", hide = {"annualCtcEncrypted"})
@Entity
@Table(name = "employee_pay")
public class EmployeePay extends EmployeeRecord {

    private UUID employeeId;
    private LocalDate validFrom;
    private LocalDate validTo;
    private String annualCtcEncrypted;
    private String currency;
    private String reason;

    protected EmployeePay() {
    }

    public EmployeePay(UUID employeeId, LocalDate validFrom) {
        this.employeeId = employeeId;
        this.validFrom = validFrom;
    }

    public boolean appliesOn(LocalDate day) {
        return !validFrom.isAfter(day) && (validTo == null || !validTo.isBefore(day));
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public void setValidTo(LocalDate value) { validTo = value; }
    public String getAnnualCtcEncrypted() { return annualCtcEncrypted; }
    public void setAnnualCtcEncrypted(String value) { annualCtcEncrypted = value; }
    public String getCurrency() { return currency; }
    public void setCurrency(String value) { currency = value; }
    public String getReason() { return reason; }
    public void setReason(String value) { reason = value; }
}

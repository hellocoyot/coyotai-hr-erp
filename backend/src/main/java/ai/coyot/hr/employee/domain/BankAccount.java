package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A bank account of an employee. Switched off, never deleted; at most one active account takes the salary. */
@Audited(value = "Employee bank account", hide = {"accountEncrypted"})
@Entity
@Table(name = "employee_bank_accounts")
public class BankAccount extends EmployeeRecord {

    private UUID employeeId;
    private String holderName;
    private String bankName;
    private String accountEncrypted;
    private String ifsc;
    private boolean salaryAccount;
    private boolean active = true;

    protected BankAccount() {
    }

    public BankAccount(UUID employeeId) {
        this.employeeId = employeeId;
    }

    public UUID getEmployeeId() { return employeeId; }
    public String getHolderName() { return holderName; }
    public void setHolderName(String value) { holderName = value; }
    public String getBankName() { return bankName; }
    public void setBankName(String value) { bankName = value; }
    public String getAccountEncrypted() { return accountEncrypted; }
    public void setAccountEncrypted(String value) { accountEncrypted = value; }
    public String getIfsc() { return ifsc; }
    public void setIfsc(String value) { ifsc = value; }
    public boolean isSalaryAccount() { return salaryAccount; }
    public void setSalaryAccount(boolean value) { salaryAccount = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

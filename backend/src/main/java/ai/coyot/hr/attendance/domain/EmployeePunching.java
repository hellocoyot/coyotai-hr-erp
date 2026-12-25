package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Whether a person needs to punch, from a date. Without a row they do. */
@Audited("Employee punching")
@Entity
@Table(name = "employee_punching")
public class EmployeePunching extends TimeRecord {

    private UUID employeeId;
    private boolean punchNeeded = true;
    private LocalDate validFrom;

    protected EmployeePunching() {
    }

    public EmployeePunching(UUID employeeId, LocalDate validFrom) {
        this.employeeId = employeeId;
        this.validFrom = validFrom;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getValidFrom() { return validFrom; }
    public boolean isPunchNeeded() { return punchNeeded; }
    public void setPunchNeeded(boolean v) { punchNeeded = v; }
}

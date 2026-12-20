package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** A person's shift from a date; no shift means the branch's default shift from that date. */
@Audited("Employee shift")
@Entity
@Table(name = "employee_shifts")
public class EmployeeShift extends TimeRecord {

    private UUID employeeId;
    private UUID shiftId;
    private LocalDate validFrom;

    protected EmployeeShift() {
    }

    public EmployeeShift(UUID employeeId, LocalDate validFrom) {
        this.employeeId = employeeId;
        this.validFrom = validFrom;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getShiftId() { return shiftId; }
    public void setShiftId(UUID value) { shiftId = value; }
    public LocalDate getValidFrom() { return validFrom; }
}

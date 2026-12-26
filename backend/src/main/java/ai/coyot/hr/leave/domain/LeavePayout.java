package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** How many days of a leave year a person wants paid out at its end, as HR entered it. Switched off, not deleted. */
@Audited("Leave pay-out wish")
@Entity
@Table(name = "leave_payouts")
public class LeavePayout extends LeaveRecord {

    private UUID employeeId;
    private UUID leaveTypeId;
    private LocalDate yearStart;
    private BigDecimal days;
    private boolean active = true;

    protected LeavePayout() {
    }

    public LeavePayout(UUID employeeId, UUID leaveTypeId, LocalDate yearStart) {
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.yearStart = yearStart;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getLeaveTypeId() { return leaveTypeId; }
    public LocalDate getYearStart() { return yearStart; }
    public BigDecimal getDays() { return days; }
    public void setDays(BigDecimal v) { days = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { active = v; }
}

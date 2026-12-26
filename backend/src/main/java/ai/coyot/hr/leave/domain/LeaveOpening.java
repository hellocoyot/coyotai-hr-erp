package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What a person had left of one kind of leave at the end of a day. One for each person and kind; switched off, not deleted. */
@Audited("Leave opening balance")
@Entity
@Table(name = "leave_openings")
public class LeaveOpening extends LeaveRecord {

    private UUID employeeId;
    private UUID leaveTypeId;
    private LocalDate openingDate;
    private BigDecimal days;
    private boolean active = true;

    protected LeaveOpening() {
    }

    public LeaveOpening(UUID employeeId, UUID leaveTypeId) {
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
    }

    public void set(LocalDate date, BigDecimal left) {
        openingDate = date;
        days = left;
        active = true;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getLeaveTypeId() { return leaveTypeId; }
    public LocalDate getOpeningDate() { return openingDate; }
    public BigDecimal getDays() { return days; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { active = v; }
}

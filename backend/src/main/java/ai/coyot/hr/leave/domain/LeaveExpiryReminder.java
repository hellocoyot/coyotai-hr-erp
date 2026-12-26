package ai.coyot.hr.leave.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Remembers that a person was reminded of the days that expire on a date, so it happens only once. */
@Entity
@Table(name = "leave_expiry_reminders")
public class LeaveExpiryReminder extends LeaveRecord {

    private UUID employeeId;
    private UUID leaveTypeId;
    private LocalDate lastDay;

    protected LeaveExpiryReminder() {
    }

    public LeaveExpiryReminder(UUID employeeId, UUID leaveTypeId, LocalDate lastDay) {
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.lastDay = lastDay;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getLeaveTypeId() { return leaveTypeId; }
    public LocalDate getLastDay() { return lastDay; }
}

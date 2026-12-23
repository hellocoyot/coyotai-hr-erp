package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** A month of one legal company, locked or (after an unlock) open again. */
@Audited("Attendance month lock")
@Entity
@Table(name = "attendance_locks")
public class AttendanceLock extends TimeRecord {

    private UUID legalEntityId;
    private LocalDate monthStart;
    private boolean locked;
    private String reason;

    protected AttendanceLock() {
    }

    public AttendanceLock(UUID legalEntityId, LocalDate monthStart) {
        this.legalEntityId = legalEntityId;
        this.monthStart = monthStart;
    }

    public UUID getLegalEntityId() { return legalEntityId; }
    public LocalDate getMonthStart() { return monthStart; }
    public boolean isLocked() { return locked; }
    public void setLocked(boolean v) { locked = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { reason = v; }
}

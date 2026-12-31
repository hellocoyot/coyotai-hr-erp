package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** The day attendance starts for a legal company; empty after HR took the date away. */
@Audited("Attendance start date")
@Entity
@Table(name = "attendance_starts")
public class AttendanceStart extends TimeRecord {

    private UUID legalEntityId;
    private LocalDate startsOn;

    protected AttendanceStart() {
    }

    public AttendanceStart(UUID legalEntityId) {
        this.legalEntityId = legalEntityId;
    }

    public UUID getLegalEntityId() { return legalEntityId; }
    public LocalDate getStartsOn() { return startsOn; }
    public void setStartsOn(LocalDate v) { startsOn = v; }
}

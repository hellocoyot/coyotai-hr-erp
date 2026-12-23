package ai.coyot.hr.attendance.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Remembers that an alert was sent, so it is sent only once per kind, person and day. */
@Entity
@Table(name = "attendance_alerts_sent")
public class AttendanceAlertSent extends TimeRecord {

    public enum Kind { MISSING_IN, MISSING_OUT }

    private UUID employeeId;
    private LocalDate workDate;
    @Enumerated(EnumType.STRING)
    private Kind kind;

    protected AttendanceAlertSent() {
    }

    public AttendanceAlertSent(UUID employeeId, LocalDate workDate, Kind kind) {
        this.employeeId = employeeId;
        this.workDate = workDate;
        this.kind = kind;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getWorkDate() { return workDate; }
    public Kind getKind() { return kind; }
}

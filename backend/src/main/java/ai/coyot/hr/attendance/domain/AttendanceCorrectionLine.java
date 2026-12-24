package ai.coyot.hr.attendance.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.UUID;

/** One punch a correction asks to add, or to cancel. The time is on the branch's clock. */
@Entity
@Table(name = "attendance_correction_lines")
public class AttendanceCorrectionLine extends TimeRecord {

    public enum Action { ADD, REMOVE }

    private UUID correctionId;
    @Enumerated(EnumType.STRING)
    private Action action;
    @Enumerated(EnumType.STRING)
    private Punch.Kind kind;
    private LocalDateTime localAt;
    private UUID punchId;

    protected AttendanceCorrectionLine() {
    }

    public AttendanceCorrectionLine(UUID correctionId, Action action, Punch.Kind kind, LocalDateTime localAt, UUID punchId) {
        this.correctionId = correctionId;
        this.action = action;
        this.kind = kind;
        this.localAt = localAt;
        this.punchId = punchId;
    }

    public UUID getCorrectionId() { return correctionId; }
    public Action getAction() { return action; }
    public Punch.Kind getKind() { return kind; }
    public LocalDateTime getLocalAt() { return localAt; }
    public UUID getPunchId() { return punchId; }
}

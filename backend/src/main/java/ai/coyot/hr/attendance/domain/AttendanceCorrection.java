package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A person's request to put a day right: a correction changes punches, a regularization changes only the result. */
@Audited("Attendance request")
@Entity
@Table(name = "attendance_corrections")
public class AttendanceCorrection extends TimeRecord {

    public enum Type { CORRECTION, REGULARIZATION }

    public enum Effect { REMOVE_MARKS, PRESENT, HALF_DAY }

    /** OPEN covers waiting and sent back; the approval engine says which. */
    public enum Status { OPEN, APPROVED, REJECTED, WITHDRAWN }

    @Column(updatable = false)
    private UUID employeeId;
    @Column(updatable = false)
    private LocalDate workDate;
    @Enumerated(EnumType.STRING)
    private Type type;
    @Enumerated(EnumType.STRING)
    private Effect effect;
    private String reason;
    @Enumerated(EnumType.STRING)
    private Status status = Status.OPEN;
    private UUID approvalRequestId;
    private UUID decidedBy;
    private Instant decidedAt;
    /** Chosen by the approver of {@link Effect#REMOVE_MARKS}: the missed time counts as well. */
    private boolean creditMissedTime;

    protected AttendanceCorrection() {
    }

    public AttendanceCorrection(UUID employeeId, LocalDate workDate) {
        this.employeeId = employeeId;
        this.workDate = workDate;
    }

    public void ask(Type type, Effect effect, String reason) {
        this.type = type;
        this.effect = effect;
        this.reason = reason;
    }

    public void finish(Status status, UUID by, Instant at) {
        this.status = status;
        this.decidedBy = by;
        this.decidedAt = at;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getWorkDate() { return workDate; }
    public Type getType() { return type; }
    public Effect getEffect() { return effect; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public boolean isCreditMissedTime() { return creditMissedTime; }
    public void setCreditMissedTime(boolean v) { creditMissedTime = v; }
    public UUID getApprovalRequestId() { return approvalRequestId; }
    public void setApprovalRequestId(UUID v) { approvalRequestId = v; }
}

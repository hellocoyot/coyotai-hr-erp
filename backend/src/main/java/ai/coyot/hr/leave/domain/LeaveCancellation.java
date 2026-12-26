package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Days of an approved leave to cancel: the person's wish once the leave has begun, or done at once by HR. */
@Audited("Leave cancellation")
@Entity
@Table(name = "leave_cancellations")
public class LeaveCancellation extends LeaveRecord {

    public enum Status { OPEN, APPROVED, REJECTED, WITHDRAWN }

    private UUID requestId;
    private UUID employeeId;
    private LocalDate fromDate;
    private LocalDate toDate;
    private String reason;
    @Enumerated(EnumType.STRING)
    private Status status = Status.OPEN;
    private UUID approvalRequestId;
    private boolean byHr;

    protected LeaveCancellation() {
    }

    public LeaveCancellation(UUID requestId, UUID employeeId, LocalDate fromDate, LocalDate toDate, String reason) {
        this.requestId = requestId;
        this.employeeId = employeeId;
        this.fromDate = fromDate;
        this.toDate = toDate;
        this.reason = reason;
    }

    /** HR cancelled these days at once; nobody has to approve it. */
    public static LeaveCancellation byHr(UUID requestId, UUID employeeId, LocalDate fromDate, LocalDate toDate, String reason) {
        var done = new LeaveCancellation(requestId, employeeId, fromDate, toDate, reason);
        done.byHr = true;
        done.status = Status.APPROVED;
        return done;
    }

    public UUID getRequestId() { return requestId; }
    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getFromDate() { return fromDate; }
    public LocalDate getToDate() { return toDate; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public UUID getApprovalRequestId() { return approvalRequestId; }
    public void setApprovalRequestId(UUID v) { approvalRequestId = v; }
    public boolean isByHr() { return byHr; }
}

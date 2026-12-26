package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Leave a person asked for. Its dates, with what each takes from the balance, are {@link LeaveRequestDay}s. */
@Audited("Leave request")
@Entity
@Table(name = "leave_requests")
public class LeaveRequest extends LeaveRecord {

    /** OPEN: waiting or sent back. CANCELLED: it had been approved. */
    public enum Status { OPEN, APPROVED, REJECTED, WITHDRAWN, CANCELLED }

    private UUID employeeId;
    private UUID leaveTypeId;
    private LocalDate fromDate;
    private LocalDate toDate;
    @Enumerated(EnumType.STRING)
    private LeavePart fromPart;
    @Enumerated(EnumType.STRING)
    private LeavePart toPart;
    private String reason;
    @Enumerated(EnumType.STRING)
    private Status status = Status.OPEN;
    private UUID approvalRequestId;
    private boolean documentNeeded;
    private UUID documentFileId;
    private Instant decidedAt;
    private UUID decidedBy;
    private boolean enteredByHr;
    /** Codes with commas between, for example leave.notice; null when it went past none. */
    private String limitsBroken;

    protected LeaveRequest() {
    }

    public LeaveRequest(UUID employeeId) {
        this.employeeId = employeeId;
    }

    public void ask(UUID type, LocalDate from, LocalDate to, LeavePart startsWith, LeavePart endsWith, String why,
            boolean needsDocument) {
        leaveTypeId = type;
        fromDate = from;
        toDate = to;
        fromPart = startsWith;
        toPart = endsWith;
        reason = why;
        documentNeeded = needsDocument;
    }

    public void finish(Status result, UUID by, Instant at) {
        status = result;
        decidedBy = by;
        decidedAt = at;
    }

    /** HR entered it, so nobody else has to approve it. */
    public void enteredByHr(java.util.List<String> broken) {
        enteredByHr = true;
        limitsBroken = broken.isEmpty() ? null : String.join(",", broken);
    }

    public boolean isEnteredByHr() { return enteredByHr; }

    public java.util.List<String> getLimitsBroken() {
        return limitsBroken == null ? java.util.List.of() : java.util.List.of(limitsBroken.split(","));
    }

    /** Still counts: it holds its days back from the balance, or has taken them. */
    public boolean isLive() {
        return status == Status.OPEN || status == Status.APPROVED;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getLeaveTypeId() { return leaveTypeId; }
    public LocalDate getFromDate() { return fromDate; }
    public LocalDate getToDate() { return toDate; }
    public LeavePart getFromPart() { return fromPart; }
    public LeavePart getToPart() { return toPart; }
    public String getReason() { return reason; }
    public Status getStatus() { return status; }
    public UUID getApprovalRequestId() { return approvalRequestId; }
    public void setApprovalRequestId(UUID v) { approvalRequestId = v; }
    public boolean isDocumentNeeded() { return documentNeeded; }
    public UUID getDocumentFileId() { return documentFileId; }
    public void setDocumentFileId(UUID v) { documentFileId = v; }
}

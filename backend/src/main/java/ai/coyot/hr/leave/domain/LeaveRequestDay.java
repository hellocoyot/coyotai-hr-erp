package ai.coyot.hr.leave.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One date of a leave request and the days it takes: 1, 0.5, or 0 on a day off that does not count. */
@Entity
@Table(name = "leave_request_days")
public class LeaveRequestDay extends LeaveRecord {

    private UUID requestId;
    private UUID employeeId;
    private LocalDate leaveDate;
    @Enumerated(EnumType.STRING)
    private LeavePart part;
    private BigDecimal days;
    /** The kind of leave counted days off when it was asked for; a later change of the policy does not alter it. */
    private boolean offsCount;
    /** A day off between this request and another of the same kind, outside the dates asked for. */
    private boolean gap;
    private boolean cancelled;

    protected LeaveRequestDay() {
    }

    public LeaveRequestDay(UUID requestId, UUID employeeId, LocalDate leaveDate, LeavePart part, BigDecimal days,
            boolean offsCount, boolean gap) {
        this.requestId = requestId;
        this.employeeId = employeeId;
        this.leaveDate = leaveDate;
        this.part = part;
        this.days = days;
        this.offsCount = offsCount;
        this.gap = gap;
    }

    public UUID getRequestId() { return requestId; }
    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getLeaveDate() { return leaveDate; }
    public LeavePart getPart() { return part; }
    public BigDecimal getDays() { return days; }
    public void setDays(BigDecimal v) { days = v; }
    public boolean isOffsCount() { return offsCount; }
    public boolean isGap() { return gap; }
    public boolean isCancelled() { return cancelled; }
    public void cancel() { cancelled = true; }
}

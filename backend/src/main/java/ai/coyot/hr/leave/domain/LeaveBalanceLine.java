package ai.coyot.hr.leave.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One line of a balance. Lines are only added (the database refuses anything else); a balance is their sum. */
@Entity
@Table(name = "leave_balance_lines")
public class LeaveBalanceLine extends LeaveRecord {

    public enum Kind {
        CREDIT, TAKEN, RETURNED, OPENING, ADJUSTMENT, CASE,
        /** Compensatory off: a day worked that counts, found in attendance or entered by HR. */
        EARNED, GIVEN,
        /** In the year that closes: moved to the next year (or a minus taken along), paid as money, or lost. */
        CARRIED_OVER, ENCASHED, LAPSED,
        /** In the next year: what came from the year before, and carried days that were not used in time. */
        CARRIED, EXPIRED;

        /** Written by the year end, which works them out again from all the other lines. */
        public boolean ofYearEnd() {
            return compareTo(CARRIED_OVER) >= 0;
        }

        /** Takes days out of the year that closes. */
        public boolean closes() {
            return this == CARRIED_OVER || this == ENCASHED || this == LAPSED;
        }
    }

    private UUID employeeId;
    private UUID leaveTypeId;
    private LocalDate yearStart;
    private LocalDate lineDate;
    @Enumerated(EnumType.STRING)
    private Kind kind;
    private BigDecimal days;
    private UUID requestId;
    private String note;
    /** Only for days of compensatory off: the last day they can be used. The line's date is the day worked. */
    private LocalDate usableUntil;

    protected LeaveBalanceLine() {
    }

    public LeaveBalanceLine(UUID employeeId, UUID leaveTypeId, LocalDate yearStart, LocalDate lineDate, Kind kind,
            BigDecimal days, UUID requestId) {
        this.employeeId = employeeId;
        this.leaveTypeId = leaveTypeId;
        this.yearStart = yearStart;
        this.lineDate = lineDate;
        this.kind = kind;
        this.days = days;
        this.requestId = requestId;
    }

    public LeaveBalanceLine withNote(String why) {
        note = why;
        return this;
    }

    public LeaveBalanceLine usableUntil(LocalDate lastDay) {
        usableUntil = lastDay;
        return this;
    }

    public LocalDate getUsableUntil() { return usableUntil; }
    public String getNote() { return note; }
    public UUID getEmployeeId() { return employeeId; }
    public UUID getLeaveTypeId() { return leaveTypeId; }
    public LocalDate getYearStart() { return yearStart; }
    public LocalDate getLineDate() { return lineDate; }
    public Kind getKind() { return kind; }
    public BigDecimal getDays() { return days; }
    public UUID getRequestId() { return requestId; }
}

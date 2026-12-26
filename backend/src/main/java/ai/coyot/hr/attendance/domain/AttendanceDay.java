package ai.coyot.hr.attendance.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The calculated result for one person on one day. Rebuilt from punches, shift and calendar whenever they change. */
@Entity
@Table(name = "attendance_days")
public class AttendanceDay extends TimeRecord {

    public enum Status { PRESENT, HALF_DAY, ABSENT, WEEKLY_OFF, HOLIDAY, MISSING_PUNCH, NO_SHIFT, NOT_EMPLOYED, IN_PROGRESS,
        ON_LEAVE, UNPAID_LEAVE }

    public enum OvertimeStatus { NONE, PENDING, APPROVED, REJECTED }

    private UUID employeeId;
    private LocalDate workDate;
    private UUID locationId;
    private UUID shiftId;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Status status;
    private int workedMinutes;
    private int lateMinutes;
    private int earlyMinutes;
    private int overtimeMinutes;
    /** Missed time that an approver credited; never part of the worked minutes. */
    private int creditMinutes;
    /** Overtime worked beyond the company's daily limit; shown, not counted. */
    private int overLimitMinutes;
    /** The length of a duty that began on this day and was longer than the company's warning; else 0. */
    private int longDutyMinutes;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private OvertimeStatus overtimeStatus = OvertimeStatus.NONE;
    private UUID overtimeRequestId;
    private boolean workedOnOffDay;
    /** The approval of work on a weekly off or holiday. NONE: not needed, or nothing to approve (yet). */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private OvertimeStatus dayOffStatus = OvertimeStatus.NONE;
    private UUID dayOffRequestId;
    /** Approved leave on this day: 0, 0.5 or 1 of each. */
    private BigDecimal paidLeaveDays = BigDecimal.ZERO;
    private BigDecimal unpaidLeaveDays = BigDecimal.ZERO;
    private Instant firstIn;
    private Instant lastOut;
    private Instant calculatedAt;
    private String markedAbsentReason;

    protected AttendanceDay() {
    }

    public AttendanceDay(UUID employeeId, LocalDate workDate) {
        this.employeeId = employeeId;
        this.workDate = workDate;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getWorkDate() { return workDate; }
    public UUID getLocationId() { return locationId; }
    public void setLocationId(UUID v) { locationId = v; }
    public UUID getShiftId() { return shiftId; }
    public void setShiftId(UUID v) { shiftId = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public int getWorkedMinutes() { return workedMinutes; }
    public void setWorkedMinutes(int v) { workedMinutes = v; }
    public int getLateMinutes() { return lateMinutes; }
    public void setLateMinutes(int v) { lateMinutes = v; }
    public int getEarlyMinutes() { return earlyMinutes; }
    public void setEarlyMinutes(int v) { earlyMinutes = v; }
    public int getOvertimeMinutes() { return overtimeMinutes; }
    public void setOvertimeMinutes(int v) { overtimeMinutes = v; }
    public int getCreditMinutes() { return creditMinutes; }
    public void setCreditMinutes(int v) { creditMinutes = v; }
    public int getOverLimitMinutes() { return overLimitMinutes; }
    public void setOverLimitMinutes(int v) { overLimitMinutes = v; }
    public int getLongDutyMinutes() { return longDutyMinutes; }
    public void setLongDutyMinutes(int v) { longDutyMinutes = v; }
    public OvertimeStatus getOvertimeStatus() { return overtimeStatus; }
    public void setOvertimeStatus(OvertimeStatus v) { overtimeStatus = v; }
    public UUID getOvertimeRequestId() { return overtimeRequestId; }
    public void setOvertimeRequestId(UUID v) { overtimeRequestId = v; }
    public boolean isWorkedOnOffDay() { return workedOnOffDay; }
    public void setWorkedOnOffDay(boolean v) { workedOnOffDay = v; }
    public OvertimeStatus getDayOffStatus() { return dayOffStatus; }
    public void setDayOffStatus(OvertimeStatus v) { dayOffStatus = v; }
    public UUID getDayOffRequestId() { return dayOffRequestId; }
    public void setDayOffRequestId(UUID v) { dayOffRequestId = v; }
    public BigDecimal getPaidLeaveDays() { return paidLeaveDays; }
    public void setPaidLeaveDays(BigDecimal v) { paidLeaveDays = v; }
    public BigDecimal getUnpaidLeaveDays() { return unpaidLeaveDays; }
    public void setUnpaidLeaveDays(BigDecimal v) { unpaidLeaveDays = v; }
    public Instant getFirstIn() { return firstIn; }
    public void setFirstIn(Instant v) { firstIn = v; }
    public Instant getLastOut() { return lastOut; }
    public void setLastOut(Instant v) { lastOut = v; }
    public Instant getCalculatedAt() { return calculatedAt; }
    public void setCalculatedAt(Instant v) { calculatedAt = v; }
    public String getMarkedAbsentReason() { return markedAbsentReason; }
    public void setMarkedAbsentReason(String v) { markedAbsentReason = v; }
}

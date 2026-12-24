package ai.coyot.hr.attendance.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The calculated result for one person on one day. Rebuilt from punches, shift and calendar whenever they change. */
@Entity
@Table(name = "attendance_days")
public class AttendanceDay extends TimeRecord {

    public enum Status { PRESENT, HALF_DAY, ABSENT, WEEKLY_OFF, HOLIDAY, MISSING_PUNCH, NO_SHIFT, NOT_EMPLOYED, IN_PROGRESS }

    public enum OvertimeStatus { NONE, PENDING, APPROVED, REJECTED }

    /** What work on a weekly off or holiday earns. */
    public enum Reward { NONE, PAY, DAY_OFF }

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
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private OvertimeStatus overtimeStatus = OvertimeStatus.NONE;
    private UUID overtimeRequestId;
    private boolean workedOnOffDay;
    private Instant firstIn;
    private Instant lastOut;
    private Instant calculatedAt;
    private String markedAbsentReason;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Reward reward = Reward.NONE;
    private java.math.BigDecimal rewardDays = java.math.BigDecimal.ZERO;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private OvertimeStatus rewardStatus = OvertimeStatus.NONE;
    private UUID rewardRequestId;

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
    public OvertimeStatus getOvertimeStatus() { return overtimeStatus; }
    public void setOvertimeStatus(OvertimeStatus v) { overtimeStatus = v; }
    public UUID getOvertimeRequestId() { return overtimeRequestId; }
    public void setOvertimeRequestId(UUID v) { overtimeRequestId = v; }
    public boolean isWorkedOnOffDay() { return workedOnOffDay; }
    public void setWorkedOnOffDay(boolean v) { workedOnOffDay = v; }
    public Instant getFirstIn() { return firstIn; }
    public void setFirstIn(Instant v) { firstIn = v; }
    public Instant getLastOut() { return lastOut; }
    public void setLastOut(Instant v) { lastOut = v; }
    public Instant getCalculatedAt() { return calculatedAt; }
    public void setCalculatedAt(Instant v) { calculatedAt = v; }
    public String getMarkedAbsentReason() { return markedAbsentReason; }
    public void setMarkedAbsentReason(String v) { markedAbsentReason = v; }
    public Reward getReward() { return reward; }
    public void setReward(Reward v) { reward = v; }
    public java.math.BigDecimal getRewardDays() { return rewardDays; }
    public void setRewardDays(java.math.BigDecimal v) { rewardDays = v; }
    public OvertimeStatus getRewardStatus() { return rewardStatus; }
    public void setRewardStatus(OvertimeStatus v) { rewardStatus = v; }
    public UUID getRewardRequestId() { return rewardRequestId; }
    public void setRewardRequestId(UUID v) { rewardRequestId = v; }
}

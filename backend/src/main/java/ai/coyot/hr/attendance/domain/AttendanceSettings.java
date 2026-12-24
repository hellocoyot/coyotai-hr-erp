package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** The company's overtime rules and alert timings (one row per company; none yet means the defaults). */
@Audited("Attendance rules")
@Entity
@Table(name = "attendance_settings")
public class AttendanceSettings extends TimeRecord {

    private int overtimeMinMinutes = 30;
    private int overtimeDailyLimitMinutes = 240;
    private boolean overtimeNeedsApproval = true;
    private BigDecimal overtimeRateWorking = new BigDecimal("1.50");
    private BigDecimal overtimeRateOffDay = new BigDecimal("2.00");
    private int missingInAlertMinutes = 30;
    private int missingOutAlertMinutes = 60;
    /** 0 means no limit. */
    private int correctionMonthlyLimit;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private AttendanceDay.Reward weeklyOffReward = AttendanceDay.Reward.NONE;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private AttendanceDay.Reward holidayReward = AttendanceDay.Reward.NONE;
    /** A changed choice applies to days worked from this day. */
    private java.time.LocalDate weeklyOffRewardFrom;
    private java.time.LocalDate holidayRewardFrom;
    private boolean offDayNeedsApproval = true;

    public int getOvertimeMinMinutes() { return overtimeMinMinutes; }
    public void setOvertimeMinMinutes(int v) { overtimeMinMinutes = v; }
    public int getOvertimeDailyLimitMinutes() { return overtimeDailyLimitMinutes; }
    public void setOvertimeDailyLimitMinutes(int v) { overtimeDailyLimitMinutes = v; }
    public boolean isOvertimeNeedsApproval() { return overtimeNeedsApproval; }
    public void setOvertimeNeedsApproval(boolean v) { overtimeNeedsApproval = v; }
    public BigDecimal getOvertimeRateWorking() { return overtimeRateWorking; }
    public void setOvertimeRateWorking(BigDecimal v) { overtimeRateWorking = v; }
    public BigDecimal getOvertimeRateOffDay() { return overtimeRateOffDay; }
    public void setOvertimeRateOffDay(BigDecimal v) { overtimeRateOffDay = v; }
    public int getMissingInAlertMinutes() { return missingInAlertMinutes; }
    public void setMissingInAlertMinutes(int v) { missingInAlertMinutes = v; }
    public int getMissingOutAlertMinutes() { return missingOutAlertMinutes; }
    public void setMissingOutAlertMinutes(int v) { missingOutAlertMinutes = v; }
    public int getCorrectionMonthlyLimit() { return correctionMonthlyLimit; }
    public void setCorrectionMonthlyLimit(int v) { correctionMonthlyLimit = v; }
    public AttendanceDay.Reward getWeeklyOffReward() { return weeklyOffReward; }
    public void setWeeklyOffReward(AttendanceDay.Reward v) { weeklyOffReward = v; }
    public AttendanceDay.Reward getHolidayReward() { return holidayReward; }
    public void setHolidayReward(AttendanceDay.Reward v) { holidayReward = v; }
    public java.time.LocalDate getWeeklyOffRewardFrom() { return weeklyOffRewardFrom; }
    public void setWeeklyOffRewardFrom(java.time.LocalDate v) { weeklyOffRewardFrom = v; }
    public java.time.LocalDate getHolidayRewardFrom() { return holidayRewardFrom; }
    public void setHolidayRewardFrom(java.time.LocalDate v) { holidayRewardFrom = v; }
    public boolean isOffDayNeedsApproval() { return offDayNeedsApproval; }
    public void setOffDayNeedsApproval(boolean v) { offDayNeedsApproval = v; }
}

package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** The company's overtime and day-off rules and alert timings (one row per company; none yet means the defaults). */
@Audited("Attendance rules")
@Entity
@Table(name = "attendance_settings")
public class AttendanceSettings extends TimeRecord {

    private int overtimeMinMinutes = 30;
    private int overtimeDailyLimitMinutes = 240;
    private boolean overtimeNeedsApproval = true;
    private BigDecimal overtimeRateWorking = new BigDecimal("1.50");
    private boolean dayOffNeedsApproval = true;
    /** Whether people can be given extra shifts, how those count, and whether the daily overtime limit holds for them. */
    private boolean extraShifts;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private ExtraShift.CountsAs extraShiftCounts = ExtraShift.CountsAs.OVERTIME;
    private boolean extraShiftLimited;
    /** HR is warned of a duty longer than this; 0 means never. */
    private int longDutyMinutes = 720;
    /** The employee must accept extra work; false: they only get a message. */
    private boolean extraWorkAnswer = true;
    /** Minutes late are taken off planned overtime; false: it counts in full. */
    private boolean overtimeLateFirst;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private ExtraShift.Benefit weeklyOffBenefit = ExtraShift.Benefit.COMP_OFF;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private ExtraShift.Benefit holidayBenefit = ExtraShift.Benefit.COMP_OFF;
    private int missingInAlertMinutes = 30;
    private int missingOutAlertMinutes = 60;
    /** 0 means no limit. */
    private int correctionMonthlyLimit;

    public int getOvertimeMinMinutes() { return overtimeMinMinutes; }
    public void setOvertimeMinMinutes(int v) { overtimeMinMinutes = v; }
    public int getOvertimeDailyLimitMinutes() { return overtimeDailyLimitMinutes; }
    public void setOvertimeDailyLimitMinutes(int v) { overtimeDailyLimitMinutes = v; }
    public boolean isOvertimeNeedsApproval() { return overtimeNeedsApproval; }
    public void setOvertimeNeedsApproval(boolean v) { overtimeNeedsApproval = v; }
    public BigDecimal getOvertimeRateWorking() { return overtimeRateWorking; }
    public void setOvertimeRateWorking(BigDecimal v) { overtimeRateWorking = v; }
    public boolean isDayOffNeedsApproval() { return dayOffNeedsApproval; }
    public void setDayOffNeedsApproval(boolean v) { dayOffNeedsApproval = v; }
    public boolean isExtraShifts() { return extraShifts; }
    public void setExtraShifts(boolean v) { extraShifts = v; }
    public ExtraShift.CountsAs getExtraShiftCounts() { return extraShiftCounts; }
    public void setExtraShiftCounts(ExtraShift.CountsAs v) { extraShiftCounts = v; }
    public boolean isExtraShiftLimited() { return extraShiftLimited; }
    public void setExtraShiftLimited(boolean v) { extraShiftLimited = v; }
    public int getLongDutyMinutes() { return longDutyMinutes; }
    public void setLongDutyMinutes(int v) { longDutyMinutes = v; }
    public boolean isExtraWorkAnswer() { return extraWorkAnswer; }
    public void setExtraWorkAnswer(boolean v) { extraWorkAnswer = v; }
    public boolean isOvertimeLateFirst() { return overtimeLateFirst; }
    public void setOvertimeLateFirst(boolean v) { overtimeLateFirst = v; }
    public ExtraShift.Benefit getWeeklyOffBenefit() { return weeklyOffBenefit; }
    public void setWeeklyOffBenefit(ExtraShift.Benefit v) { weeklyOffBenefit = v; }
    public ExtraShift.Benefit getHolidayBenefit() { return holidayBenefit; }
    public void setHolidayBenefit(ExtraShift.Benefit v) { holidayBenefit = v; }
    public int getMissingInAlertMinutes() { return missingInAlertMinutes; }
    public void setMissingInAlertMinutes(int v) { missingInAlertMinutes = v; }
    public int getMissingOutAlertMinutes() { return missingOutAlertMinutes; }
    public void setMissingOutAlertMinutes(int v) { missingOutAlertMinutes = v; }
    public int getCorrectionMonthlyLimit() { return correctionMonthlyLimit; }
    public void setCorrectionMonthlyLimit(int v) { correctionMonthlyLimit = v; }
}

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
}

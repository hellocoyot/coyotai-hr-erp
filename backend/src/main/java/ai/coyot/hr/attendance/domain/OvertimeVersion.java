package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** The overtime rules from {@code validFrom} on. The latest version up to a day is the one that day uses. */
@Audited("Overtime rules")
@Entity
@Table(name = "attendance_rule_versions")
public class OvertimeVersion extends TimeRecord {

    private LocalDate validFrom;
    private int overtimeMinMinutes;
    private int overtimeDailyLimitMinutes;
    private boolean overtimeNeedsApproval;
    private BigDecimal overtimeRateWorking;
    private BigDecimal overtimeRateOffDay;

    protected OvertimeVersion() {
    }

    public OvertimeVersion(LocalDate validFrom) {
        this.validFrom = validFrom;
    }

    /** Takes the overtime rules of the settings as they are now. */
    public void copy(AttendanceSettings s) {
        overtimeMinMinutes = s.getOvertimeMinMinutes();
        overtimeDailyLimitMinutes = s.getOvertimeDailyLimitMinutes();
        overtimeNeedsApproval = s.isOvertimeNeedsApproval();
        overtimeRateWorking = s.getOvertimeRateWorking();
        overtimeRateOffDay = s.getOvertimeRateOffDay();
    }

    public LocalDate getValidFrom() { return validFrom; }
    public int getOvertimeMinMinutes() { return overtimeMinMinutes; }
    public int getOvertimeDailyLimitMinutes() { return overtimeDailyLimitMinutes; }
    public boolean isOvertimeNeedsApproval() { return overtimeNeedsApproval; }
}

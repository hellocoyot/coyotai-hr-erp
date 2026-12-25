package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** The overtime, day-off, extra-shift and long-duty rules from {@code validFrom} on. The latest version up to a day is the one that day uses. */
@Audited("Overtime rules")
@Entity
@Table(name = "attendance_rule_versions")
public class OvertimeVersion extends TimeRecord {

    private LocalDate validFrom;
    private int overtimeMinMinutes;
    private int overtimeDailyLimitMinutes;
    private boolean overtimeNeedsApproval;
    private BigDecimal overtimeRateWorking;
    private boolean dayOffNeedsApproval;
    private boolean extraShifts;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private ExtraShift.CountsAs extraShiftCounts;
    private boolean extraShiftLimited;
    private int longDutyMinutes;

    protected OvertimeVersion() {
    }

    public OvertimeVersion(LocalDate validFrom) {
        this.validFrom = validFrom;
    }

    /** Takes these rules of the settings as they are now. */
    public void copy(AttendanceSettings s) {
        overtimeMinMinutes = s.getOvertimeMinMinutes();
        overtimeDailyLimitMinutes = s.getOvertimeDailyLimitMinutes();
        overtimeNeedsApproval = s.isOvertimeNeedsApproval();
        overtimeRateWorking = s.getOvertimeRateWorking();
        dayOffNeedsApproval = s.isDayOffNeedsApproval();
        extraShifts = s.isExtraShifts();
        extraShiftCounts = s.getExtraShiftCounts();
        extraShiftLimited = s.isExtraShiftLimited();
        longDutyMinutes = s.getLongDutyMinutes();
    }

    public LocalDate getValidFrom() { return validFrom; }
    public int getOvertimeMinMinutes() { return overtimeMinMinutes; }
    public int getOvertimeDailyLimitMinutes() { return overtimeDailyLimitMinutes; }
    public boolean isOvertimeNeedsApproval() { return overtimeNeedsApproval; }
    public boolean isDayOffNeedsApproval() { return dayOffNeedsApproval; }
    public boolean isExtraShifts() { return extraShifts; }
    public ExtraShift.CountsAs getExtraShiftCounts() { return extraShiftCounts; }
    public boolean isExtraShiftLimited() { return extraShiftLimited; }
    public int getLongDutyMinutes() { return longDutyMinutes; }
}

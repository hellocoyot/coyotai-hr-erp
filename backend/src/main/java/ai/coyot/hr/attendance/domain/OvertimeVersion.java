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
    private boolean extraWorkAnswer = true;
    private boolean overtimeLateFirst;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private ExtraShift.Benefit weeklyOffBenefit = ExtraShift.Benefit.COMP_OFF;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private ExtraShift.Benefit holidayBenefit = ExtraShift.Benefit.COMP_OFF;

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
        extraWorkAnswer = s.isExtraWorkAnswer();
        overtimeLateFirst = s.isOvertimeLateFirst();
        weeklyOffBenefit = s.getWeeklyOffBenefit();
        holidayBenefit = s.getHolidayBenefit();
    }

    /** Whether these are the same rules, from whatever day. */
    public boolean sameRules(OvertimeVersion o) {
        return overtimeMinMinutes == o.overtimeMinMinutes && overtimeDailyLimitMinutes == o.overtimeDailyLimitMinutes
                && overtimeNeedsApproval == o.overtimeNeedsApproval && overtimeRateWorking.compareTo(o.overtimeRateWorking) == 0
                && dayOffNeedsApproval == o.dayOffNeedsApproval && extraShifts == o.extraShifts && extraShiftCounts == o.extraShiftCounts
                && extraShiftLimited == o.extraShiftLimited && longDutyMinutes == o.longDutyMinutes && extraWorkAnswer == o.extraWorkAnswer
                && overtimeLateFirst == o.overtimeLateFirst && weeklyOffBenefit == o.weeklyOffBenefit && holidayBenefit == o.holidayBenefit;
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
    public boolean isExtraWorkAnswer() { return extraWorkAnswer; }
    public boolean isOvertimeLateFirst() { return overtimeLateFirst; }
    public ExtraShift.Benefit getWeeklyOffBenefit() { return weeklyOffBenefit; }
    public ExtraShift.Benefit getHolidayBenefit() { return holidayBenefit; }
}

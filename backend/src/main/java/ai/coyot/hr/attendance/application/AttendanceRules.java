package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceSettings;
import ai.coyot.hr.attendance.domain.OvertimeVersion;
import ai.coyot.hr.attendance.domain.ShiftVersion;
import ai.coyot.hr.attendance.infrastructure.OvertimeVersionRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.attendance.infrastructure.AttendanceSettingsRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Setup → Attendance rules: overtime limits and rates, approval of work on days off, and when the missing-punch alerts go out. */
@Service
public class AttendanceRules {

    /** The day this approval was built (owner, 2026-12-25). Work on earlier days off earns without it. */
    static final LocalDate DAY_OFF_APPROVAL_FROM = LocalDate.of(2026, 12, 25);

    /** The day extra shifts and the long-duty warning were built (owner, 2026-12-25). Earlier days have neither. */
    static final LocalDate EXTRA_SHIFTS_FROM = LocalDate.of(2026, 12, 25);

    /** A warning below this many hours would mark ordinary days; above it, nothing. */
    static final int LONG_DUTY_LEAST = 4 * 60;
    static final int LONG_DUTY_MOST = 48 * 60;

    @Schema(name = "AttendanceRulesView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeMinMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeDailyLimitMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean overtimeNeedsApproval,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal overtimeRateWorking,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int missingInAlertMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int missingOutAlertMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int correctionMonthlyLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean dayOffNeedsApproval,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean extraShifts,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.CountsAs extraShiftCounts,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean extraShiftLimited,
            /** 0: no warning. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int longDutyMinutes,
            /** The employee must accept extra work; false: they only get a message. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean extraWorkAnswer,
            /** Minutes late are taken off planned overtime. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean overtimeLateFirst,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.Benefit weeklyOffBenefit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExtraShift.Benefit holidayBenefit) {
    }

    public record Details(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            BigDecimal overtimeRateWorking, int missingInAlertMinutes,
            int missingOutAlertMinutes, Long version, Integer correctionMonthlyLimit,
            Boolean dayOffNeedsApproval, LocalDate rulesFrom, Boolean extraShifts, ExtraShift.CountsAs extraShiftCounts,
            Boolean extraShiftLimited, Integer longDutyMinutes, Boolean extraWorkAnswer, Boolean overtimeLateFirst,
            ExtraShift.Benefit weeklyOffBenefit, ExtraShift.Benefit holidayBenefit) {
    }

    /** What the calculation of one day needs from these rules. */
    record DayRules(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            boolean dayOffNeedsApproval, boolean extraShifts, ExtraShift.CountsAs extraShiftCounts, boolean extraShiftLimited,
            int longDutyMinutes, boolean extraWorkAnswer, boolean overtimeLateFirst, ExtraShift.Benefit weeklyOffBenefit,
            ExtraShift.Benefit holidayBenefit) {
    }

    private final AttendanceSettingsRepository settings;
    private final TransactionTemplate transaction;
    private final Clock clock;

    private final OvertimeVersionRepository versions;
    private final ExtraShiftRepository extraShifts;
    private final ObjectProvider<AttendanceLocks> locks;
    private final ObjectProvider<DailyAttendance> daily;
    private final PeopleLookup people;
    private final OrganizationLookup organization;

    AttendanceRules(AttendanceSettingsRepository settings, OvertimeVersionRepository versions,
            ExtraShiftRepository extraShifts,
            ObjectProvider<AttendanceLocks> locks, ObjectProvider<DailyAttendance> daily, PeopleLookup people,
            OrganizationLookup organization, TransactionTemplate transaction, Clock clock) {
        this.versions = versions;
        this.extraShifts = extraShifts;
        this.locks = locks;
        this.daily = daily;
        this.people = people;
        this.organization = organization;
        this.settings = settings;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The company's rules, or the defaults when it has never saved any. For services; no permission check. */
    AttendanceSettings current() {
        return settings.findAll().stream().findFirst().orElseGet(AttendanceSettings::new);
    }

    /** The rules of each day: the latest dated version up to then, else the rules as they are now. */
    Function<LocalDate, DayRules> byDay() {
        var s = current();
        var now = new DayRules(s.getOvertimeMinMinutes(), s.getOvertimeDailyLimitMinutes(), s.isOvertimeNeedsApproval(),
                s.isDayOffNeedsApproval(), s.isExtraShifts(), s.getExtraShiftCounts(), s.isExtraShiftLimited(), s.getLongDutyMinutes(),
                s.isExtraWorkAnswer(), s.isOvertimeLateFirst(), s.getWeeklyOffBenefit(), s.getHolidayBenefit());
        var dated = versions.findAllByOrderByValidFromAsc();
        return date -> {
            var rules = dated.stream().filter(v -> !v.getValidFrom().isAfter(date)).reduce((a, b) -> b)
                    .map(v -> new DayRules(v.getOvertimeMinMinutes(), v.getOvertimeDailyLimitMinutes(),
                            v.isOvertimeNeedsApproval(), v.isDayOffNeedsApproval(), v.isExtraShifts(), v.getExtraShiftCounts(),
                            v.isExtraShiftLimited(), v.getLongDutyMinutes(), v.isExtraWorkAnswer(), v.isOvertimeLateFirst(),
                            v.getWeeklyOffBenefit(), v.getHolidayBenefit()))
                    .orElse(now);
            return date.isBefore(DAY_OFF_APPROVAL_FROM) ? new DayRules(rules.overtimeMinMinutes(),
                    rules.overtimeDailyLimitMinutes(), rules.overtimeNeedsApproval(), false,
                    false, rules.extraShiftCounts(), rules.extraShiftLimited(), 0,
                    rules.extraWorkAnswer(), rules.overtimeLateFirst(), rules.weeklyOffBenefit(), rules.holidayBenefit()) : rules;
        };
    }

    public View get() {
        TenantContext.require(Permission.ATTENDANCE_SETUP);
        return transaction.execute(tx -> {
            var s = current();
            return view(s, s.getVersion() == null ? -1 : s.getVersion());
        });
    }

    public void save(Details d) {
        var scope = TenantContext.require(Permission.ATTENDANCE_SETUP);
        if (d.overtimeMinMinutes() < 0 || d.overtimeMinMinutes() > 600) {
            throw new AttendanceException("rules.overtime-min");
        }
        if (d.overtimeDailyLimitMinutes() < 30 || d.overtimeDailyLimitMinutes() > 960
                || d.overtimeDailyLimitMinutes() < d.overtimeMinMinutes()) {
            throw new AttendanceException("rules.overtime-limit");
        }
        if (!rate(d.overtimeRateWorking())) {
            throw new AttendanceException("rules.rate");
        }
        if (d.missingInAlertMinutes() < 5 || d.missingInAlertMinutes() > 480 || d.missingOutAlertMinutes() < 5
                || d.missingOutAlertMinutes() > 480) {
            throw new AttendanceException("rules.alert");
        }
        if (d.correctionMonthlyLimit() != null && (d.correctionMonthlyLimit() < 0 || d.correctionMonthlyLimit() > 100)) {
            throw new AttendanceException("rules.limit");
        }
        if (d.longDutyMinutes() != null && d.longDutyMinutes() != 0
                && (d.longDutyMinutes() < LONG_DUTY_LEAST || d.longDutyMinutes() > LONG_DUTY_MOST)) {
            throw new AttendanceException("rules.long-duty");
        }
        transaction.executeWithoutResult(tx -> {
            var s = settings.findAll().stream().findFirst().orElse(null);
            if (s == null) {
                s = new AttendanceSettings();
            } else if (d.version() == null || !s.getVersion().equals(d.version())) {
                throw new AttendanceException("record.changed");
            }
            var working = d.overtimeRateWorking().setScale(2, java.math.RoundingMode.HALF_UP);
            var dayOffApproval = d.dayOffNeedsApproval() == null ? s.isDayOffNeedsApproval() : d.dayOffNeedsApproval();
            var extra = d.extraShifts() == null ? s.isExtraShifts() : d.extraShifts();
            var counts = d.extraShiftCounts() == null ? s.getExtraShiftCounts() : d.extraShiftCounts();
            var limited = d.extraShiftLimited() == null ? s.isExtraShiftLimited() : d.extraShiftLimited();
            var longDuty = d.longDutyMinutes() == null ? s.getLongDutyMinutes() : d.longDutyMinutes();
            var answer = d.extraWorkAnswer() == null ? s.isExtraWorkAnswer() : d.extraWorkAnswer();
            var lateFirst = d.overtimeLateFirst() == null ? s.isOvertimeLateFirst() : d.overtimeLateFirst();
            var weeklyOff = d.weeklyOffBenefit() == null ? s.getWeeklyOffBenefit() : d.weeklyOffBenefit();
            var holiday = d.holidayBenefit() == null ? s.getHolidayBenefit() : d.holidayBenefit();
            var rulesChanged = s.isExtraWorkAnswer() != answer || s.isOvertimeLateFirst() != lateFirst
                    || s.getWeeklyOffBenefit() != weeklyOff || s.getHolidayBenefit() != holiday || s.isExtraShifts() != extra || s.getExtraShiftCounts() != counts || s.isExtraShiftLimited() != limited
                    || s.getLongDutyMinutes() != longDuty
                    || s.isDayOffNeedsApproval() != dayOffApproval
                    || s.getOvertimeMinMinutes() != d.overtimeMinMinutes()
                    || s.getOvertimeDailyLimitMinutes() != d.overtimeDailyLimitMinutes()
                    || s.isOvertimeNeedsApproval() != d.overtimeNeedsApproval()
                    || s.getOvertimeRateWorking().compareTo(working) != 0;
            var from = d.rulesFrom() != null ? d.rulesFrom() : organization.today(clock.instant());
            if (!rulesChanged && d.rulesFrom() != null) {
                // The same rules, but from another day: they count there too when other rules hold on that day now.
                var asNow = new OvertimeVersion(from);
                asNow.copy(s);
                rulesChanged = versions.findAllByOrderByValidFromAsc().stream().filter(v -> !v.getValidFrom().isAfter(from))
                        .reduce((a, b) -> b).filter(v -> !v.sameRules(asNow)).isPresent();
            }
            OvertimeVersion changedVersion = null;
            if (rulesChanged) {
                if (locks.getObject().anyLocked(from)) {
                    throw new AttendanceException("month.locked");
                }
                if (s.isExtraShifts() && !extra && extraShifts.anyExtraShiftSince(from)) {
                    throw new AttendanceException("rules.extra-in-use");
                }
                var dated = versions.findAllByOrderByValidFromAsc();
                if (dated.isEmpty()) { // keep the rules that applied until now for the days before
                    var base = new OvertimeVersion(ShiftVersion.BEGINNING);
                    base.copy(s);
                    base.touch(scope.userId(), clock.instant());
                    versions.save(base);
                }
                changedVersion = dated.stream().filter(v -> v.getValidFrom().equals(from)).findFirst()
                        .orElseGet(() -> new OvertimeVersion(from));
            }
            s.setOvertimeMinMinutes(d.overtimeMinMinutes());
            s.setOvertimeDailyLimitMinutes(d.overtimeDailyLimitMinutes());
            s.setOvertimeNeedsApproval(d.overtimeNeedsApproval());
            s.setOvertimeRateWorking(working);
            s.setDayOffNeedsApproval(dayOffApproval);
            s.setExtraShifts(extra);
            s.setExtraShiftCounts(counts);
            s.setExtraShiftLimited(limited);
            s.setLongDutyMinutes(longDuty);
            s.setExtraWorkAnswer(answer);
            s.setOvertimeLateFirst(lateFirst);
            s.setWeeklyOffBenefit(weeklyOff);
            s.setHolidayBenefit(holiday);
            var version = changedVersion;
            if (version != null) {
                version.copy(s);
                version.touch(scope.userId(), clock.instant());
                versions.save(version);
            }
            s.setMissingInAlertMinutes(d.missingInAlertMinutes());
            s.setMissingOutAlertMinutes(d.missingOutAlertMinutes());
            if (d.correctionMonthlyLimit() != null) {
                s.setCorrectionMonthlyLimit(d.correctionMonthlyLimit());
            }
            s.touch(scope.userId(), clock.instant());
            settings.saveAndFlush(s);
            if (version != null) {
                versions.flush();
                people.allEmployeeIds().forEach(id -> daily.getObject().recalculateFrom(id, from));
            }
        });
    }

    private static boolean rate(BigDecimal r) {
        return r != null && r.compareTo(BigDecimal.ONE) >= 0 && r.compareTo(new BigDecimal("5")) <= 0;
    }

    private static View view(AttendanceSettings s, long version) {
        return new View(s.getOvertimeMinMinutes(), s.getOvertimeDailyLimitMinutes(), s.isOvertimeNeedsApproval(),
                s.getOvertimeRateWorking(), s.getMissingInAlertMinutes(),
                s.getMissingOutAlertMinutes(), version, s.getCorrectionMonthlyLimit(),
                s.isDayOffNeedsApproval(), s.isExtraShifts(), s.getExtraShiftCounts(), s.isExtraShiftLimited(), s.getLongDutyMinutes(),
                s.isExtraWorkAnswer(), s.isOvertimeLateFirst(), s.getWeeklyOffBenefit(), s.getHolidayBenefit());
    }
}

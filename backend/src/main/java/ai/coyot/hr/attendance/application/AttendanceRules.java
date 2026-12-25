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
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean dayOffNeedsApproval) {
    }

    public record Details(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            BigDecimal overtimeRateWorking, int missingInAlertMinutes,
            int missingOutAlertMinutes, Long version, Integer correctionMonthlyLimit,
            Boolean dayOffNeedsApproval, LocalDate rulesFrom) {
    }

    /** What the calculation of one day needs from these rules. */
    record DayRules(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            boolean dayOffNeedsApproval) {
    }

    private final AttendanceSettingsRepository settings;
    private final TransactionTemplate transaction;
    private final Clock clock;

    private final OvertimeVersionRepository versions;
    private final ObjectProvider<AttendanceLocks> locks;
    private final ObjectProvider<DailyAttendance> daily;
    private final PeopleLookup people;
    private final OrganizationLookup organization;

    AttendanceRules(AttendanceSettingsRepository settings, OvertimeVersionRepository versions,
            ObjectProvider<AttendanceLocks> locks, ObjectProvider<DailyAttendance> daily, PeopleLookup people,
            OrganizationLookup organization, TransactionTemplate transaction, Clock clock) {
        this.versions = versions;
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
                s.isDayOffNeedsApproval());
        var dated = versions.findAllByOrderByValidFromAsc();
        return date -> {
            var rules = dated.stream().filter(v -> !v.getValidFrom().isAfter(date)).reduce((a, b) -> b)
                    .map(v -> new DayRules(v.getOvertimeMinMinutes(), v.getOvertimeDailyLimitMinutes(),
                            v.isOvertimeNeedsApproval(), v.isDayOffNeedsApproval()))
                    .orElse(now);
            return date.isBefore(DAY_OFF_APPROVAL_FROM) ? new DayRules(rules.overtimeMinMinutes(),
                    rules.overtimeDailyLimitMinutes(), rules.overtimeNeedsApproval(), false) : rules;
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
        transaction.executeWithoutResult(tx -> {
            var s = settings.findAll().stream().findFirst().orElse(null);
            if (s == null) {
                s = new AttendanceSettings();
            } else if (d.version() == null || !s.getVersion().equals(d.version())) {
                throw new AttendanceException("record.changed");
            }
            var working = d.overtimeRateWorking().setScale(2, java.math.RoundingMode.HALF_UP);
            var dayOffApproval = d.dayOffNeedsApproval() == null ? s.isDayOffNeedsApproval() : d.dayOffNeedsApproval();
            var rulesChanged = s.isDayOffNeedsApproval() != dayOffApproval
                    || s.getOvertimeMinMinutes() != d.overtimeMinMinutes()
                    || s.getOvertimeDailyLimitMinutes() != d.overtimeDailyLimitMinutes()
                    || s.isOvertimeNeedsApproval() != d.overtimeNeedsApproval()
                    || s.getOvertimeRateWorking().compareTo(working) != 0;
            var from = d.rulesFrom() != null ? d.rulesFrom() : organization.today(clock.instant());
            OvertimeVersion changedVersion = null;
            if (rulesChanged) {
                if (locks.getObject().anyLocked(from)) {
                    throw new AttendanceException("month.locked");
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
                s.isDayOffNeedsApproval());
    }
}

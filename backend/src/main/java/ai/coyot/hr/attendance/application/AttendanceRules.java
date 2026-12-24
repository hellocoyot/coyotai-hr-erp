package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceSettings;
import ai.coyot.hr.attendance.domain.OvertimeVersion;
import ai.coyot.hr.attendance.domain.ShiftVersion;
import ai.coyot.hr.attendance.infrastructure.OvertimeVersionRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.attendance.infrastructure.AttendanceSettingsRepository;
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

/** Setup → Attendance rules: overtime limits and rates, and when the missing-punch alerts go out. */
@Service
public class AttendanceRules {

    @Schema(name = "AttendanceRulesView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeMinMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeDailyLimitMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean overtimeNeedsApproval,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal overtimeRateWorking,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal overtimeRateOffDay,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int missingInAlertMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int missingOutAlertMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int correctionMonthlyLimit) {
    }

    public record Details(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            BigDecimal overtimeRateWorking, BigDecimal overtimeRateOffDay, int missingInAlertMinutes,
            int missingOutAlertMinutes, Long version, Integer correctionMonthlyLimit, LocalDate overtimeFrom) {
    }

    /** What the calculation of one day needs from the overtime rules. */
    record Overtime(int minMinutes, int dailyLimitMinutes, boolean needsApproval) {
    }

    private final AttendanceSettingsRepository settings;
    private final TransactionTemplate transaction;
    private final Clock clock;

    private final OvertimeVersionRepository versions;
    private final ObjectProvider<AttendanceLocks> locks;
    private final ObjectProvider<DailyAttendance> daily;
    private final PeopleLookup people;

    AttendanceRules(AttendanceSettingsRepository settings, OvertimeVersionRepository versions,
            ObjectProvider<AttendanceLocks> locks, ObjectProvider<DailyAttendance> daily, PeopleLookup people,
            TransactionTemplate transaction, Clock clock) {
        this.versions = versions;
        this.locks = locks;
        this.daily = daily;
        this.people = people;
        this.settings = settings;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The company's rules, or the defaults when it has never saved any. For services; no permission check. */
    AttendanceSettings current() {
        return settings.findAll().stream().findFirst().orElseGet(AttendanceSettings::new);
    }

    /** The overtime rules of each day: the latest dated version up to then, else the rules as they are now. */
    Function<LocalDate, Overtime> overtimeByDay() {
        var s = current();
        var now = new Overtime(s.getOvertimeMinMinutes(), s.getOvertimeDailyLimitMinutes(), s.isOvertimeNeedsApproval());
        var dated = versions.findAllByOrderByValidFromAsc();
        return date -> dated.stream().filter(v -> !v.getValidFrom().isAfter(date)).reduce((a, b) -> b)
                .map(v -> new Overtime(v.getOvertimeMinMinutes(), v.getOvertimeDailyLimitMinutes(),
                        v.isOvertimeNeedsApproval()))
                .orElse(now);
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
        if (!rate(d.overtimeRateWorking()) || !rate(d.overtimeRateOffDay())) {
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
            var off = d.overtimeRateOffDay().setScale(2, java.math.RoundingMode.HALF_UP);
            var overtimeChanged = s.getOvertimeMinMinutes() != d.overtimeMinMinutes()
                    || s.getOvertimeDailyLimitMinutes() != d.overtimeDailyLimitMinutes()
                    || s.isOvertimeNeedsApproval() != d.overtimeNeedsApproval()
                    || s.getOvertimeRateWorking().compareTo(working) != 0 || s.getOvertimeRateOffDay().compareTo(off) != 0;
            var from = d.overtimeFrom() != null ? d.overtimeFrom() : LocalDate.now(clock);
            OvertimeVersion changedVersion = null;
            if (overtimeChanged) {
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
            s.setOvertimeRateOffDay(off);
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
                s.getOvertimeRateWorking(), s.getOvertimeRateOffDay(), s.getMissingInAlertMinutes(),
                s.getMissingOutAlertMinutes(), version, s.getCorrectionMonthlyLimit());
    }
}

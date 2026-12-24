package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.AttendanceSettings;
import ai.coyot.hr.attendance.infrastructure.AttendanceSettingsRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Clock;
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
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int correctionMonthlyLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.Reward weeklyOffReward,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AttendanceDay.Reward holidayReward,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean offDayNeedsApproval) {
    }

    public record Details(int overtimeMinMinutes, int overtimeDailyLimitMinutes, boolean overtimeNeedsApproval,
            BigDecimal overtimeRateWorking, BigDecimal overtimeRateOffDay, int missingInAlertMinutes,
            int missingOutAlertMinutes, Long version, Integer correctionMonthlyLimit, AttendanceDay.Reward weeklyOffReward,
            AttendanceDay.Reward holidayReward, Boolean offDayNeedsApproval) {
    }

    private final AttendanceSettingsRepository settings;
    private final TransactionTemplate transaction;
    private final Clock clock;

    AttendanceRules(AttendanceSettingsRepository settings, TransactionTemplate transaction, Clock clock) {
        this.settings = settings;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The company's rules, or the defaults when it has never saved any. For services; no permission check. */
    AttendanceSettings current() {
        return settings.findAll().stream().findFirst().orElseGet(AttendanceSettings::new);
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
            s.setOvertimeMinMinutes(d.overtimeMinMinutes());
            s.setOvertimeDailyLimitMinutes(d.overtimeDailyLimitMinutes());
            s.setOvertimeNeedsApproval(d.overtimeNeedsApproval());
            s.setOvertimeRateWorking(d.overtimeRateWorking().setScale(2, java.math.RoundingMode.HALF_UP));
            s.setOvertimeRateOffDay(d.overtimeRateOffDay().setScale(2, java.math.RoundingMode.HALF_UP));
            s.setMissingInAlertMinutes(d.missingInAlertMinutes());
            s.setMissingOutAlertMinutes(d.missingOutAlertMinutes());
            var today = java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC);
            if (d.correctionMonthlyLimit() != null) {
                s.setCorrectionMonthlyLimit(d.correctionMonthlyLimit());
            }
            if (d.weeklyOffReward() != null && d.weeklyOffReward() != s.getWeeklyOffReward()) {
                s.setWeeklyOffReward(d.weeklyOffReward());
                s.setWeeklyOffRewardFrom(today);
            }
            if (d.holidayReward() != null && d.holidayReward() != s.getHolidayReward()) {
                s.setHolidayReward(d.holidayReward());
                s.setHolidayRewardFrom(today);
            }
            if (d.offDayNeedsApproval() != null) {
                s.setOffDayNeedsApproval(d.offDayNeedsApproval());
            }
            s.touch(scope.userId(), clock.instant());
            settings.saveAndFlush(s);
        });
    }

    private static boolean rate(BigDecimal r) {
        return r != null && r.compareTo(BigDecimal.ONE) >= 0 && r.compareTo(new BigDecimal("5")) <= 0;
    }

    private static View view(AttendanceSettings s, long version) {
        return new View(s.getOvertimeMinMinutes(), s.getOvertimeDailyLimitMinutes(), s.isOvertimeNeedsApproval(),
                s.getOvertimeRateWorking(), s.getOvertimeRateOffDay(), s.getMissingInAlertMinutes(),
                s.getMissingOutAlertMinutes(), version, s.getCorrectionMonthlyLimit(), s.getWeeklyOffReward(),
                s.getHolidayReward(), s.isOffDayNeedsApproval());
    }
}

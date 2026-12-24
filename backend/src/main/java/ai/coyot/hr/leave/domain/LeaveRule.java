package ai.coyot.hr.leave.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * The rules of one kind of leave in a policy.
 *
 * @param days days a year; for {@code PER_CASE} the days of one case; empty for {@code WORKED}
 * @param usableMonths months after joining, for {@code AFTER_MONTHS}
 * @param gender only people of this gender; empty for everyone
 * @param noticeDays how many days before the leave it must be asked for
 * @param lateDays how many days after the leave it may still be asked for
 * @param offsCount weekly offs and holidays inside the leave count as leave
 * @param documentAfterDays a document is needed when the leave is longer than this; empty: never
 * @param belowZeroDays how far the balance may go below zero
 * @param carryDays most days carried into the next leave year
 * @param carryMonths carried days can be used for this many months; empty: no expiry
 * @param encashRest days above {@code carryDays} are paid as money (else they lapse)
 * @param encashLimit most days paid at year end; empty: no limit
 * @param compOffValidDays a day earned can be used up to this many days after the day worked
 */
@Schema(name = "LeaveRule")
public record LeaveRule(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Credit credit,
        BigDecimal days,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Usable usable,
        Integer usableMonths,
        OnlyFor gender,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal minDays,
        BigDecimal maxDays,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean halfDays,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int noticeDays,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int lateDays,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean offsCount,
        Integer documentAfterDays,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal belowZeroDays,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal carryDays,
        Integer carryMonths,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean encashRest,
        BigDecimal encashLimit,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean encashOnExit,
        Integer compOffValidDays) {

    /** When days are added to a balance. */
    @Schema(name = "LeaveCreditKind")
    public enum Credit { MONTHLY, QUARTERLY, YEARLY, PER_CASE, WORKED }

    @Schema(name = "LeaveUsable")
    public enum Usable { FIRST_DAY, AFTER_MONTHS, AFTER_CONFIRMATION }

    @Schema(name = "LeaveOnlyFor")
    public enum OnlyFor { MALE, FEMALE }

    /**
     * The first day the leave can be used. It builds up meanwhile. Without a confirmation date, "after confirmation"
     * means from the first day.
     */
    public LocalDate usableFrom(LocalDate joined, LocalDate confirmed) {
        return switch (usable) {
            case FIRST_DAY -> joined;
            case AFTER_MONTHS -> joined.plusMonths(usableMonths);
            case AFTER_CONFIRMATION -> confirmed == null || confirmed.isBefore(joined) ? joined : confirmed;
        };
    }

    /** Whether a person whose record says this gender may have the leave. */
    public boolean isFor(String personGender) {
        return gender == null || gender.name().equals(personGender);
    }

    /** What happens to a balance when the leave year closes. */
    public record YearEnd(BigDecimal carried, BigDecimal encashed, BigDecimal lapsed, LocalDate carriedUntil) {
    }

    /**
     * Splits what is left on the last day of a leave year. A balance of zero or less moves nothing (what to do with a
     * balance below zero is decided in step 2.6). {@code carriedUntil}: the last day carried days can be used.
     */
    public YearEnd closeYear(BigDecimal left, LocalDate nextYearStart) {
        var balance = left.max(BigDecimal.ZERO);
        var carried = balance.min(carryDays);
        var rest = balance.subtract(carried);
        var encashed = !encashRest ? BigDecimal.ZERO : encashLimit == null ? rest : rest.min(encashLimit);
        return new YearEnd(carried, encashed, rest.subtract(encashed),
                carryMonths == null || carried.signum() == 0 ? null : nextYearStart.plusMonths(carryMonths).minusDays(1));
    }

    /** Days earned for work on a weekly off or holiday: a full day, half a day or nothing, by the shift's hours. */
    public static BigDecimal earnedForWork(int workedMinutes, int fullDayMinutes, int halfDayMinutes) {
        return new BigDecimal(workedMinutes >= fullDayMinutes ? "1.0" : workedMinutes >= halfDayMinutes ? "0.5" : "0.0");
    }

    /** The last day a compensatory off earned on {@code worked} can be used. */
    public LocalDate compOffLastDay(LocalDate worked) {
        return worked.plusDays(compOffValidDays);
    }

    /** The same rule with every number of days written with one decimal, so equal rules are equal. */
    public LeaveRule tidy() {
        return new LeaveRule(credit, one(days), usable, usableMonths, gender, one(minDays), one(maxDays), halfDays,
                noticeDays, lateDays, offsCount, documentAfterDays, one(belowZeroDays), one(carryDays), carryMonths,
                encashRest, one(encashLimit), encashOnExit, compOffValidDays);
    }

    private static BigDecimal one(BigDecimal value) {
        return value == null ? null : value.setScale(1, RoundingMode.HALF_UP);
    }
}

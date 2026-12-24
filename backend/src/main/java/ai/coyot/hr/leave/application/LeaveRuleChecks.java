package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveRule.Credit;
import ai.coyot.hr.leave.domain.LeaveRule.Usable;
import ai.coyot.hr.leave.domain.LeaveType;
import java.math.BigDecimal;

/** The checks of a leave rule that need no database. */
final class LeaveRuleChecks {

    private static final BigDecimal YEAR = new BigDecimal("366");
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private LeaveRuleChecks() {
    }

    /** Refuses a rule that makes no sense, and empties what does not apply to its kind of credit. */
    static LeaveRule check(LeaveType.Kind kind, LeaveRule r) {
        if (kind == LeaveType.Kind.LOSS_OF_PAY) {
            throw new LeaveException("leave-rule.loss-of-pay");
        }
        if (r == null || r.credit() == null || r.usable() == null || r.minDays() == null || r.belowZeroDays() == null
                || r.carryDays() == null || (kind == LeaveType.Kind.COMP_OFF) != (r.credit() == Credit.WORKED)) {
            throw new LeaveException("leave-rule.incomplete");
        }
        var worked = r.credit() == Credit.WORKED;
        var periodic = !worked && r.credit() != Credit.PER_CASE;
        if (!worked && !(halves(r.days()) && r.days().compareTo(HALF) >= 0)) {
            throw new LeaveException("leave-rule.days");
        }
        if (r.usable() == Usable.AFTER_MONTHS && !between(r.usableMonths(), 1, 60)) {
            throw new LeaveException("leave-rule.months");
        }
        if (!step(r.minDays(), r.halfDays()) || r.minDays().compareTo(HALF) < 0
                || (r.maxDays() != null && (!step(r.maxDays(), r.halfDays()) || r.maxDays().compareTo(r.minDays()) < 0))) {
            throw new LeaveException("leave-rule.request-days");
        }
        if (!between(r.noticeDays(), 0, 365) || !between(r.lateDays(), 0, 365)
                || (r.noticeDays() > 0 && r.lateDays() > 0)) {
            throw new LeaveException("leave-rule.notice");
        }
        if (r.documentAfterDays() != null && !between(r.documentAfterDays(), 0, 365)) {
            throw new LeaveException("leave-rule.document");
        }
        if (worked && !between(r.compOffValidDays(), 1, 366)) {
            throw new LeaveException("leave-rule.expiry");
        }
        if (periodic && (!halves(r.belowZeroDays()) || !halves(r.carryDays())
                || (r.carryMonths() != null && !between(r.carryMonths(), 1, 12))
                || (r.encashLimit() != null && (!halves(r.encashLimit()) || r.encashLimit().signum() == 0)))) {
            throw new LeaveException("leave-rule.year-end");
        }
        return new LeaveRule(r.credit(), worked ? null : r.days(), r.usable(),
                r.usable() == Usable.AFTER_MONTHS ? r.usableMonths() : null, r.gender(), r.minDays(), r.maxDays(),
                r.halfDays(), r.noticeDays(), r.lateDays(), r.offsCount(), r.documentAfterDays(),
                periodic ? r.belowZeroDays() : BigDecimal.ZERO, periodic ? r.carryDays() : BigDecimal.ZERO,
                periodic && r.carryDays().signum() > 0 ? r.carryMonths() : null, periodic && r.encashRest(),
                periodic && r.encashRest() ? r.encashLimit() : null, periodic && r.encashOnExit(),
                worked ? r.compOffValidDays() : null).tidy();
    }

    /** From 0 to 366, in whole or half days. */
    private static boolean halves(BigDecimal value) {
        return value != null && value.signum() >= 0 && value.compareTo(YEAR) <= 0
                && value.remainder(HALF).signum() == 0;
    }

    private static boolean step(BigDecimal value, boolean halfDays) {
        return halves(value) && (halfDays || value.remainder(BigDecimal.ONE).signum() == 0);
    }

    private static boolean between(Integer value, int least, int most) {
        return value != null && value >= least && value <= most;
    }
}

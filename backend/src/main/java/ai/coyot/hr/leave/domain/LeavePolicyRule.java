package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The rules of one kind of leave in a policy from {@code validFrom} on. The latest up to a day is used that day. */
@Audited("Leave rule")
@Entity
@Table(name = "leave_policy_rules")
public class LeavePolicyRule extends LeaveRecord {

    private UUID policyId;
    private UUID leaveTypeId;
    private LocalDate validFrom;
    private boolean included;
    @Enumerated(EnumType.STRING)
    private LeaveRule.Credit credit;
    private BigDecimal days;
    @Enumerated(EnumType.STRING)
    private LeaveRule.Usable usable;
    private Integer usableMonths;
    @Enumerated(EnumType.STRING)
    private LeaveRule.OnlyFor gender;
    private BigDecimal minDays;
    private BigDecimal maxDays;
    private boolean halfDays;
    private int noticeDays;
    private int lateDays;
    private boolean offsCount;
    private Integer documentAfterDays;
    private BigDecimal belowZeroDays;
    private BigDecimal carryDays;
    private Integer carryMonths;
    private boolean encashRest;
    private BigDecimal encashLimit;
    private boolean encashOnExit;
    private Integer compOffValidDays;

    protected LeavePolicyRule() {
    }

    public LeavePolicyRule(UUID policyId, UUID leaveTypeId, LocalDate validFrom) {
        this.policyId = policyId;
        this.leaveTypeId = leaveTypeId;
        this.validFrom = validFrom;
    }

    public LeaveRule rule() {
        return new LeaveRule(credit, days, usable, usableMonths, gender, minDays, maxDays, halfDays, noticeDays,
                lateDays, offsCount, documentAfterDays, belowZeroDays, carryDays, carryMonths, encashRest, encashLimit,
                encashOnExit, compOffValidDays).tidy();
    }

    public void set(boolean isIncluded, LeaveRule r) {
        included = isIncluded;
        credit = r.credit();
        days = r.days();
        usable = r.usable();
        usableMonths = r.usableMonths();
        gender = r.gender();
        minDays = r.minDays();
        maxDays = r.maxDays();
        halfDays = r.halfDays();
        noticeDays = r.noticeDays();
        lateDays = r.lateDays();
        offsCount = r.offsCount();
        documentAfterDays = r.documentAfterDays();
        belowZeroDays = r.belowZeroDays();
        carryDays = r.carryDays();
        carryMonths = r.carryMonths();
        encashRest = r.encashRest();
        encashLimit = r.encashLimit();
        encashOnExit = r.encashOnExit();
        compOffValidDays = r.compOffValidDays();
    }

    public UUID getPolicyId() { return policyId; }
    public UUID getLeaveTypeId() { return leaveTypeId; }
    public LocalDate getValidFrom() { return validFrom; }
    /** False: from this date the policy no longer gives this kind of leave. */
    public boolean isIncluded() { return included; }
}

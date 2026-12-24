package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A legal company's new joiner rule, for people who join on or after {@code validFrom}. */
@Audited("New joiner rule for leave")
@Entity
@Table(name = "leave_joiner_rules")
public class LeaveJoinerRule extends LeaveRecord {

    private UUID legalEntityId;
    private LocalDate validFrom;
    @Enumerated(EnumType.STRING)
    private JoinerRule rule;

    protected LeaveJoinerRule() {
    }

    public LeaveJoinerRule(UUID legalEntityId, LocalDate validFrom, JoinerRule rule) {
        this.legalEntityId = legalEntityId;
        this.validFrom = validFrom;
        this.rule = rule;
    }

    /** The rule for someone who joined on this day. {@code rows}: oldest first; none means "joined by the 15th". */
    public static JoinerRule ruleOn(List<LeaveJoinerRule> rows, LocalDate joined) {
        return rows.stream().filter(r -> !r.validFrom.isAfter(joined)).reduce((a, b) -> b).map(r -> r.rule)
                .orElse(JoinerRule.BY_15TH);
    }

    public UUID getLegalEntityId() { return legalEntityId; }
    public LocalDate getValidFrom() { return validFrom; }
    public JoinerRule getRule() { return rule; }
    public void setRule(JoinerRule value) { rule = value; }
}

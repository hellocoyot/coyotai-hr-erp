package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The order in which a legal company's policies are tried, from {@code validFrom} on. The first that fits is used. */
@Audited("Leave policy order")
@Entity
@Table(name = "leave_policy_orders")
public class LeavePolicyOrder extends LeaveRecord {

    private UUID legalEntityId;
    private LocalDate validFrom;
    private String policyIds = "";

    protected LeavePolicyOrder() {
    }

    public LeavePolicyOrder(UUID legalEntityId, LocalDate validFrom) {
        this.legalEntityId = legalEntityId;
        this.validFrom = validFrom;
    }

    public UUID getLegalEntityId() { return legalEntityId; }
    public LocalDate getValidFrom() { return validFrom; }
    public List<UUID> policies() { return IdList.read(policyIds); }
    public void setPolicies(List<UUID> ids) { policyIds = IdList.write(ids); }
}

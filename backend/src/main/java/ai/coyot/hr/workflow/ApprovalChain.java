package ai.coyot.hr.workflow;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A company's own chain for one kind of request. */
@Audited("Approval chain")
@Entity
@Table(name = "approval_chains")
class ApprovalChain {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private String type;
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "chain_id", nullable = false)
    @OrderBy("position")
    private List<ApprovalChainStep> steps = new ArrayList<>();
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected ApprovalChain() {
    }

    ApprovalChain(String type) {
        this.type = type;
    }

    void write(List<StepDef> defs, UUID by, Instant now) {
        steps.clear();
        for (var i = 0; i < defs.size(); i++) {
            steps.add(new ApprovalChainStep(i + 1, defs.get(i)));
        }
        if (createdAt == null) {
            createdAt = now;
            createdBy = by;
        }
        updatedAt = now;
        updatedBy = by;
    }

    String getType() { return type; }

    List<StepDef> defs() {
        return steps.stream().map(ApprovalChainStep::toDef).toList();
    }
}

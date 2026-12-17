package ai.coyot.hr.workflow;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

@Audited("Approval chain step")
@Entity
@Table(name = "approval_chain_steps")
class ApprovalChainStep {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private int position;
    @Enumerated(EnumType.STRING)
    private StepKind kind;
    private String builtin;
    private UUID roleId;
    private UUID userId;
    private String conditionField;
    private String conditionOp;
    private String conditionValue;

    protected ApprovalChainStep() {
    }

    ApprovalChainStep(int position, StepDef def) {
        this.position = position;
        this.kind = def.kind();
        this.builtin = def.builtin();
        this.roleId = def.roleId();
        this.userId = def.userId();
        this.conditionField = def.conditionField();
        this.conditionOp = def.conditionOp();
        this.conditionValue = def.conditionValue();
    }

    StepDef toDef() {
        return new StepDef(kind, builtin, roleId, userId, conditionField, conditionOp, conditionValue);
    }
}

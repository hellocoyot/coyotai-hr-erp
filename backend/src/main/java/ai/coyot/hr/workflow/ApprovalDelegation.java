package ai.coyot.hr.workflow;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** "While I am away, {@code toUser} may decide what is waiting for me." */
@Audited("Stand-in")
@Entity
@Table(name = "approval_delegations")
class ApprovalDelegation {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID fromUserId;
    private UUID toUserId;
    private LocalDate startsOn;
    private LocalDate endsOn;
    private Instant revokedAt;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected ApprovalDelegation() {
    }

    ApprovalDelegation(UUID from, UUID to, LocalDate startsOn, LocalDate endsOn, Instant now) {
        this.fromUserId = from;
        this.toUserId = to;
        this.startsOn = startsOn;
        this.endsOn = endsOn;
        this.createdAt = now;
        this.createdBy = from;
        this.updatedAt = now;
        this.updatedBy = from;
    }

    void revoke(UUID by, Instant now) {
        revokedAt = now;
        updatedAt = now;
        updatedBy = by;
    }

    UUID getId() { return id; }
    UUID getFromUserId() { return fromUserId; }
    UUID getToUserId() { return toUserId; }
    LocalDate getStartsOn() { return startsOn; }
    LocalDate getEndsOn() { return endsOn; }
    Instant getRevokedAt() { return revokedAt; }
}

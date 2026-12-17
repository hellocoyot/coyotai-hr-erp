package ai.coyot.hr.tenancy.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A person's place in one company. */
@Audited("Person in company")
@Entity
@Table(name = "memberships")
public class Membership {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID userId;
    private String status;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected Membership() {
    }

    public Membership(UUID userId, UUID by, Instant now) {
        this.userId = userId;
        this.status = "ACTIVE";
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void reactivate(UUID by, Instant now) {
        status = "ACTIVE";
        updatedAt = now;
        updatedBy = by;
    }

    public void deactivate(UUID by, Instant now) {
        status = "INACTIVE";
        updatedAt = now;
        updatedBy = by;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getStatus() {
        return status;
    }
}

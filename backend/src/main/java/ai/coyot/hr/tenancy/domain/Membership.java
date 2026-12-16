package ai.coyot.hr.tenancy.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A person's place in one company. */
@Entity
@Table(name = "memberships")
public class Membership {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID userId;
    private boolean companyAdmin;
    private String status;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected Membership() {
    }

    public Membership(UUID userId, boolean companyAdmin, UUID by, Instant now) {
        this.userId = userId;
        this.companyAdmin = companyAdmin;
        this.status = "ACTIVE";
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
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

    public boolean isCompanyAdmin() {
        return companyAdmin;
    }

    public String getStatus() {
        return status;
    }
}

package ai.coyot.hr.leave.domain;

import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** What every leave-module record has: company, who and when, and a version against silent overwrites. */
@MappedSuperclass
public abstract class LeaveRecord {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    /** Called by the service on every change, so the version also moves. */
    public void touch(UUID by, Instant now) {
        if (createdAt == null) {
            createdAt = now;
            createdBy = by;
        }
        updatedAt = now;
        updatedBy = by;
    }

    @PrePersist
    @PreUpdate
    void requireTouched() {
        if (updatedAt == null) {
            throw new IllegalStateException("touch() was not called");
        }
    }

    public UUID getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getUpdatedAt() { return updatedAt; }
    public UUID getUpdatedBy() { return updatedBy; }
    public Long getVersion() { return version; }
}

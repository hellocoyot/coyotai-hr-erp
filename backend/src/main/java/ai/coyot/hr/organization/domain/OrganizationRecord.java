package ai.coyot.hr.organization.domain;

import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** What every record of a company's structure has. Records are switched off, never deleted. */
@MappedSuperclass
public abstract class OrganizationRecord {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private String name;
    private boolean active = true;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    /** Who and when; called by the service on every change so the version also moves. */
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

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name.strip();
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Long getVersion() {
        return version;
    }
}

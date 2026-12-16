package ai.coyot.hr.tenancy.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** A client company. Its id is chosen before saving, because row security checks it. */
@Entity
@Table(name = "tenants")
public class Tenant {

    @Id
    private UUID id;
    private String name;
    private String status;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected Tenant() {
    }

    public Tenant(UUID id, String name, UUID by, Instant now) {
        this.id = id;
        this.name = name;
        this.status = "ACTIVE";
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}

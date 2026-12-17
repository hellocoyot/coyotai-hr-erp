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
    private UUID planId;
    private Integer employeeLimit;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected Tenant() {
    }

    public Tenant(UUID id, String name, UUID planId, Integer employeeLimit, UUID by, Instant now) {
        this.id = id;
        this.name = name;
        this.planId = planId;
        this.employeeLimit = employeeLimit;
        this.status = "ACTIVE";
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void update(String name, UUID planId, Integer employeeLimit, UUID by, Instant now) {
        this.name = name;
        this.planId = planId;
        this.employeeLimit = employeeLimit;
        touch(by, now);
    }

    public void setStatus(String status, UUID by, Instant now) {
        this.status = status;
        touch(by, now);
    }

    private void touch(UUID by, Instant now) {
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public UUID getId() {
        return id;
    }

    public String getStatus() {
        return status;
    }

    public UUID getPlanId() {
        return planId;
    }

    public Integer getEmployeeLimit() {
        return employeeLimit;
    }

    public Long getVersion() {
        return version;
    }

    public String getName() {
        return name;
    }
}

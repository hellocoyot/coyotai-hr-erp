package com.company.hrerp.organization.profile;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import java.sql.Types;

@Entity
@Table(name = "organization_profiles")
public class OrganizationProfile {
    @Id private UUID id;
    @Column(name = "tenant_id", nullable = false, updatable = false) private UUID tenantId;
    @Column(length = 200) private String name;
    @JdbcTypeCode(Types.CHAR) @Column(length = 2) private String country;
    @JdbcTypeCode(Types.CHAR) @Column(length = 3) private String currency;
    @Column(name = "time_zone", length = 100) private String timeZone;
    @Version private long version;
    @Column(name = "created_at", updatable = false) private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;
    protected OrganizationProfile() {}
    public UUID id() { return id; }
    public UUID tenantId() { return tenantId; }
    public String name() { return name; }
    public String country() { return country; }
    public String currency() { return currency; }
    public String timeZone() { return timeZone; }
    public long version() { return version; }
    public void rename(String name) { this.name = name; this.updatedAt = Instant.now(); }
}

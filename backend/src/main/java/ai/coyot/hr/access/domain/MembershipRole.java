package ai.coyot.hr.access.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** One role held by one member, with how far it reaches. */
@Audited("Role assignment")
@Entity
@Table(name = "membership_roles")
public class MembershipRole {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID membershipId;
    @Enumerated(EnumType.STRING)
    private BuiltinRole builtin;
    private UUID roleId;
    @Enumerated(EnumType.STRING)
    private ScopeType scopeType;
    private String scopeIds;
    private Instant createdAt;
    private UUID createdBy;

    protected MembershipRole() {
    }

    public MembershipRole(UUID membershipId, BuiltinRole builtin, UUID roleId, ScopeType scopeType,
            List<UUID> scopeIds, UUID by, Instant now) {
        this.membershipId = membershipId;
        this.builtin = builtin;
        this.roleId = roleId;
        this.scopeType = scopeType;
        this.scopeIds = scopeIds.stream().map(UUID::toString).collect(Collectors.joining(","));
        this.createdBy = by;
        this.createdAt = now;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public BuiltinRole getBuiltin() {
        return builtin;
    }

    public UUID getRoleId() {
        return roleId;
    }

    public ScopeType getScopeType() {
        return scopeType;
    }

    public List<UUID> getScopeIds() {
        return scopeIds.isEmpty() ? List.of() : Arrays.stream(scopeIds.split(",")).map(UUID::fromString).toList();
    }
}

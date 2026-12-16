package ai.coyot.hr.access.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "role_permissions")
public class RolePermission {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID roleId;
    private String permission;

    protected RolePermission() {
    }

    public RolePermission(UUID roleId, String permission) {
        this.roleId = roleId;
        this.permission = permission;
    }

    public UUID getRoleId() {
        return roleId;
    }

    public String getPermission() {
        return permission;
    }
}

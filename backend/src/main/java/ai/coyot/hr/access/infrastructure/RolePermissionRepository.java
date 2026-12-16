package ai.coyot.hr.access.infrastructure;

import ai.coyot.hr.access.domain.RolePermission;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {

    List<RolePermission> findByRoleIdIn(Collection<UUID> roleIds);

    List<RolePermission> findByRoleId(UUID roleId);
}

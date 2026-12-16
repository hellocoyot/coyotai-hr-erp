package ai.coyot.hr.access.infrastructure;

import ai.coyot.hr.access.domain.Role;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, UUID> {
}

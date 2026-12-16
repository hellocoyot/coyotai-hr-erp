package ai.coyot.hr.access.infrastructure;

import ai.coyot.hr.access.domain.MembershipRole;
import ai.coyot.hr.access.domain.BuiltinRole;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MembershipRoleRepository extends JpaRepository<MembershipRole, UUID> {

    List<MembershipRole> findByMembershipIdIn(Collection<UUID> membershipIds);

    List<MembershipRole> findByMembershipId(UUID membershipId);

    List<MembershipRole> findByBuiltin(BuiltinRole builtin);
}

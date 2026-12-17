package ai.coyot.hr.tenancy.infrastructure;

import ai.coyot.hr.tenancy.domain.Membership;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    interface PersonRow {
        UUID getId();

        String getEmail();

        String getFullName();

        String getStatus();
    }

    Page<Membership> findAllByOrderByCreatedAtAscIdAsc(Pageable page);

    Optional<Membership> findByUserId(UUID userId);

    long countByStatus(String status);

    /** Platform scope only; native because it names the company itself. */
    @Query(value = """
            select m.id as id, u.email as email, u.full_name as fullName, m.status as status
            from memberships m join users u on u.id = m.user_id
            where m.tenant_id = :tenantId
            order by m.created_at, m.id
            limit 200
            """, nativeQuery = true)
    List<PersonRow> findPeopleOf(UUID tenantId);
}

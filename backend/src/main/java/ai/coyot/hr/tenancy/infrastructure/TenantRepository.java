package ai.coyot.hr.tenancy.infrastructure;

import ai.coyot.hr.tenancy.domain.Tenant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    interface MyCompanyRow {
        UUID getId();

        String getName();

        boolean getCompanyAdmin();
    }

    /** Native on purpose: it spans companies, and row security limits it to this person's. */
    @Query(value = """
            select t.id as id, t.name as name, m.company_admin as "companyAdmin"
            from memberships m join tenants t on t.id = m.tenant_id
            where m.user_id = :userId and m.status = 'ACTIVE' and t.status = 'ACTIVE'
            order by lower(t.name), t.id
            """, nativeQuery = true)
    List<MyCompanyRow> findCompaniesOf(UUID userId);
}

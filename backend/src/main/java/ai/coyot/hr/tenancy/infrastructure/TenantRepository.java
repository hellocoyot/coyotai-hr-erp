package ai.coyot.hr.tenancy.infrastructure;

import ai.coyot.hr.tenancy.domain.Tenant;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    @Query("select t.id from Tenant t where t.status = 'ACTIVE' order by t.id")
    List<UUID> findActiveIds();

    interface MyCompanyRow {
        UUID getId();

        String getName();
    }

    interface CompanyRow {
        UUID getId();

        String getName();

        String getStatus();

        UUID getPlanId();

        Integer getEmployeeLimit();

        Long getPeople();

        Instant getCreatedAt();

        Long getVersion();
    }

    /** Native on purpose: it spans companies, and row security limits it to this person's. */
    @Query(value = """
            select t.id as id, t.name as name
            from memberships m join tenants t on t.id = m.tenant_id
            where m.user_id = :userId and m.status = 'ACTIVE' and t.status = 'ACTIVE'
            order by lower(t.name), t.id
            """, nativeQuery = true)
    List<MyCompanyRow> findCompaniesOf(UUID userId);

    /** Platform scope only: every company, with how many active people it has. */
    @Query(value = """
            select t.id as id, t.name as name, t.status as status, t.plan_id as planId,
                   t.employee_limit as employeeLimit, t.created_at as createdAt, t.version as version,
                   (select count(*) from memberships m where m.tenant_id = t.id and m.status = 'ACTIVE') as people
            from tenants t
            where (:status = '' or t.status = :status)
              and (:search = '' or lower(t.name) like concat('%', lower(:search), '%'))
            order by lower(t.name), t.id
            """, countQuery = """
            select count(*) from tenants t
            where (:status = '' or t.status = :status)
              and (:search = '' or lower(t.name) like concat('%', lower(:search), '%'))
            """, nativeQuery = true)
    Page<CompanyRow> search(String search, String status, Pageable page);

    @Query(value = """
            select t.id as id, t.name as name, t.status as status, t.plan_id as planId,
                   t.employee_limit as employeeLimit, t.created_at as createdAt, t.version as version,
                   (select count(*) from memberships m where m.tenant_id = t.id and m.status = 'ACTIVE') as people
            from tenants t where t.id = :id
            """, nativeQuery = true)
    CompanyRow findRow(UUID id);

    @Query(value = "select count(*) from tenants where status = :status", nativeQuery = true)
    long countByStatus(String status);

    @Query(value = "select count(*) from memberships where status = 'ACTIVE'", nativeQuery = true)
    long countActiveMembers();

    @Query(value = "select count(*) from tenants where lower(name) = lower(:name) and id <> :except", nativeQuery = true)
    long countByName(String name, UUID except);
}

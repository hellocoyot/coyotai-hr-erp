package ai.coyot.hr.organization.application;

import ai.coyot.hr.tenancy.application.CompanyCreated;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Gives a new company its starting entries, in the same transaction that creates it. */
@Component
class DefaultLists {

    private final JdbcTemplate jdbc;

    DefaultLists(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    void add(CompanyCreated event) {
        for (var table : List.of("employment_types", "employee_categories")) {
            jdbc.update("insert into " + table + """
                     (id, tenant_id, name, sort_order, created_at, updated_at, version)
                    select uuidv7(), ?, name, sort_order, now(), now(), 0
                    from default_list_items where kind = ?
                    """, event.companyId(), table);
        }
    }
}

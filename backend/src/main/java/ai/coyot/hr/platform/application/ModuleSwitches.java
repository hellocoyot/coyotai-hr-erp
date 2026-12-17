package ai.coyot.hr.platform.application;

import ai.coyot.hr.tenancy.application.ModuleLookup;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Which modules a company may use: its plan's, with the company's own switches on top. */
@Service
public class ModuleSwitches implements ModuleLookup {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    ModuleSwitches(JdbcTemplate jdbc, TransactionTemplate transaction) {
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    private static final String EFFECTIVE = """
            select m.code from platform_modules m
            where (exists (select 1 from plan_modules pm join tenants t on t.plan_id = pm.plan_id
                           where t.id = ?1 and pm.module_code = m.code)
                   and not exists (select 1 from tenant_modules x
                                   where x.tenant_id = ?1 and x.module_code = m.code and not x.enabled))
               or exists (select 1 from tenant_modules x
                          where x.tenant_id = ?1 and x.module_code = m.code and x.enabled)
            order by m.sort_order""";

    /** For a person working in the company: runs in their own scope. */
    @Override
    public Set<String> enabledFor(UUID companyId) {
        return transaction.execute(tx -> effective(companyId));
    }

    /** Call inside a transaction. */
    Set<String> effective(UUID companyId) {
        // The company id fills each of the three question marks.
        return new LinkedHashSet<>(jdbc.query(EFFECTIVE.replace("?1", "?"),
                (row, i) -> row.getString(1), companyId, companyId, companyId));
    }

    /** Call inside a platform transaction: records only what differs from the plan. */
    void set(UUID companyId, UUID planId, Set<String> wanted) {
        var inPlan = new LinkedHashSet<>(jdbc.queryForList(
                "select module_code from plan_modules where plan_id = ?", String.class, planId));
        jdbc.update("delete from tenant_modules where tenant_id = ?", companyId);
        for (var code : jdbc.queryForList("select code from platform_modules", String.class)) {
            var on = wanted.contains(code);
            if (on != inPlan.contains(code)) {
                jdbc.update("insert into tenant_modules (tenant_id, module_code, enabled) values (?, ?, ?)",
                        companyId, code, on);
            }
        }
    }
}

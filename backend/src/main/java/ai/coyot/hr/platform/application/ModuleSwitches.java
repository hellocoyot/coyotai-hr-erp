package ai.coyot.hr.platform.application;

import ai.coyot.hr.tenancy.application.ModuleLookup;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Which modules a company may use: its plan's, with the company's own switches on top. */
@Service
public class ModuleSwitches implements ModuleLookup {

    /** Never off: everything else needs the employee list. */
    static final String ALWAYS_ON = "employees";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ModuleSwitches(JdbcTemplate jdbc, TransactionTemplate transaction, Clock clock) {
        this.clock = clock;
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

    @Override
    public List<Break> breaksOf(UUID companyId, String module) {
        return transaction.execute(tx -> jdbc.query("""
                select off_at, on_at from tenant_module_breaks
                where tenant_id = ? and module_code = ? order by off_at""",
                (row, i) -> new Break(row.getTimestamp("off_at").toInstant(),
                        Optional.ofNullable(row.getTimestamp("on_at")).map(Timestamp::toInstant).orElse(null)),
                companyId, module));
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
            if (!code.equals(ALWAYS_ON) && on != inPlan.contains(code)) {
                jdbc.update("insert into tenant_modules (tenant_id, module_code, enabled) values (?, ?, ?)",
                        companyId, code, on);
            }
        }
    }

    /**
     * Notes which modules went off or came back on. Call inside a platform transaction, after every change to a
     * company's plan or switches.
     */
    void noteBreaks(UUID companyId) {
        var now = Timestamp.from(clock.instant());
        var on = effective(companyId);
        var open = new LinkedHashSet<>(jdbc.queryForList(
                "select module_code from tenant_module_breaks where tenant_id = ? and on_at is null", String.class,
                companyId));
        for (var code : jdbc.queryForList("select code from platform_modules", String.class)) {
            if (on.contains(code) && open.contains(code)) {
                jdbc.update("update tenant_module_breaks set on_at = ? where tenant_id = ? and module_code = ?"
                        + " and on_at is null", now, companyId, code);
            } else if (!on.contains(code) && !open.contains(code)) {
                jdbc.update("insert into tenant_module_breaks (id, tenant_id, module_code, off_at) values (?, ?, ?, ?)",
                        UuidVersion7Strategy.INSTANCE.generateUuid(null), companyId, code, now);
            }
        }
    }

    /** The same for every company on a plan, after the plan changed. */
    void noteBreaksOnPlan(UUID planId) {
        jdbc.queryForList("select id from tenants where plan_id = ?", UUID.class, planId).forEach(this::noteBreaks);
    }
}

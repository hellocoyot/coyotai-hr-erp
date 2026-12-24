package ai.coyot.hr.platform.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Plans: a name, an employee limit and the modules included. Call inside a platform transaction. */
@Service
public class PlanService {

    public record Plan(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            Integer employeeLimit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> modules,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version) {
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;

    PlanService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    List<String> allModules() {
        return jdbc.queryForList("select code from platform_modules order by sort_order", String.class);
    }

    List<Plan> list() {
        return jdbc.query("select id, name, employee_limit, active, version from plans order by lower(name)",
                (row, i) -> plan(row.getObject("id", UUID.class), row.getString("name"),
                        (Integer) row.getObject("employee_limit"), row.getBoolean("active"), row.getLong("version")));
    }

    Plan find(UUID id) {
        return list().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new PlatformException("plan.missing"));
    }

    private Plan plan(UUID id, String name, Integer limit, boolean active, long version) {
        var modules = jdbc.queryForList("""
                select pm.module_code from plan_modules pm join platform_modules m on m.code = pm.module_code
                where pm.plan_id = ? order by m.sort_order""", String.class, id);
        return new Plan(id, name, limit, active, modules, version);
    }

    UUID create(String name, Integer limit, Collection<String> modules, UUID by) {
        checkModules(modules);
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        var now = Timestamp.from(clock.instant());
        try {
            jdbc.update("insert into plans (id, name, employee_limit, active, created_at, created_by, updated_at,"
                    + " updated_by, version) values (?, ?, ?, true, ?, ?, ?, ?, 0)",
                    id, name.strip(), limit, now, by, now, by);
        } catch (DuplicateKeyException error) {
            throw new PlatformException("name.taken");
        }
        setModules(id, modules);
        return id;
    }

    void update(UUID id, String name, Integer limit, Collection<String> modules, long version, UUID by) {
        checkModules(modules);
        int changed;
        try {
            changed = jdbc.update("update plans set name = ?, employee_limit = ?, updated_at = ?, updated_by = ?,"
                    + " version = version + 1 where id = ? and version = ?",
                    name.strip(), limit, Timestamp.from(clock.instant()), by, id, version);
        } catch (DuplicateKeyException error) {
            throw new PlatformException("name.taken");
        }
        if (changed == 0) {
            throw new PlatformException(exists(id) ? "record.changed" : "plan.missing");
        }
        setModules(id, modules);
    }

    void setActive(UUID id, boolean active, UUID by) {
        var changed = jdbc.update("update plans set active = ?, updated_at = ?, updated_by = ?, version = version + 1"
                + " where id = ?", active, Timestamp.from(clock.instant()), by, id);
        if (changed == 0) {
            throw new PlatformException("plan.missing");
        }
    }

    boolean exists(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from plans where id = ?)",
                Boolean.class, id));
    }

    private void checkModules(Collection<String> modules) {
        if (!allModules().containsAll(modules)) {
            throw new PlatformException("module.unknown");
        }
    }

    private void setModules(UUID planId, Collection<String> modules) {
        jdbc.update("delete from plan_modules where plan_id = ?", planId);
        for (var code : Stream.concat(Stream.of(ModuleSwitches.ALWAYS_ON), modules.stream()).distinct().toList()) {
            jdbc.update("insert into plan_modules (plan_id, module_code) values (?, ?)", planId, code);
        }
    }
}

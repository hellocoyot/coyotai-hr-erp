package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Data isolation depends on the runtime user having no special powers. */
class DatabaseUserTest extends IntegrationTest {

    @Autowired
    DataSource dataSource;

    @Test
    void runtimeUserCannotBypassRowLevelSecurity() {
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("hr_app");
        assertThat(jdbc.queryForObject(
                "select rolsuper or rolbypassrls from pg_roles where rolname = current_user", Boolean.class))
                .isFalse();
    }

    @Test
    void runtimeUserCannotCreateTables() {
        var jdbc = new JdbcTemplate(dataSource);
        assertThatThrownBy(() -> jdbc.execute("create table not_allowed (id int)"))
                .hasStackTraceContaining("permission denied");
    }
}

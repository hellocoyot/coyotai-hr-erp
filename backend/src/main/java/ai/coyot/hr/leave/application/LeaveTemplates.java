package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeaveRule;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** The ready-made leave rules of each country: shared reference data that companies can copy but not change. */
@Component
class LeaveTemplates {

    private final JdbcTemplate jdbc;

    LeaveTemplates(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    boolean exists(String country) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from leave_template_rules where country_code = ?)", Boolean.class, country));
    }

    /** The rules of a country on a day, by the starting code of the leave type. */
    Map<String, LeaveRule> rules(String country, LocalDate day) {
        var out = new HashMap<String, LeaveRule>();
        jdbc.query("""
                select * from leave_template_rules
                where country_code = ? and effective_from <= ? and (effective_to is null or effective_to >= ?)
                """, row -> {
            out.put(row.getString("type_code"), rule(row));
        }, country, day, day);
        return out;
    }

    private static LeaveRule rule(ResultSet r) throws SQLException {
        var gender = r.getString("gender");
        return new LeaveRule(LeaveRule.Credit.valueOf(r.getString("credit")), r.getBigDecimal("days"),
                LeaveRule.Usable.valueOf(r.getString("usable")), whole(r, "usable_months"),
                gender == null ? null : LeaveRule.OnlyFor.valueOf(gender), r.getBigDecimal("min_days"),
                r.getBigDecimal("max_days"), r.getBoolean("half_days"), r.getInt("notice_days"), r.getInt("late_days"),
                r.getBoolean("offs_count"), whole(r, "document_after_days"), r.getBigDecimal("below_zero_days"),
                r.getBigDecimal("carry_days"), whole(r, "carry_months"), r.getBoolean("encash_rest"),
                r.getBigDecimal("encash_limit"), r.getBoolean("encash_on_exit"), whole(r, "comp_off_valid_days")).tidy();
    }

    private static Integer whole(ResultSet r, String column) throws SQLException {
        BigDecimal value = r.getBigDecimal(column);
        return value == null ? null : value.intValueExact();
    }
}

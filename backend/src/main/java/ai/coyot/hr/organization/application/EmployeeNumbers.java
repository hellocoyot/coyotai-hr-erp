package ai.coyot.hr.organization.application;

import ai.coyot.hr.organization.domain.CompanySettings;
import ai.coyot.hr.organization.infrastructure.CompanySettingsRepository;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.Clock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out employee numbers in the company's format (prefix, digits and one counter per company). Numbers are
 * never reused or changed. A number is used up even if the employee is not saved afterwards, so there can be gaps.
 */
@Service
public class EmployeeNumbers {

    private final CompanySettingsRepository settings;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    EmployeeNumbers(CompanySettingsRepository settings, JdbcTemplate jdbc, Clock clock) {
        this.settings = settings;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** The next number, for example "EMP0042". Runs in its own transaction so two saves never get the same one. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String next() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new IllegalStateException("No active company");
        }
        // One at a time per company, also while the company's settings row does not exist yet.
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "employee-numbers:" + scope.tenantId());
        if (settings.count() == 0) {
            var row = new CompanySettings();
            row.touch(scope.userId(), clock.instant());
            settings.saveAndFlush(row);
        }
        // Plain SQL so the settings' own version does not move and nobody's settings save clashes with this.
        var row = jdbc.queryForMap("""
                update company_settings set next_employee_number = next_employee_number + 1
                where tenant_id = ?
                returning employee_id_prefix as prefix, employee_id_digits as digits,
                          next_employee_number - 1 as number
                """, scope.tenantId());
        return CompanySettings.employeeId((String) row.get("prefix"), ((Number) row.get("digits")).intValue(),
                ((Number) row.get("number")).intValue());
    }
}

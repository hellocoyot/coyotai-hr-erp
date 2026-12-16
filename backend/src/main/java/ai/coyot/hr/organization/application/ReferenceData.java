package ai.coyot.hr.organization.application;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Countries and their registration numbers: data, shared by all companies. */
@Service
public class ReferenceData {

    public record Country(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String currency,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String timeZone,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int fiscalYearStartMonth) {
    }

    public record RegistrationType(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String countryCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label) {
    }

    private final JdbcTemplate jdbc;

    ReferenceData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Country> countries() {
        return jdbc.query("select * from countries order by name", (row, i) -> new Country(row.getString("code"),
                row.getString("name"), row.getString("currency"), row.getString("time_zone"),
                row.getInt("fiscal_year_start_month")));
    }

    public Optional<Country> country(String code) {
        return countries().stream().filter(c -> c.code().equals(code)).findFirst();
    }

    public List<RegistrationType> registrationTypes() {
        return jdbc.query("select * from registration_types order by country_code, sort_order",
                (row, i) -> new RegistrationType(row.getString("country_code"), row.getString("code"),
                        row.getString("label")));
    }

    public List<RegistrationType> registrationTypes(String countryCode) {
        return registrationTypes().stream().filter(t -> t.countryCode().equals(countryCode)).toList();
    }
}

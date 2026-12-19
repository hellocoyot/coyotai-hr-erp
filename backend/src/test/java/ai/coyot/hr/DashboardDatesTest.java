package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Known-answer checks for the dashboard's "next birthday / anniversary" day, with no database. */
class DashboardDatesTest {

    private static LocalDate next(String date, String today) throws Exception {
        var method = Class.forName("ai.coyot.hr.employee.application.HrDashboardService")
                .getDeclaredMethod("nextOccurrence", LocalDate.class, LocalDate.class);
        method.setAccessible(true);
        return (LocalDate) method.invoke(null, LocalDate.parse(date), LocalDate.parse(today));
    }

    @Test
    void todayCountsAndAPassedDayMovesToNextYear() throws Exception {
        assertThat(next("1990-06-15", "2026-06-15")).isEqualTo(LocalDate.parse("2026-06-15"));
        assertThat(next("1990-06-15", "2026-06-16")).isEqualTo(LocalDate.parse("2027-06-15"));
        assertThat(next("1990-12-31", "2026-12-31")).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(next("1990-01-02", "2026-12-31")).isEqualTo(LocalDate.parse("2027-01-02"));
    }

    @Test
    void aLeapDayFallsOnThe28thInOtherYears() throws Exception {
        assertThat(next("2000-02-29", "2027-02-01")).isEqualTo(LocalDate.parse("2027-02-28"));
        assertThat(next("2000-02-29", "2027-03-01")).isEqualTo(LocalDate.parse("2028-02-29"));
        assertThat(next("2000-02-29", "2028-02-10")).isEqualTo(LocalDate.parse("2028-02-29"));
    }
}

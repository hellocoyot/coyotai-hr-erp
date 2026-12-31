package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Extra shifts in the reports of step 2.9: the overtime report agrees with the month totals. */
class ReportsExtraWorkTest extends WorkingHoursSupport {

    private static final String DAYS = "/run?size=50&f.from=2026-12-28&f.to=2026-12-31&f.employee=";

    @Test
    void anExtraShiftIsOvertimeOnlyWhenItCountsAsThat() throws Exception {
        var shifts = hospital("morning");
        added(TUESDAY, shifts.get("evening"));
        works("+I06:00", "+O22:00");
        extraIs(TUESDAY, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(lines()).containsExactly(List.of("Extra shift Evening", 0.0, 8.0));
        var request = JsonPath.<String>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id");
        approve(mgr, request, "{}").andExpect(status().is2xxSuccessful());
        assertThat(lines()).containsExactly(List.of("Extra shift Evening", 8.0, 0.0));
        var totals = read(admin, "/api/v1/reports/attendance-totals" + DAYS + ashaId + "&columns=extraOvertime");
        assertThat(JsonPath.<Double>read(totals, "$.rows[0][0]")).isEqualTo(8.0);
        var branches = read(admin, "/api/v1/reports/attendance-branches/run?f.from=2026-12-28&f.to=2026-12-31&columns=name,extraOvertime,worked");
        assertThat(JsonPath.<List<Object>>read(branches, "$.totalRow")).containsExactly("Total", 8.0, 16.0);
        // As a second shift it is no overtime.
        rules(",\"extraShifts\":true,\"extraShiftCounts\":\"SECOND_SHIFT\"", TUESDAY);
        assertThat(lines()).isEmpty();
    }

    /** What, approved hours and waiting hours of each line. */
    private List<List<Object>> lines() throws Exception {
        var text = read(admin, "/api/v1/reports/overtime" + DAYS + ashaId + "&columns=kind,approved,waiting");
        return JsonPath.<List<List<Object>>>read(text, "$.rows").stream()
                .map(r -> r.stream().map(v -> v == null ? (Object) 0.0 : v).toList()).toList();
    }
}

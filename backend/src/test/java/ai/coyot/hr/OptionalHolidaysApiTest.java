package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Optional holidays that people pick, and the leave calendar. Today is Monday 2 November 2026; Sunday is the weekly off. */
class OptionalHolidaysApiTest extends LeaveApiSupport {

    private static final String MINE = "/api/v1/me/time/optional-holidays/";
    private static final LocalDate TUESDAY = LocalDate.of(2026, 11, 10);

    @Autowired ai.coyot.hr.attendance.infrastructure.OptionalHolidayPickRepository pickRows;

    private String list;
    private String festival;

    @BeforeEach
    void calendarWithThree() throws Exception {
        list = created("/api/v1/holiday-calendars", "{\"name\":\"Kerala\",\"year\":2026,\"optionalLimit\":2}");
        send(admin, put("/api/v1/holiday-calendars/" + list + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        festival = optional("2026-11-10", "Festival");
        optional("2026-11-17", "Harvest");
        optional("2026-11-24", "Lights");
        optional("2026-11-15", "On a Sunday");
    }

    @Test
    void aPickedDayIsAHolidayUpToTheLimit() throws Exception {
        pick("2026-11-10");
        pick("2026-11-10"); // tapped twice
        refused(asha, put(MINE + "2026-11-15"), "", "optional.weekly-off");
        refused(asha, put(MINE + "2026-11-11"), "", "optional.not-there");
        pick("2026-11-17");
        refused(asha, put(MINE + "2026-11-24"), "", "optional.limit");
        var time = JsonPath.parse(read(asha, "/api/v1/me/time?year=2026"));
        assertThat(time.<Integer>read("$.optionalPicked")).isEqualTo(2);
        assertThat(time.<Integer>read("$.optionalLimit")).isEqualTo(2);
        assertThat(time.<List<Boolean>>read("$.holidays[*].picked")).containsExactly(true, false, true, false);
        assertThat(time.<List<Boolean>>read("$.holidays[*].canChange")).containsExactly(true, false, true, false);
        assertThat(told(mgr, "attendance.optional-holiday")).isEqualTo(2);
        send(asha, delete(MINE + "2026-11-17"), "").andExpect(status().isNoContent());
        pick("2026-11-24");
        // On the day itself, and after it, the person cannot change it any more.
        at(TUESDAY.minusDays(1), 23);
        assertThat(JsonPath.<Boolean>read(read(asha, "/api/v1/me/time?year=2026"), "$.holidays[0].canChange")).isTrue();
        at(TUESDAY, 9);
        refused(asha, delete(MINE + "2026-11-10"), "", "optional.too-late");
        at(TUESDAY.plusDays(1), 12);
        assertThat(JsonPath.<String>read(day(ashaId, TUESDAY), "$.status")).isEqualTo("HOLIDAY");
        assertThat(JsonPath.<String>read(day(mgrId, TUESDAY), "$.status")).isEqualTo("ABSENT");
    }

    @Test
    void ofTwoPicksAtTheSameMomentOnlyOneGetsTheLastPlace() throws Exception {
        pick("2026-11-10");
        try (var two = Executors.newFixedThreadPool(2)) {
            var first = two.submit(() -> send(asha, put(MINE + "2026-11-17"), "").andReturn().getResponse().getStatus());
            var second = two.submit(() -> send(asha, put(MINE + "2026-11-24"), "").andReturn().getResponse().getStatus());
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(204, 400);
        }
    }

    @Test
    void approvedLeaveOnThatDayIsGivenBackAndTakenAgainWhenUndone() throws Exception {
        var before = (Double) kind("Casual leave").get("available");
        taken("2026-11-09", "2026-11-11");
        assertThat(kind("Casual leave")).containsEntry("available", before - 3);
        pick("2026-11-10");
        assertThat(kind("Casual leave")).containsEntry("available", before - 2);
        send(asha, delete(MINE + "2026-11-10"), "").andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).containsEntry("available", before - 3);
    }

    @Test
    void hrPicksForSomeoneAlsoAfterwardsUntilTheMonthIsLocked() throws Exception {
        var path = "/api/v1/employees/" + ashaId + "/optional-holidays";
        at(LocalDate.of(2026, 11, 12), 12);
        assertThat(JsonPath.<String>read(day(ashaId, TUESDAY), "$.status")).isEqualTo("ABSENT");
        refused(asha, put(MINE + "2026-11-10"), "", "optional.too-late");
        send(mgr, put(path + "/2026-11-10"), "").andExpect(status().isForbidden());
        send(asha, put(path + "/2026-11-10"), "").andExpect(status().isForbidden());
        send(hr, put(path + "/2026-11-10"), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(day(ashaId, TUESDAY), "$.status")).isEqualTo("HOLIDAY");
        assertThat(told(asha, "attendance.optional-holiday-by-hr")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(read(hr, path + "?year=2026"), "$.picked")).isEqualTo(1);
        send(hr, put(path + "/2026-11-17"), "").andExpect(status().isNoContent());
        refused(hr, put(path + "/2026-11-24"), "", "optional.limit");
        at(LocalDate.of(2026, 12, 4), 12);
        lock("2026-11-01").andExpect(status().isNoContent());
        refused(hr, delete(path + "/2026-11-10"), "", "month.locked");
        assertThat(JsonPath.<List<Boolean>>read(read(hr, path + "?year=2026"), "$.days[*].canChange")).containsOnly(false);
        // Neither can the holiday itself be taken out of a locked month.
        send(admin, delete("/api/v1/holiday-calendars/" + list + "/holidays/" + festival), "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("month.locked"));
        // For the own record HR needs a Company admin.
        var hrId = employee("Hema");
        job(hrId, kochi, "2026-01-01", "ACTIVE", null);
        link(hrId, hr);
        send(hr, put("/api/v1/employees/" + hrId + "/optional-holidays/2026-11-24"), "").andExpect(status().isForbidden());
    }

    @Test
    void workOnAPickedHolidayEarnsACompOff() throws Exception {
        rule(type("Compensatory off"), "WORKED", "null", ",\"compOffValidDays\":60");
        pick("2026-11-10");
        at(TUESDAY, 23);
        punches("2026-11-10", "09:00", "18:00");
        at(TUESDAY.plusDays(1), 6);
        while (!inbox(mgr).isEmpty()) {
            approve(mgr, inbox(mgr).getFirst()).andExpect(status().is2xxSuccessful());
        }
        assertThat(kind("Compensatory off")).containsEntry("available", 1.0);
    }

    @Test
    void aPickFallsAwayWithItsHolidayBranchOrWeeklyOff() throws Exception {
        pick("2026-11-10");
        pick("2026-11-17");
        var version = JsonPath.<List<Integer>>read(read(admin, "/api/v1/holiday-calendars/" + list + "/holidays"), "$[?(@.id=='" + festival + "')].version").getFirst();
        // Renamed: nothing happens. Made public: no message, and the pick is free again.
        send(admin, put("/api/v1/holiday-calendars/" + list + "/holidays/" + festival),
                "{\"date\":\"2026-11-10\",\"name\":\"Big festival\",\"optional\":true,\"version\":" + version + "}").andExpect(status().isNoContent());
        assertThat(picked()).isEqualTo(2);
        send(admin, put("/api/v1/holiday-calendars/" + list + "/holidays/" + festival),
                "{\"date\":\"2026-11-10\",\"name\":\"Big festival\",\"optional\":false,\"version\":" + (version + 1) + "}").andExpect(status().isNoContent());
        assertThat(picked()).isEqualTo(1);
        assertThat(told(asha, "attendance.optional-holiday-removed")).isZero();
        // Another branch, without this calendar, from the day before.
        var goa = branch("Goa", INDIA, entity);
        job(ashaId, goa, "2026-11-16", "ACTIVE", mgrId);
        assertThat(told(asha, "attendance.optional-holiday-removed")).isEqualTo(1);
        assertThat(picked()).isZero();
        assertThat(rows()).isEmpty();
    }

    @Test
    void aHolidayTakenOutTakesThePickAndTheDayBecomesWorkAgain() throws Exception {
        pick("2026-11-10");
        at(LocalDate.of(2026, 11, 12), 12);
        send(admin, delete("/api/v1/holiday-calendars/" + list + "/holidays/" + festival), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(day(ashaId, TUESDAY), "$.status")).isEqualTo("ABSENT");
        assertThat(told(asha, "attendance.optional-holiday-removed")).isEqualTo(1);
    }

    @Test
    void aLowerLimitLeavesPicksAloneAndANewcomerHasTheWholeLimitFromJoining() throws Exception {
        pick("2026-11-10");
        pick("2026-11-17");
        var version = JsonPath.<List<Integer>>read(read(admin, "/api/v1/holiday-calendars"), "$[?(@.id=='" + list + "')].version").getFirst();
        send(admin, put("/api/v1/holiday-calendars/" + list), "{\"name\":\"Kerala\",\"year\":2026,\"optionalLimit\":1,\"version\":" + version + "}")
                .andExpect(status().isNoContent());
        assertThat(picked()).isEqualTo(2);
        var newId = employee("Nina");
        job(newId, kochi, "2026-11-16", "ACTIVE", mgrId);
        var days = JsonPath.parse(read(hr, "/api/v1/employees/" + newId + "/optional-holidays?year=2026"));
        assertThat(days.<List<String>>read("$.days[*].date")).containsExactly("2026-11-17", "2026-11-24");
        assertThat(days.<Integer>read("$.limit")).isEqualTo(1);
    }

    @Test
    void anotherCompanyCannotTouchThePicks() throws Exception {
        pick("2026-11-10");
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(other, () -> pickRows.findAll())).isEmpty();
        assertThat(inCompany(other, () -> jdbc.queryForObject("select count(*) from optional_holiday_picks where tenant_id = ?", Integer.class, company))).isZero();
        assertThat(inCompany(other, () -> jdbc.update("update optional_holiday_picks set active = false where tenant_id = ?", company))).isZero();
        assertThat(inCompany(other, () -> jdbc.update("delete from optional_holiday_picks where tenant_id = ?", company))).isZero();
        assertThat(rows()).hasSize(1);
    }

    // ----- the calendar -----

    @Test
    void managersAndHrSeeKindsAndWaitingLeaveColleaguesOnlyNames() throws Exception {
        var bela = person(false);
        var belaId = employee("Bela"); // same department and branch as Asha, another manager
        job(belaId, kochi, "2026-01-01", "ACTIVE", null);
        link(belaId, bela);
        var goa = branch("Goa", INDIA, entity);
        var chitra = person(false);
        var chitraId = employee("Chitra"); // same department, another branch
        job(chitraId, goa, "2026-01-01", "ACTIVE", null);
        link(chitraId, chitra);
        taken("2026-11-06", "2026-11-09"); // Friday to Monday; the Sunday is a day off
        takes(half(casual, "2026-11-12", "FIRST"));
        asked(ask(casual, "2026-11-20", "2026-11-20")); // waits
        pick("2026-11-10");

        var month = "?month=2026-11-01";
        var mine = JsonPath.parse(read(mgr, "/api/v1/leave-calendar" + month));
        assertThat(mine.<Boolean>read("$.hasTeam")).isTrue();
        assertThat(mine.<String>read("$.offsOf")).isEqualTo("Kochi");
        assertThat(mine.<List<Object>>read("$.days")).hasSize(30);
        assertThat(mine.<Boolean>read("$.days[7].weeklyOff")).isTrue();
        assertThat(mine.<List<Object>>read("$.days[7].people")).as("Sunday").isEmpty();
        assertThat(mine.<Map<String, Object>>read("$.days[5].people[0]")).containsEntry("name", "Asha Test").containsEntry("leaveType", "Casual leave")
                .containsEntry("part", "FULL").containsEntry("waiting", false);
        assertThat(mine.<String>read("$.days[11].people[0].part")).isEqualTo("FIRST");
        assertThat(mine.<Boolean>read("$.days[19].people[0].waiting")).isTrue();
        assertThat(mine.<Map<String, Object>>read("$.days[9].people[0]")).containsEntry("leaveType", null).containsEntry("waiting", false);
        assertThat(mine.jsonString()).doesNotContain("Family").doesNotContain("reason");

        // HR of one branch sees that branch only.
        give(hr, ai.coyot.hr.access.domain.BuiltinRole.HR_MANAGER, ai.coyot.hr.access.domain.ScopeType.BRANCHES, List.of(UUID.fromString(goa)));
        assertThat(JsonPath.<List<Object>>read(read(hr, "/api/v1/leave-calendar" + month), "$.days[*].people[*]")).isEmpty();
        give(hr, ai.coyot.hr.access.domain.BuiltinRole.HR_MANAGER, ai.coyot.hr.access.domain.ScopeType.BRANCHES, List.of(UUID.fromString(kochi)));
        assertThat(JsonPath.<List<Object>>read(read(hr, "/api/v1/leave-calendar" + month), "$.days[*].people[*]")).hasSize(6);
        assertThat(JsonPath.<List<Object>>read(read(hr, "/api/v1/leave-calendar" + month + "&branch=" + goa), "$.days[*].people[*]")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(read(hr, "/api/v1/leave-calendar" + month + "&team=true"), "$.days[*].people[*]")).isEmpty();
        // Someone who manages nobody has no such page.
        send(bela, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/leave-calendar" + month), "").andExpect(status().isForbidden());

        var away = JsonPath.parse(read(bela, LEAVE + "/away" + month));
        assertThat(away.<String>read("$.department")).isEqualTo("Care");
        assertThat(away.<List<List<Map<String, Object>>>>read("$.days[*].people").stream().filter(p -> !p.isEmpty()).count())
                .as("6, 7, 9 leave, 10 optional holiday, 12 half; not the waiting day").isEqualTo(5);
        assertThat(away.<Map<String, Object>>read("$.days[5].people[0]")).isEqualTo(Map.of("name", "Asha Test", "half", false));
        assertThat(away.<Map<String, Object>>read("$.days[9].people[0]")).isEqualTo(Map.of("name", "Asha Test", "half", false));
        assertThat(away.<Map<String, Object>>read("$.days[11].people[0]")).isEqualTo(Map.of("name", "Asha Test", "half", true));
        assertThat(JsonPath.<List<Object>>read(read(chitra, LEAVE + "/away" + month), "$.days[*].people[*]")).as("another branch").isEmpty();
        assertThat(JsonPath.<List<Object>>read(read(asha, LEAVE + "/away" + month), "$.days[*].people[*]")).as("not oneself").isEmpty();
    }

    // ----- helpers -----

    private String optional(String date, String name) throws Exception {
        return created("/api/v1/holiday-calendars/" + list + "/holidays", "{\"date\":\"" + date + "\",\"name\":\"" + name + "\",\"optional\":true}");
    }

    private void pick(String date) throws Exception {
        send(asha, put(MINE + date), "").andExpect(status().isNoContent());
    }

    private int picked() throws Exception {
        return JsonPath.read(read(hr, "/api/v1/employees/" + ashaId + "/optional-holidays?year=2026"), "$.picked");
    }

    private List<UUID> rows() {
        return inCompany(company, () -> pickRows.findAll().stream().filter(p -> p.isActive()).map(p -> p.getId()).toList());
    }
}

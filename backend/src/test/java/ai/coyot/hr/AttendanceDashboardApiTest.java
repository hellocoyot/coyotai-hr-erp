package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.attendance.domain.AttendanceLock;
import ai.coyot.hr.attendance.infrastructure.AttendanceLockRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceSettingsRepository;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Step 2.8: the attendance and leave cards of the HR dashboard. Asha and her manager Mira work 09:00 to 18:00 in Kochi
 * with 10 minutes of grace; Sunday is off. The clock is moved, and the hourly job runs each time.
 */
class AttendanceDashboardApiTest extends LeaveApiSupport {

    private static final String CARDS = "/api/v1/dashboard/attendance";
    private static final String ON_LEAVE = "/api/v1/dashboard/leave";
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);

    @Autowired AttendanceLockRepository lockRows;
    @Autowired AttendanceSettingsRepository settingRows;

    // ----- absent and late today -----

    @Test
    void someoneIsAbsentHalfAnHourAfterTheShiftBeganAndLateOnceTheyCome() throws Exception {
        now(TUESDAY, "09:29");
        assertThat(absent()).isEmpty();
        now(TUESDAY, "09:30");
        assertThat(absent()).containsExactly("Asha Test", "Mira Test");
        assertThat(cards().<Integer>read("$.absentAfterMinutes")).isEqualTo(30);
        assertThat(cards().<Map<String, Object>>read("$.absent.items[0]")).containsEntry("shiftName", "Shift")
                .containsEntry("expectedAt", "09:00:00").containsEntry("leaveWaiting", false).containsEntry("employeeId", ashaId);
        assertThat(late()).isEmpty();

        now(TUESDAY, "09:46");
        hrPunch(ashaId, "IN", TUESDAY, "09:45");
        hrPunch(mgrId, "IN", TUESDAY, "09:10"); // the last minute of grace
        assertThat(absent()).isEmpty();
        assertThat(late()).containsExactly("Asha Test");
        assertThat(cards().<Integer>read("$.late.items[0].lateMinutes")).isEqualTo(45);
        // Going home does not change it, and the next morning begins anew.
        now(TUESDAY, "18:05");
        hrPunch(ashaId, "OUT", TUESDAY, "18:00");
        assertThat(late()).containsExactly("Asha Test");
        now(TUESDAY.plusDays(1), "08:00");
        assertThat(late()).isEmpty();
        assertThat(absent()).isEmpty();
    }

    @Test
    void someoneWhoNeverCameStaysAbsentAllDayAndTheCompanysOwnTimeCounts() throws Exception {
        now(TUESDAY, "23:50");
        assertThat(absent()).containsExactly("Asha Test", "Mira Test");
        asCompany(() -> {
            var settings = settingRows.findAll().stream().findFirst().orElseGet(ai.coyot.hr.attendance.domain.AttendanceSettings::new);
            settings.setMissingInAlertMinutes(90);
            settings.touch(admin.id(), Instant.now());
            return settingRows.saveAndFlush(settings).getId();
        });
        now(TUESDAY.plusDays(1), "10:29");
        assertThat(absent()).isEmpty();
        now(TUESDAY.plusDays(1), "10:30");
        assertThat(absent()).hasSize(2);
        assertThat(cards().<Integer>read("$.absentAfterMinutes")).isEqualTo(90);
    }

    @Test
    void aDayNobodyExpectsThemOnIsNotAbsence() throws Exception {
        holiday("2026-11-10");
        var goa = branch("Goa", INDIA, entity); // no shift there
        job(employee("Nora"), goa, "2026-01-01", "ACTIVE", null);
        job(employee("Lena"), kochi, "2026-01-01", "EXITED", null);
        job(employee("Tara"), kochi, "2026-11-11", "ACTIVE", null); // joins on the Wednesday
        var free = employee("Fay");
        job(free, kochi, "2026-01-01", "ACTIVE", null);
        var flexible = created("/api/v1/shifts", "{\"name\":\"Free\",\"code\":\"F\",\"flexible\":true,\"startTime\":\"07:00\",\"endTime\":\"19:00\",\"breakMinutes\":0,"
                + "\"fullDayMinutes\":480,\"halfDayMinutes\":240,\"lateGraceMinutes\":0,\"earlyGraceMinutes\":0}");
        send(admin, put("/api/v1/employees/" + free + "/shifts"), "{\"shiftId\":\"" + flexible + "\",\"validFrom\":\"2026-01-01\"}")
                .andExpect(status().is2xxSuccessful());

        now(LocalDate.of(2026, 11, 8), "12:00");
        assertThat(absent()).as("weekly off").isEmpty();
        now(LocalDate.of(2026, 11, 9), "12:00");
        assertThat(absent()).as("a working day").containsExactly("Asha Test", "Mira Test");
        now(LocalDate.of(2026, 11, 10), "12:00");
        assertThat(absent()).as("holiday").isEmpty();
        now(LocalDate.of(2026, 11, 11), "12:00");
        assertThat(absent()).as("Tara joined").containsExactly("Asha Test", "Mira Test", "Tara Test");
    }

    @Test
    void onAHalfDayWeeklyOffOnlyTheEndOfTheDayCanTell() throws Exception {
        var saturday = LocalDate.of(2026, 11, 7);
        send(admin, put("/api/v1/employees/" + ashaId + "/working-time/weekly-offs"),
                "{\"weeklyOffs\":[{\"dayOfWeek\":6,\"weeks\":[1,2,3,4,5],\"halfDay\":true}],\"validFrom\":\"2026-11-02\"}").andExpect(status().is2xxSuccessful());
        now(saturday, "15:00");
        assertThat(absent()).containsExactly("Mira Test"); // Kochi works the whole Saturday
        now(saturday.plusDays(1), "12:00");
        assertThat(absent()).as("her own pattern has no free Sunday").containsExactly("Asha Test");
        assertThat(statusOf(saturday)).isEqualTo("ABSENT");
    }

    @Test
    void aNightShiftBelongsToTheEveningItBegins() throws Exception {
        nightShiftFor(ashaId, MONDAY);
        now(MONDAY, "20:00");
        assertThat(absent()).containsExactly("Mira Test");
        now(MONDAY, "21:30");
        assertThat(absent()).containsExactly("Mira Test", "Asha Test"); // by the hour they were expected
        now(TUESDAY, "02:00");
        assertThat(absent()).isEmpty();
        now(TUESDAY, "21:45");
        hrPunch(ashaId, "IN", TUESDAY, "21:40");
        assertThat(late()).containsExactly("Asha Test");
        assertThat(absent()).containsExactly("Mira Test");
    }

    @Test
    void someoneStillAtWorkSinceYesterdayIsNotAbsent() throws Exception {
        nightShiftFor(ashaId, MONDAY);
        now(MONDAY, "21:05");
        hrPunch(ashaId, "IN", MONDAY, "21:00");
        send(admin, put("/api/v1/employees/" + ashaId + "/shifts"), "{\"shiftId\":\"" + office() + "\",\"validFrom\":\"" + TUESDAY + "\"}")
                .andExpect(status().is2xxSuccessful());
        now(TUESDAY, "09:40");
        assertThat(statusOf(MONDAY)).isEqualTo("IN_PROGRESS");
        assertThat(absent()).containsExactly("Mira Test");
    }

    // ----- leave -----

    @Test
    void approvedLeaveIsLeaveAndWaitingLeaveIsAbsenceWithANote() throws Exception {
        var id = asked(ask(casual, "2026-11-05", "2026-11-05"));
        now(LocalDate.of(2026, 11, 5), "10:00");
        assertThat(onLeave()).isEmpty();
        assertThat(cards().<List<Boolean>>read("$.absent.items[?(@.name=='Asha Test')].leaveWaiting")).containsExactly(true);
        assertThat(cards().<List<Boolean>>read("$.absent.items[?(@.name=='Mira Test')].leaveWaiting")).containsExactly(false);

        approveAll((String) request(id).get("approvalRequestId"));
        assertThat(absent()).containsExactly("Mira Test");
        assertThat(onLeave()).containsExactly("Asha Test");
        assertThat(leave().<Map<String, Object>>read("$.items[0].leave[0]")).containsEntry("leaveType", "Casual leave").containsEntry("part", "FULL");
        assertThat(leave().jsonString()).doesNotContain("Family"); // never the reason
        now(LocalDate.of(2026, 11, 6), "10:00");
        assertThat(onLeave()).isEmpty();
    }

    @Test
    void withAMorningOfLeaveSomeoneIsExpectedInTheAfternoon() throws Exception {
        takes(half(casual, "2026-11-04", "FIRST"));
        takes(half(casual, "2026-11-05", "SECOND"));
        now(LocalDate.of(2026, 11, 4), "13:59");
        assertThat(absent()).containsExactly("Mira Test");
        assertThat(leave().<Map<String, Object>>read("$.items[0].leave[0]")).containsEntry("part", "FIRST");
        now(LocalDate.of(2026, 11, 4), "14:00");
        assertThat(absent()).containsExactly("Mira Test", "Asha Test");
        assertThat(cards().<String>read("$.absent.items[1].expectedAt")).isEqualTo("13:30:00");
        assertThat(cards().<Boolean>read("$.absent.items[1].leaveWaiting")).isFalse();
        assertThat(onLeave()).as("in both lists").containsExactly("Asha Test");
        // Late for the half that is worked.
        now(LocalDate.of(2026, 11, 4), "14:15");
        hrPunch(ashaId, "IN", LocalDate.of(2026, 11, 4), "14:10");
        assertThat(cards().<Integer>read("$.late.items[0].lateMinutes")).isEqualTo(40);
        // The afternoon off: expected at the usual time.
        now(LocalDate.of(2026, 11, 5), "09:30");
        assertThat(absent()).containsExactly("Asha Test", "Mira Test");
        assertThat(cards().<String>read("$.absent.items[0].expectedAt")).isEqualTo("09:00:00");
    }

    @Test
    void leaveOverAWeeklyOffAndOptionalHolidaysAreNotLeave() throws Exception {
        taken("2026-11-06", "2026-11-09"); // Friday to Monday
        var list = created("/api/v1/holiday-calendars", "{\"name\":\"Kerala\",\"year\":2026,\"optionalLimit\":2}");
        send(admin, put("/api/v1/holiday-calendars/" + list + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        created("/api/v1/holiday-calendars/" + list + "/holidays", "{\"date\":\"2026-11-10\",\"name\":\"Festival\",\"optional\":true}");
        send(asha, put("/api/v1/me/time/optional-holidays/2026-11-10"), "").andExpect(status().isNoContent());
        now(LocalDate.of(2026, 11, 7), "12:00");
        assertThat(onLeave()).as("Saturday").containsExactly("Asha Test");
        now(LocalDate.of(2026, 11, 8), "12:00");
        assertThat(onLeave()).as("Sunday").isEmpty();
        now(LocalDate.of(2026, 11, 10), "12:00");
        assertThat(onLeave()).as("optional holiday").isEmpty();
        assertThat(absent()).containsExactly("Mira Test");
    }

    // ----- missing punches -----

    @Test
    void aMissingPunchIsListedForThirtyDaysOnceTheDayIsOver() throws Exception {
        now(MONDAY, "18:30");
        hrPunch(ashaId, "IN", MONDAY, "09:00");
        hrPunch(mgrId, "IN", MONDAY, "09:00");
        assertThat(missing()).as("today is not over").isEmpty();
        now(TUESDAY, "18:30");
        hrPunch(ashaId, "IN", TUESDAY, "09:00");
        assertThat(missing()).containsExactly("Asha Test", "Mira Test");
        assertThat(cards().<Integer>read("$.missingPunches.items[0].days")).isEqualTo(1);
        now(TUESDAY.plusDays(1), "08:00");
        assertThat(cards().<Map<String, Object>>read("$.missingPunches.items[0]")).containsEntry("name", "Asha Test")
                .containsEntry("days", 2).containsEntry("lastDay", TUESDAY.toString());
        assertThat(cards().<Integer>read("$.missingPunches.count")).as("each person once").isEqualTo(2);
        // Put right: gone.
        hrPunch(ashaId, "OUT", TUESDAY, "18:00");
        assertThat(cards().<List<Integer>>read("$.missingPunches.items[?(@.name=='Asha Test')].days")).containsExactly(1);
        at(MONDAY.plusDays(30), 8);
        assertThat(missing()).as("30 days ago").containsExactly("Asha Test", "Mira Test");
        at(MONDAY.plusDays(31), 8);
        assertThat(missing()).as("31 days ago").isEmpty();
    }

    /** From 28 December on, work on a day off is asked for; its punches must be complete too. */
    @Test
    void agreedWorkOnADayOffWithoutAPunchOutIsAMissingPunchOnce() throws Exception {
        var sunday = LocalDate.of(2027, 1, 10);
        now(sunday.minusDays(3), "12:00");
        var made = send(mgr, post("/api/v1/attendance/extra-work"), "{\"employeeId\":\"" + ashaId + "\",\"kind\":\"DAY_OFF\",\"date\":\"" + sunday
                + "\",\"startTime\":\"09:00\",\"endTime\":\"18:00\",\"reason\":\"Stock count\"}").andExpect(status().isCreated()).andReturn();
        send(asha, post("/api/v1/attendance/extra-work/" + JsonPath.<String>read(made.getResponse().getContentAsString(), "$.id") + "/answer"),
                "{\"accept\":true}").andExpect(status().isNoContent());
        now(sunday, "12:00");
        assertThat(absent()).as("a day off, although work was agreed").isEmpty();
        hrPunch(ashaId, "IN", sunday, "09:00");
        now(sunday.plusDays(1), "12:00");
        assertThat(cards().<List<Map<String, Object>>>read("$.missingPunches.items")).hasSize(1).first()
                .satisfies(i -> assertThat(i).containsEntry("name", "Asha Test").containsEntry("days", 1).containsEntry("lastDay", sunday.toString()));
    }

    @Test
    void aLockedMonthIsLeftOutAndSomeoneWhoLeftStaysUntilItIsPutRight() throws Exception {
        now(MONDAY, "18:30");
        hrPunch(ashaId, "IN", MONDAY, "09:00");
        now(TUESDAY, "08:00");
        job(ashaId, kochi, TUESDAY.toString(), "EXITED", mgrId);
        now(TUESDAY, "12:00");
        assertThat(missing()).containsExactly("Asha Test");
        assertThat(absent()).as("someone who left is not absent").containsExactly("Mira Test");
        var lock = new AttendanceLock(UUID.fromString(entity), LocalDate.of(2026, 11, 1));
        asCompany(() -> {
            lock.setLocked(true);
            lock.touch(admin.id(), Instant.now());
            return lockRows.saveAndFlush(lock).getId();
        });
        assertThat(missing()).isEmpty();
    }

    // ----- the month -----

    @Test
    void theMonthAddsUpWhatTheAttendancePageShows() throws Exception {
        now(LocalDate.of(2026, 11, 1), "12:00");
        assertThat(cards().<Map<String, Object>>read("$.month")).containsEntry("month", "2026-11-01").containsEntry("upTo", null)
                .containsEntry("present", 0);
        clock.now = MONDAY.atTime(8, 0).atZone(INDIA).toInstant();
        takes(half(casual, "2026-11-05", "FIRST")); // Thursday: the other half is not worked
        taken("2026-11-06", "2026-11-06");
        at(LocalDate.of(2026, 11, 10), 12);
        punches("2026-11-02", "09:00", "20:00"); // full, and two hours over
        punches("2026-11-03", "10:00", "19:00"); // full and late; in November an hour after the shift is still overtime
        punches("2026-11-04", "09:00", "13:30"); // half
        hrPunch(ashaId, "IN", LocalDate.of(2026, 11, 7), "09:00"); // missing
        hrPunch(ashaId, "IN", LocalDate.of(2026, 11, 10), "10:30"); // today: late, but not in the month yet
        hrPunch(mgrId, "IN", LocalDate.of(2026, 11, 2), "09:00");
        hrPunch(mgrId, "OUT", LocalDate.of(2026, 11, 2), "18:00");
        assertThat(cards().<Integer>read("$.month.overtimeMinutes")).as("not approved yet").isZero();
        for (var id : inbox(mgr)) {
            approve(mgr, id).andExpect(status().is2xxSuccessful());
        }
        // Asha: 2 full, 1 half, half a day and Monday the 9th absent, 1.5 days of leave. Mira: 1 full, 6 absent.
        var month = cards().<Map<String, Object>>read("$.month");
        assertThat(month).containsEntry("upTo", "2026-11-09").containsEntry("present", 3).containsEntry("halfDays", 1)
                .containsEntry("lateArrivals", 1).containsEntry("missingPunches", 1).containsEntry("overtimeMinutes", 180);
        assertThat(((Number) month.get("absent")).doubleValue()).isEqualTo(7.5);
        assertThat(((Number) month.get("leaveDays")).doubleValue()).isEqualTo(1.5);

        var page = JsonPath.parse(totals("2026-11-01", "2026-11-09"));
        assertThat(sum(page, "present")).isEqualTo(3);
        assertThat(sum(page, "halfDays")).isEqualTo(1);
        assertThat(sum(page, "absent")).isEqualTo(7.5);
        assertThat(sum(page, "paidLeaveDays") + sum(page, "unpaidLeaveDays")).isEqualTo(1.5);
        assertThat(sum(page, "lateDays")).isEqualTo(1);
        assertThat(sum(page, "missingPunch")).isEqualTo(1);
        assertThat(((Number) month.get("overtimeMinutes")).doubleValue())
                .isEqualTo(sum(page, "overtimeApprovedMinutes") + sum(page, "extraOvertimeApprovedMinutes"));
    }

    // ----- branches, reach and modules -----

    @Test
    void todayIsTheDateAtEachBranch() throws Exception {
        var samoa = ZoneId.of("Pacific/Honolulu"); // 15 hours and a half behind India
        var island = branch("Island", samoa, entity);
        officeHoursAt(island);
        var kai = employee("Kai");
        job(kai, island, "2026-01-01", "ACTIVE", null);
        // Tuesday 10:00 in India is Monday 18:30 on the island: absent on two different dates.
        now(TUESDAY, "10:00");
        assertThat(absent()).containsExactly("Asha Test", "Kai Test", "Mira Test");
        assertThat(cards().<String>read("$.month.upTo")).as("over for everybody").isEqualTo("2026-11-01");
        assertThat(JsonPath.<String>read(read(hr, CARDS + "?branchId=" + kochi), "$.month.upTo")).isEqualTo(MONDAY.toString());
        // Tuesday 01:00 on the island: its Monday is over, and Kochi's Tuesday still runs.
        now(TUESDAY, "16:30");
        assertThat(absent()).containsExactly("Asha Test", "Mira Test");
    }

    @Test
    void theFiltersAndARoleOfOneBranchNarrowEveryCard() throws Exception {
        var goa = branch("Goa", INDIA, entity);
        officeHoursAt(goa);
        var gita = employee("Gita");
        job(gita, goa, "2026-01-01", "ACTIVE", null);
        now(MONDAY, "18:30");
        hrPunch(gita, "IN", MONDAY, "11:00");
        taken("2026-11-04", "2026-11-04");
        now(LocalDate.of(2026, 11, 4), "12:00");
        assertThat(absent()).containsExactly("Gita Test", "Mira Test");
        assertThat(names(CARDS + "?branchId=" + goa, "absent")).containsExactly("Gita Test");
        assertThat(names(CARDS + "?branchId=" + kochi, "missingPunches")).isEmpty();
        assertThat(names(CARDS + "?legalEntityId=" + entity, "absent")).hasSize(2);
        assertThat(names(CARDS + "?legalEntityId=" + UUID.randomUUID(), "absent")).isEmpty();
        assertThat(JsonPath.<Integer>read(read(hr, CARDS + "?branchId=" + goa), "$.month.lateArrivals")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(read(hr, CARDS + "?branchId=" + kochi), "$.month.lateArrivals")).isZero();
        assertThat(JsonPath.<Integer>read(read(hr, ON_LEAVE + "?branchId=" + goa), "$.count")).isZero();
        assertThat(JsonPath.<Integer>read(read(hr, ON_LEAVE + "?branchId=" + kochi), "$.count")).isEqualTo(1);

        give(hr, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(goa)));
        assertThat(absent()).containsExactly("Gita Test");
        assertThat(missing()).containsExactly("Gita Test");
        assertThat(onLeave()).isEmpty();
        assertThat(cards().<Integer>read("$.month.lateArrivals")).isEqualTo(1);
        assertThat(names(CARDS + "?branchId=" + kochi, "absent")).isEmpty();
    }

    @Test
    void onlyWhoMaySeeAttendanceOrLeaveGetsTheCardsAndNeverAnotherCompany() throws Exception {
        now(TUESDAY, "12:00");
        for (var path : List.of(CARDS, ON_LEAVE)) {
            for (var who : List.of(asha, mgr)) { // a manager has the team pages, not this dashboard
                send(who, get(path), "").andExpect(status().isForbidden());
            }
            give(hr, BuiltinRole.PAYROLL_ADMIN, ScopeType.COMPANY, List.of());
            read(hr, "/api/v1/dashboard/hr");
            send(hr, get(path), "").andExpect(status().isForbidden());
            give(hr, BuiltinRole.HR_EXECUTIVE, ScopeType.COMPANY, List.of());
            read(hr, path);
        }
        assertThat(absent()).hasSize(2);

        var mine = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var stranger = person(true);
        company = mine;
        for (var filter : List.of("", "?branchId=" + kochi, "?legalEntityId=" + entity)) {
            assertThat(JsonPath.<Integer>read(read(stranger, CARDS + filter), "$.absent.count")).isZero();
            assertThat(JsonPath.<Integer>read(read(stranger, ON_LEAVE + filter), "$.count")).isZero();
        }
    }

    // ----- helpers -----

    /** Moves the clock in Kochi; the hourly job has run. */
    private void now(LocalDate date, String time) {
        at(date.minusDays(1), 23);
        clock.now = date.atTime(LocalTime.parse(time)).atZone(INDIA).toInstant();
        asCompany(batch::calculateClosedDays);
    }

    private void nightShiftFor(String employeeId, LocalDate from) throws Exception {
        clock.now = from.atTime(12, 0).atZone(INDIA).toInstant();
        var night = created("/api/v1/shifts", shiftJson("21:00", "06:00", 60, 480, 240, null).replace("\"Shift\"", "\"Night\"").replace("\"S\"", "\"N\""));
        send(admin, put("/api/v1/employees/" + employeeId + "/shifts"), "{\"shiftId\":\"" + night + "\",\"validFrom\":\"" + from + "\"}")
                .andExpect(status().is2xxSuccessful());
    }

    private String office() throws Exception {
        return JsonPath.<List<String>>read(read(admin, "/api/v1/shifts"), "$..[?(@.name=='Shift')].id").getFirst();
    }

    private void officeHoursAt(String branch) throws Exception {
        send(admin, put("/api/v1/shifts/branch-defaults/" + branch), "{\"shiftId\":\"" + office() + "\"}").andExpect(status().isNoContent());
    }

    private DocumentContext cards() throws Exception {
        return JsonPath.parse(read(hr, CARDS));
    }

    private DocumentContext leave() throws Exception {
        return JsonPath.parse(read(hr, ON_LEAVE));
    }

    private List<String> names(String path, String list) throws Exception {
        return JsonPath.read(read(hr, path), "$." + list + ".items[*].name");
    }

    private List<String> absent() throws Exception {
        return names(CARDS, "absent");
    }

    private List<String> late() throws Exception {
        return names(CARDS, "late");
    }

    private List<String> missing() throws Exception {
        return names(CARDS, "missingPunches");
    }

    private List<String> onLeave() throws Exception {
        return leave().read("$.items[*].name");
    }

    private static double sum(DocumentContext totals, String field) {
        return totals.<List<Number>>read("$[*]." + field).stream().mapToDouble(Number::doubleValue).sum();
    }
}

package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceStartRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** "Attendance starts on" (docs/specs/2.3b-attendance-start-date.md): the days before the date stay empty. */
class AttendanceStartApiTest extends LeaveApiSupport {

    private static final String STARTS = "/api/v1/attendance/starts";
    private static final LocalDate START = LocalDate.of(2026, 12, 15);

    @Autowired AttendanceDayRepository dayRepository;
    @Autowired AttendanceStartRepository startRows;

    // ----- Anu's December: she joined on 1 January, and her company starts with the app on 15 December -----

    @Test
    void withoutADateTheDaysBeforeAreAbsentOnceTheMonthIsLocked() throws Exception {
        worksFromTheFifteenth();
        lock("2026-12-01").andExpect(status().isNoContent());
        assertThat(statuses(ashaId)).hasSize(31).containsEntry("2026-12-01", "ABSENT").containsEntry("2026-12-14", "ABSENT")
                .containsEntry("2026-12-06", "WEEKLY_OFF").containsEntry("2026-12-15", "PRESENT");
    }

    @Test
    void withTheDateTheDaysBeforeAreEmptyAndTheMonthCanBeLocked() throws Exception {
        setStart("2026-12-15");
        worksFromTheFifteenth();
        lock("2026-12-01").andExpect(status().isNoContent());
        var days = statuses(ashaId);
        assertThat(days).hasSize(17);
        assertThat(days.firstKey()).isEqualTo("2026-12-15");
        assertThat(days.values()).containsOnly("PRESENT", "WEEKLY_OFF");
        var totals = JsonPath.<List<Map<String, Object>>>read(totals("2026-12-01", "2026-12-31"), "$[?(@.employeeId=='" + ashaId + "')]").getFirst();
        assertThat(((Number) totals.get("absent")).doubleValue()).isZero();
        assertThat(totals).containsEntry("present", 15).containsEntry("weeklyOffs", 2).containsEntry("noShift", 0);
    }

    @Test
    void aProblemFromTheDateOnStillStopsTheLockAndOneBeforeItDoesNot() throws Exception {
        now("2026-12-31", 23);
        hrPunch(ashaId, "IN", LocalDate.of(2026, 12, 10), "09:00"); // tried out, and never punched out
        setStart("2026-12-15");
        worksFromTheFifteenth();
        hrPunch(ashaId, "IN", LocalDate.of(2026, 12, 27), "09:00");
        lock("2026-12-01").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.missing-punch"))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0]").value("Asha Test, 2026-12-27"));
        hrPunch(ashaId, "OUT", LocalDate.of(2026, 12, 27), "10:00");
        // Work on a day off found from the punches may wait for a decision; it is not about the empty days.
        assertThat(statuses(ashaId).firstKey()).isEqualTo("2026-12-15");
    }

    // ----- who and which day -----

    @Test
    void someoneWhoJoinsAfterTheDateBeginsWhenTheyJoin() throws Exception {
        setStart("2026-12-15");
        now("2026-12-31", 23);
        var nina = employee("Nina");
        job(nina, kochi, "2026-12-21", "ACTIVE", mgrId);
        recalculate(nina, "2026-12-01", "2026-12-31");
        assertThat(statuses(nina).firstKey()).isEqualTo("2026-12-21");
        assertThat(statuses(nina)).hasSize(11);
    }

    @Test
    void aMoveBetweenTwoLegalCompaniesFollowsTheDateOfEach() throws Exception {
        now("2026-12-31", 23);
        var second = entity("Second Pvt");
        var goa = branch("Goa", INDIA, second);
        var hours = created("/api/v1/shifts", shiftJson("09:00", "18:00", 60, 480, 240, null).replace("\"Shift\"", "\"Goa\"").replace("\"S\"", "\"G\""));
        send(admin, put("/api/v1/shifts/branch-defaults/" + goa), "{\"shiftId\":\"" + hours + "\",\"validFrom\":\"2026-01-01\"}").andExpect(status().isNoContent());
        job(ashaId, goa, "2026-12-20", "ACTIVE", mgrId);
        recalculate(ashaId, "2026-12-01", "2026-12-31");
        assertThat(statuses(ashaId)).hasSize(31);
        setStart("2026-12-15");
        assertThat(statuses(ashaId)).hasSize(17);
        setStart(second, "2026-12-23").andExpect(status().isNoContent());
        assertThat(statuses(ashaId).keySet()).containsExactly("2026-12-15", "2026-12-16", "2026-12-17", "2026-12-18", "2026-12-19",
                "2026-12-23", "2026-12-24", "2026-12-25", "2026-12-26", "2026-12-27", "2026-12-28", "2026-12-29", "2026-12-30", "2026-12-31");
        // Moving one date earlier brings back only the days worked for that company.
        setStart(second, "2026-12-01").andExpect(status().isNoContent());
        assertThat(statuses(ashaId).keySet()).hasSize(17).contains("2026-12-20", "2026-12-22").doesNotContain("2026-12-14");
        assertThat(statuses(mgrId)).isEmpty();
    }

    @Test
    void aNightThatBeganTheEveningBeforeStaysOutsideAndTheFirstNightCounts() throws Exception {
        now("2026-12-17", 12);
        var night = created("/api/v1/shifts", shiftJson("21:00", "06:00", 60, 480, 240, null).replace("\"Shift\"", "\"Night\"").replace("\"S\"", "\"N\""));
        send(admin, put("/api/v1/employees/" + ashaId + "/shifts"), "{\"shiftId\":\"" + night + "\",\"validFrom\":\"2026-01-01\"}")
                .andExpect(status().is2xxSuccessful());
        for (var evening : List.of(START.minusDays(1), START)) {
            hrPunch(ashaId, "IN", evening, "21:00");
            hrPunch(ashaId, "OUT", evening.plusDays(1), "06:00");
        }
        assertThat(statuses(ashaId)).containsEntry("2026-12-14", "PRESENT").containsEntry("2026-12-15", "PRESENT");
        setStart("2026-12-15");
        assertThat(statuses(ashaId)).doesNotContainKey("2026-12-14").containsEntry("2026-12-15", "PRESENT");
        assertThat(JsonPath.<Integer>read(day(ashaId, START), "$.workedMinutes")).isEqualTo(480);
    }

    // ----- what is on the days before -----

    @Test
    void punchesBeforeTheDateStaySavedAndCountAgainWithoutIt() throws Exception {
        now("2026-12-17", 23);
        punches("2026-12-10", "09:00", "18:00");
        punches("2026-12-15", "09:00", "18:00");
        recalculate(ashaId, "2026-12-10", "2026-12-17");
        var before = statuses(ashaId);
        assertThat(before).containsEntry("2026-12-10", "PRESENT").containsEntry("2026-12-11", "ABSENT");
        var preview = JsonPath.parse(read(admin, previewOf("2026-12-15")));
        assertThat(preview.<Integer>read("$.emptiedDays")).isEqualTo((int) before.keySet().stream().filter(d -> d.compareTo("2026-12-15") < 0).count()
                + (int) statuses(mgrId).keySet().stream().filter(d -> d.compareTo("2026-12-15") < 0).count());
        assertThat(statuses(ashaId)).as("looking changes nothing").isEqualTo(before);
        setStart("2026-12-15");
        assertThat(statuses(ashaId).firstKey()).isEqualTo("2026-12-15");
        assertThat(JsonPath.<Integer>read(read(admin, PUNCHES + "?from=2026-12-10&to=2026-12-10&employeeId=" + ashaId), "$.total")).isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(read(admin, STARTS + "/preview?legalEntityId=" + entity), "$.fills")).isTrue();
        setStart(null);
        assertThat(statuses(ashaId)).isEqualTo(before);
    }

    @Test
    void nothingNewIsPossibleBeforeTheDate() throws Exception {
        now("2026-12-17", 12);
        punches("2026-12-10", "09:00", "18:00");
        setStart("2026-12-15");
        var body = "{\"employeeId\":\"" + ashaId + "\",\"kind\":\"IN\",\"date\":\"2026-12-14\",\"time\":\"09:00\",\"reason\":\"Phone died\"}";
        notStarted(send(admin, post(PUNCHES), body));
        notStarted(send(asha, post("/api/v1/me/corrections"), correction("2026-12-14")));
        var day = JsonPath.parse(read(asha, "/api/v1/me/corrections/day?date=2026-12-14"));
        assertThat(day.<String>read("$.blocked")).isEqualTo("attendance.not-started");
        assertThat(day.<String>read("$.startsOn")).isEqualTo("2026-12-15");
        // An old punch may still be cancelled.
        var old = JsonPath.<String>read(read(admin, PUNCHES + "?from=2026-12-10&to=2026-12-10&employeeId=" + ashaId), "$.items[0].id");
        send(admin, post(PUNCHES + "/" + old + "/cancel"), "{\"reason\":\"Only a trial\"}").andExpect(status().is2xxSuccessful());
        // The first day itself is open.
        hrPunch(ashaId, "IN", START, "09:00");
        send(asha, post("/api/v1/me/corrections"), correction("2026-12-16")).andExpect(status().isCreated());
        assertThat(statuses(ashaId).firstKey()).isEqualTo("2026-12-15");
    }

    @Test
    void whileTheDateIsStillToComeNobodyPunchesAndNobodyIsReminded() throws Exception {
        now("2026-12-14", 12);
        setStart("2026-12-15");
        var today = JsonPath.parse(read(asha, "/api/v1/me/punches/today"));
        assertThat(today.<String>read("$.blocked")).isEqualTo("attendance.not-started");
        assertThat(today.<String>read("$.startsOn")).isEqualTo("2026-12-15");
        notStarted(send(asha, post("/api/v1/me/punches"), "{\"kind\":\"IN\"}"));
        var bare = branch("Bare", INDIA, entity); // no default shift
        var nina = employee("Nina");
        job(nina, bare, "2026-12-01", "ACTIVE", mgrId);
        asCompany(batch::calculateClosedDays);
        assertThat(asCompany(batch::sendAlerts)).isZero();
        assertThat(read(admin, "/api/v1/attendance/no-shift")).doesNotContain(nina);
        assertThat(JsonPath.<Integer>read(read(admin, "/api/v1/dashboard/attendance"), "$.absent.count")).isZero();
        // On the day itself everything begins.
        now("2026-12-15", 12);
        asCompany(batch::calculateClosedDays);
        assertThat(asCompany(batch::sendAlerts)).isPositive();
        assertThat(read(admin, "/api/v1/attendance/no-shift")).contains(nina);
        assertThat(JsonPath.<Integer>read(read(admin, "/api/v1/dashboard/attendance"), "$.absent.count")).isEqualTo(2);
        assertThat(statuses(ashaId).firstKey()).isEqualTo("2026-12-15");
        send(asha, post("/api/v1/me/punches"), "{\"kind\":\"IN\"}").andExpect(status().is2xxSuccessful());
    }

    @Test
    void leaveBeforeTheDateStaysInTheBalanceAndTheDayIsEmpty() throws Exception {
        now("2026-12-17", 12);
        entered(ask(casual, "2026-12-10", "2026-12-10"), true);
        assertThat(statuses(ashaId)).containsEntry("2026-12-10", "ON_LEAVE");
        var balance = kind("Casual leave");
        setStart("2026-12-15");
        assertThat(statuses(ashaId)).doesNotContainKey("2026-12-10");
        assertThat(kind("Casual leave")).isEqualTo(balance);
        entered(ask(casual, "2026-12-14", "2026-12-15"), true);
        assertThat(statuses(ashaId)).doesNotContainKey("2026-12-14").containsEntry("2026-12-15", "ON_LEAVE");
        assertThat(kind("Casual leave")).isNotEqualTo(balance);
    }

    @Test
    void holidaysAndWeeklyOffsBeforeTheDateAreEmptyToo() throws Exception {
        now("2026-12-20", 23);
        holiday("2026-12-08");
        holiday("2026-12-17");
        recalculate(ashaId, "2026-12-01", "2026-12-20");
        assertThat(statuses(ashaId)).containsEntry("2026-12-08", "HOLIDAY").containsEntry("2026-12-13", "WEEKLY_OFF");
        setStart("2026-12-15");
        assertThat(statuses(ashaId)).hasSize(6).containsEntry("2026-12-17", "HOLIDAY").containsEntry("2026-12-20", "WEEKLY_OFF");
    }

    // ----- what was approved, and what waits -----

    @Test
    void approvedOvertimeStopsTheDateAndWaitingRequestsAreClosed() throws Exception {
        now("2026-12-17", 12);
        punches("2026-12-10", "09:00", "20:00");
        punches("2026-12-11", "09:00", "20:00");
        send(asha, post("/api/v1/me/corrections"), correction("2026-12-09")).andExpect(status().isCreated());
        assertThat(inbox(mgr)).hasSize(3);
        var tenth = asCompany(() -> transaction.execute(tx -> dayRepository.findByEmployeeIdAndWorkDate(UUID.fromString(ashaId),
                LocalDate.of(2026, 12, 10)).orElseThrow().getOvertimeRequestId()));
        approve(mgr, tenth.toString()).andExpect(status().is2xxSuccessful());
        for (var asked : List.of(send(admin, get(previewOf("2026-12-15")), ""), setStart(entity, "2026-12-15"))) {
            asked.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("start.approved"))
                    .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0]").value("Asha Test, 2026-12-10"));
        }
        assertThat(inbox(mgr)).hasSize(2);
        assertThat(statuses(ashaId)).containsKey("2026-12-10");
        // An earlier date keeps the approved day.
        setStart("2026-12-10");
        assertThat(statuses(ashaId).firstKey()).isEqualTo("2026-12-10");
        assertThat(inbox(mgr)).as("the correction of the 9th is closed").hasSize(1);
    }

    @Test
    void aCompOffThatWasEarnedStopsTheDate() throws Exception {
        now("2026-12-17", 12);
        punches("2026-12-13", "09:00", "18:00"); // a Sunday, when no approval was needed yet
        setStart(entity, "2026-12-15").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("start.approved"))
                .andExpect(jsonPath("$.items[0]").value("Asha Test, 2026-12-13"));
        setStart("2026-12-13");
    }

    @Test
    void plannedWorkBeforeTheDateStopsItAndCannotBeAskedForAfterwards() throws Exception {
        now("2027-01-04", 12);
        var id = JsonPath.<String>read(send(mgr, post("/api/v1/attendance/extra-work"), overtime("2027-01-08")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        setStart(entity, "2027-01-11").andExpect(status().isBadRequest()).andExpect(jsonPath("$.items[0]").value("Asha Test, 2027-01-08"));
        send(mgr, post("/api/v1/attendance/extra-work/" + id + "/cancel"), "{\"reason\":\"Not needed\"}").andExpect(status().is2xxSuccessful());
        setStart("2027-01-11");
        notStarted(send(mgr, post("/api/v1/attendance/extra-work"), overtime("2027-01-08")));
        send(mgr, post("/api/v1/attendance/extra-work"), overtime("2027-01-12")).andExpect(status().isCreated());
    }

    // ----- moving the date -----

    @Test
    void theDateCanBeMovedWhileNoLockedMonthIsTouched() throws Exception {
        setStart("2026-12-15");
        worksFromTheFifteenth();
        setStart("2026-12-10");
        assertThat(statuses(ashaId)).hasSize(22).containsEntry("2026-12-10", "ABSENT").containsEntry("2026-12-13", "WEEKLY_OFF");
        setStart("2026-12-17");
        assertThat(statuses(ashaId).firstKey()).isEqualTo("2026-12-17");
        setStart("2026-12-15");
        assertThat(statuses(ashaId)).hasSize(17).containsEntry("2026-12-15", "PRESENT");
        lock("2026-12-01").andExpect(status().isNoContent());
        var locked = statuses(ashaId);
        for (var date : new String[] {"2026-12-14", "2026-12-16", "2026-11-20", "2027-01-05", null}) {
            setStart(entity, date).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("start.locked"))
                    .andExpect(jsonPath("$.items[0]").value("2026-12-01"));
        }
        assertThat(statuses(ashaId)).isEqualTo(locked);
        recalculate(ashaId, "2026-12-01", "2026-12-31");
        assertThat(statuses(ashaId)).isEqualTo(locked);
    }

    @Test
    void aLockedMonthWithoutAnySavedDayDoesNotStopTheFirstDate() throws Exception {
        now("2026-12-17", 12);
        asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).update("insert into attendance_locks (id, tenant_id, legal_entity_id, "
                + "month_start, locked, created_at, updated_at, version) values (?, ?, ?, '2026-10-01', true, now(), now(), 0)",
                UUID.randomUUID(), company, UUID.fromString(entity))));
        setStart("2026-12-15");
        setStart(entity, "2026-10-15").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("start.locked"));
        setStart("2026-12-01");
    }

    @Test
    void impossibleDatesAndOldFormsAreRefused() throws Exception {
        now("2026-12-17", 12);
        for (var date : List.of("1999-12-31", "2028-01-01")) {
            setStart(entity, date).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("start.date"));
        }
        setStart(UUID.randomUUID().toString(), "2026-12-15").andExpect(status().is4xxClientError());
        setStart("2026-12-15");
        send(admin, put(STARTS), body(entity, "2026-12-16", -1)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("record.changed"));
    }

    // ----- nothing fills the days before -----

    @Test
    void noOtherWayFillsTheDaysBefore() throws Exception {
        now("2026-12-17", 12);
        punches("2026-12-02", "09:00", "18:00");
        setStart("2026-12-15");
        for (var i = 0; i < 2; i++) {
            asCompany(batch::calculateClosedDays);
        }
        onlyFromTheStart("the hourly job");
        recalculate(null, "2026-12-01", "2026-12-17");
        onlyFromTheStart("calculate again");
        var late = created("/api/v1/shifts", shiftJson("10:00", "19:00", 60, 480, 240, null).replace("\"Shift\"", "\"Late\"").replace("\"S\"", "\"L\""));
        send(admin, put("/api/v1/shifts/branch-defaults/" + kochi), "{\"shiftId\":\"" + late + "\",\"validFrom\":\"2026-12-01\"}")
                .andExpect(status().isNoContent());
        onlyFromTheStart("the default shift");
        send(admin, put("/api/v1/employees/" + ashaId + "/shifts"), "{\"shiftId\":\"" + late + "\",\"validFrom\":\"2026-12-01\"}")
                .andExpect(status().is2xxSuccessful());
        onlyFromTheStart("a shift of her own");
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/attendance/rules"), "$.version");
        send(admin, put("/api/v1/attendance/rules"), "{\"overtimeMinMinutes\":45,\"overtimeDailyLimitMinutes\":240,\"overtimeNeedsApproval\":true,"
                + "\"overtimeRateWorking\":1.5,\"missingInAlertMinutes\":30,\"missingOutAlertMinutes\":60,\"version\":" + version
                + ",\"rulesFrom\":\"2026-12-01\"}").andExpect(status().isNoContent());
        onlyFromTheStart("the attendance rules");
        holiday("2026-12-08");
        onlyFromTheStart("a holiday");
        var goa = branch("Goa", INDIA, entity);
        job(ashaId, goa, "2026-12-03", "ACTIVE", mgrId);
        onlyFromTheStart("a new branch");
    }

    // ----- who may, and other companies -----

    @Test
    void onlyThoseWhoSetAttendanceUpMayChangeTheDateAndItIsAudited() throws Exception {
        now("2026-12-17", 12);
        for (var who : List.of(asha, mgr)) {
            send(who, get(STARTS), "").andExpect(status().isForbidden());
            send(who, get(previewOf("2026-12-15")), "").andExpect(status().isForbidden());
            send(who, put(STARTS), body(entity, "2026-12-15", -1)).andExpect(status().isForbidden());
        }
        setStart("2026-12-15");
        setStart(null);
        Integer lines = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where entity_type = 'Attendance start date'", Integer.class)));
        assertThat(lines).isEqualTo(2);
    }

    @Test
    void anotherCompanyCannotSeeOrTouchTheDate() throws Exception {
        now("2026-12-17", 12);
        setStart("2026-12-15");
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(other, () -> startRows.findAll())).isEmpty();
        assertThat(inCompany(other, () -> jdbc.queryForObject("select count(*) from attendance_starts where tenant_id = ?", Integer.class, company))).isZero();
        assertThat(inCompany(other, () -> jdbc.update("update attendance_starts set starts_on = null where tenant_id = ?", company))).isZero();
        assertThat(inCompany(other, () -> jdbc.update("delete from attendance_starts where tenant_id = ?", company))).isZero();
        var mine = company;
        company = other;
        var stranger = person(true);
        company = mine;
        send(stranger, put(STARTS), body(entity, "2026-12-20", 0)).andExpect(status().is4xxClientError());
        assertThat(read(stranger, STARTS)).doesNotContain(entity);
        assertThat(JsonPath.<String>read(read(admin, STARTS), "$[0].startsOn")).isEqualTo("2026-12-15");
    }

    // ----- helpers -----

    private void now(String date, int hour) {
        clock.now = LocalDate.parse(date).atTime(hour, 0).atZone(INDIA).toInstant();
    }

    /** Asha and Mira work every working day from 15 to 31 December; then it is January. */
    private void worksFromTheFifteenth() throws Exception {
        now("2026-12-31", 23);
        for (var id : List.of(ashaId, mgrId)) {
            for (var date = START; date.getYear() == 2026; date = date.plusDays(1)) {
                if (date.getDayOfWeek().getValue() < 7) {
                    hrPunch(id, "IN", date, "09:00");
                    hrPunch(id, "OUT", date, "18:00");
                }
            }
        }
        now("2027-01-04", 12);
        recalculate(null, "2026-12-15", "2026-12-31");
    }

    private void setStart(String date) throws Exception {
        setStart(entity, date).andExpect(status().isNoContent());
    }

    private ResultActions setStart(String legalEntity, String date) throws Exception {
        var version = JsonPath.<List<Integer>>read(read(admin, STARTS), "$[?(@.legalEntityId=='" + legalEntity + "')].version");
        return send(admin, put(STARTS), body(legalEntity, date, version.isEmpty() ? -1 : version.getFirst()));
    }

    private static String body(String legalEntity, String date, int version) {
        return "{\"legalEntityId\":\"" + legalEntity + "\",\"startsOn\":" + (date == null ? "null" : "\"" + date + "\"") + ",\"version\":" + version + "}";
    }

    private String previewOf(String date) {
        return STARTS + "/preview?legalEntityId=" + entity + "&startsOn=" + date;
    }

    private void recalculate(String employeeId, String from, String to) throws Exception {
        send(admin, post("/api/v1/attendance/recalculate"), "{" + (employeeId == null ? "" : "\"employeeId\":\"" + employeeId + "\",") + "\"from\":\""
                + from + "\",\"to\":\"" + to + "\"}").andExpect(status().isOk());
    }

    private static String correction(String date) {
        return "{\"date\":\"" + date + "\",\"type\":\"CORRECTION\",\"reason\":\"Phone died\",\"add\":[{\"kind\":\"IN\",\"time\":\"09:00\"}],\"remove\":[]}";
    }

    private String overtime(String date) {
        return "{\"employeeId\":\"" + ashaId + "\",\"kind\":\"OVERTIME\",\"date\":\"" + date
                + "\",\"startTime\":\"18:00\",\"endTime\":\"20:00\",\"reason\":\"Year end\"}";
    }

    private static void notStarted(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("attendance.not-started"))
                .andExpect(jsonPath("$.items[0]").value(org.hamcrest.Matchers.matchesPattern("\\d{4}-\\d{2}-\\d{2}")));
    }

    private void onlyFromTheStart(String after) {
        for (var id : List.of(ashaId, mgrId)) {
            assertThat(statuses(id).keySet()).as(after).allMatch(d -> d.compareTo("2026-12-15") >= 0);
        }
        assertThat(statuses(ashaId)).as(after).isNotEmpty();
    }

    /** The saved days of a person that the lists show, with their status. */
    private TreeMap<String, String> statuses(String employeeId) {
        return asCompany(() -> transaction.execute(tx -> {
            var out = new TreeMap<String, String>();
            dayRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(UUID.fromString(employeeId), LocalDate.of(2026, 1, 1),
                    LocalDate.of(2027, 12, 31)).stream().filter(d -> d.getStatus() != AttendanceDay.Status.NOT_EMPLOYED)
                    .forEach(d -> out.put(d.getWorkDate().toString(), d.getStatus().name()));
            return out;
        }));
    }
}

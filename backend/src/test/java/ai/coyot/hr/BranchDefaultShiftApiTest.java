package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.attendance.application.DailyAttendance;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Changing the default shift of a branch works out again only the people who work, or worked, at that branch from that
 * day on. The proof that nobody is forgotten: working out everybody afterwards changes nothing any more. And no change
 * of a setting makes up days before someone's first attendance day.
 */
class BranchDefaultShiftApiTest extends LeaveApiSupport {

    private static final LocalDate LAST = LocalDate.of(2026, 11, 13);

    @Autowired AttendanceDayRepository dayRepository;
    @Autowired PunchRepository punchRepository;
    @Autowired DailyAttendance daily;

    private String goa;
    private String goaShift;
    private String leaveId;

    /** Two weeks of days for people who stay, move in, move away, leave, or have a shift of their own. */
    private Map<String, String> twoWeeks() throws Exception {
        goa = branch("Goa", INDIA, entity);
        goaShift = named("Goa hours", "G", "09:00", "18:00");
        setDefault(goa, goaShift, null);
        var people = new TreeMap<String, String>();
        people.put("Asha", ashaId);
        people.put("Mira", mgrId);
        for (var name : List.of("Gita", "MovesAway", "MovesIn", "Leaves", "OwnShift", "Returns")) {
            people.put(name, employee(name));
        }
        job(people.get("Gita"), goa, "2026-11-02", "ACTIVE", null);
        job(people.get("MovesAway"), kochi, "2026-11-02", "ACTIVE", null);
        job(people.get("MovesIn"), goa, "2026-11-02", "ACTIVE", null);
        job(people.get("Leaves"), kochi, "2026-11-02", "ACTIVE", null);
        job(people.get("OwnShift"), kochi, "2026-11-02", "ACTIVE", null);
        job(people.get("Returns"), kochi, "2026-11-02", "ACTIVE", null);
        var own = named("Own hours", "O", "08:00", "17:00");
        send(admin, put("/api/v1/employees/" + people.get("OwnShift") + "/shifts"), "{\"shiftId\":\"" + own + "\",\"validFrom\":\"2026-11-02\"}")
                .andExpect(status().is2xxSuccessful());
        at(LAST, 23);
        for (var id : people.values()) {
            for (var date = MONDAY; !date.isAfter(LAST); date = date.plusDays(1)) {
                if (date.getDayOfWeek().getValue() < 7) {
                    hrPunch(id, "IN", date, "09:20");
                    hrPunch(id, "OUT", date, "18:05");
                }
            }
        }
        job(people.get("MovesAway"), goa, "2026-11-10", "ACTIVE", null);
        job(people.get("MovesIn"), kochi, "2026-11-10", "ACTIVE", null);
        job(people.get("Leaves"), kochi, "2026-11-11", "EXITED", null);
        job(people.get("Returns"), goa, "2026-11-05", "ACTIVE", null);
        job(people.get("Returns"), kochi, "2026-11-12", "ACTIVE", null);
        asCompany(batch::calculateClosedDays);
        return people;
    }

    @Test
    void nobodyOfTheBranchIsForgottenWhenTheDefaultChanges() throws Exception {
        var people = twoWeeks();
        var before = results();
        var half = named("Half past nine", "H", "09:30", "18:30");
        for (var from : List.of("2026-11-13", "2026-11-10", "2026-11-04", "2026-11-02")) {
            var untouched = results();
            setDefault(kochi, half, from);
            assertThat(results()).as("counting from " + from).isNotEqualTo(untouched);
            assertNothingLeftToDo(people, LocalDate.parse(from));
        }
        var after = results();
        assertThat(after.keySet()).isEqualTo(before.keySet());
        assertThat(after).isNotEqualTo(before);
        // Coming at 09:20 was late for the first shift, and is not for the new one, on each day at Kochi.
        assertThat(late(people.get("Asha"), "2026-11-03")).isZero();
        assertThat(late(people.get("MovesAway"), "2026-11-09")).isZero();
        assertThat(late(people.get("MovesAway"), "2026-11-10")).isEqualTo(20);
        assertThat(late(people.get("MovesIn"), "2026-11-09")).isEqualTo(20);
        assertThat(late(people.get("MovesIn"), "2026-11-10")).isZero();
        assertThat(late(people.get("Leaves"), "2026-11-10")).isZero();
        assertThat(late(people.get("Returns"), "2026-11-04")).isZero();
        assertThat(late(people.get("Returns"), "2026-11-06")).isEqualTo(20);
        assertThat(late(people.get("Returns"), "2026-11-12")).isZero();
        assertThat(late(people.get("OwnShift"), "2026-11-03")).isEqualTo(80);
        assertThat(late(people.get("Gita"), "2026-11-03")).isEqualTo(20);
    }

    /** A night shift takes the punches after midnight with it: the dates the punches count for must be right too. */
    @Test
    void aChangeToANightShiftSettlesThePunchesOfTheBranch() throws Exception {
        var people = twoWeeks();
        var night = named("Night", "N", "21:00", "06:00");
        var gitas = resultsOf(people.get("Gita"));
        setDefault(kochi, night, "2026-11-06");
        assertNothingLeftToDo(people, LocalDate.of(2026, 11, 6));
        assertThat(resultsOf(people.get("Gita"))).isEqualTo(gitas);
        setDefault(goa, night, "2026-11-06");
        assertNothingLeftToDo(people, LocalDate.of(2026, 11, 6));
        assertThat(resultsOf(people.get("Gita"))).isNotEqualTo(gitas);
    }

    @Test
    void theFirstDefaultOfABranchDoesNotTouchThePeopleOfAnother() throws Exception {
        clock.now = LAST.atTime(20, 0).atZone(INDIA).toInstant();
        hrPunch(ashaId, "IN", LAST, "09:00");
        hrPunch(ashaId, "OUT", LAST, "18:00");
        var before = resultsOf(ashaId);
        assertThat(before).hasSize(1); // the days before her first punch are empty
        goa = branch("Goa", INDIA, entity);
        setDefault(goa, named("Goa hours", "G", "09:00", "18:00"), null);
        assertThat(resultsOf(ashaId)).isEqualTo(before);
    }

    // ----- the days before someone's first attendance day -----

    /**
     * Asha works since January and first punches on Monday 9 November. HR enters a day of leave on the 4th afterwards.
     * Nina, of the same branch, never punches: her days begin with the hourly job.
     */
    private String lateStart() throws Exception {
        clock.now = LocalDate.of(2026, 11, 9).atTime(12, 0).atZone(INDIA).toInstant();
        goa = branch("Goa", INDIA, entity);
        if (goaShift != null) {
            setDefault(goa, goaShift, null);
        }
        var nina = employee("Nina");
        job(nina, goa, "2026-01-01", "ACTIVE", null);
        job(ashaId, goa, "2026-01-02", "ACTIVE", mgrId);
        for (var date = LocalDate.of(2026, 11, 9); !date.isAfter(LAST); date = date.plusDays(1)) {
            clock.now = date.atTime(20, 0).atZone(INDIA).toInstant();
            if (date.getDayOfMonth() != 11) { // absent on the Wednesday
                hrPunch(ashaId, "IN", date, "09:20");
                hrPunch(ashaId, "OUT", date, "18:05");
            }
            asCompany(batch::calculateClosedDays);
        }
        leaveId = entered(ask(casual, "2026-11-04", "2026-11-04"), true);
        assertThat(datesOf(ashaId)).containsExactly("2026-11-04", "2026-11-09", "2026-11-10", "2026-11-11", "2026-11-12", "2026-11-13");
        assertThat(datesOf(nina)).startsWith("2026-11-08").endsWith("2026-11-13");
        return nina;
    }

    @Test
    void theFirstDefaultOfABranchMakesUpNoDaysForItsOwnPeople() throws Exception {
        var nina = lateStart();
        var ashas = datesOf(ashaId);
        var ninas = datesOf(nina);
        assertThat(statusOf(LAST)).isEqualTo("NO_SHIFT");
        setDefault(goa, named("Goa hours", "G", "09:00", "18:00"), null);
        assertThat(datesOf(ashaId)).isEqualTo(ashas);
        assertThat(datesOf(nina)).isEqualTo(ninas);
        // The days that are there are worked out with the new shift: also the absence between two days at work.
        assertThat(statusOf(LAST)).isEqualTo("HALF_DAY"); // 7 hours 45 without the break
        assertThat(late(ashaId, "2026-11-09")).isEqualTo(20);
        assertThat(statusOf(LocalDate.of(2026, 11, 11))).isEqualTo("ABSENT");
        assertThat(JsonPath.<String>read(day(nina, LAST.minusDays(1)), "$.status")).isEqualTo("ABSENT");
        assertThat(statusOf(LocalDate.of(2026, 11, 4))).isEqualTo("ON_LEAVE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"own shift", "own weekly offs", "weekly offs of the branch", "move entered afterwards", "hours of the shift", "attendance rules"})
    void noOtherSettingMakesUpDaysEither(String change) throws Exception {
        goaShift = named("Goa hours", "G", "09:00", "18:00");
        var nina = lateStart();
        var ashas = datesOf(ashaId);
        var ninas = datesOf(nina);
        var before = results();
        var from = "2026-02-01";
        var wednesdayOff = "[{\"dayOfWeek\":3,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]";
        var request = switch (change) {
            case "own shift" -> send(admin, put("/api/v1/employees/" + ashaId + "/shifts"),
                    "{\"shiftId\":\"" + named("Own", "O", "09:15", "18:00") + "\",\"validFrom\":\"" + from + "\"}");
            case "own weekly offs" -> send(admin, put("/api/v1/employees/" + ashaId + "/working-time/weekly-offs"),
                    "{\"weeklyOffs\":" + wednesdayOff + ",\"validFrom\":\"" + from + "\"}");
            case "weekly offs of the branch" -> send(admin, put(ORG + "/branches/" + goa), "{\"name\":\"Goa\",\"legalEntityId\":\"" + entity
                    + "\",\"timeZone\":\"" + INDIA + "\",\"version\":0,\"weeklyOffs\":" + wednesdayOff + ",\"weeklyOffsFrom\":\"" + from + "\"}");
            case "hours of the shift" -> send(admin, put("/api/v1/shifts/" + goaShift), shiftJson("09:15", "18:00", 60, 480, 240, 0)
                    .replace("\"Shift\"", "\"Goa hours\"").replace("\"S\"", "\"G\"").replace("\"version\"", "\"appliesFrom\":\"" + from + "\",\"version\""));
            case "attendance rules" -> send(admin, put("/api/v1/attendance/rules"), "{\"overtimeMinMinutes\":2,\"overtimeDailyLimitMinutes\":240,"
                    + "\"overtimeNeedsApproval\":true,\"overtimeRateWorking\":1.5,\"missingInAlertMinutes\":30,\"missingOutAlertMinutes\":60,"
                    + "\"version\":0,\"rulesFrom\":\"" + from + "\"}");
            default -> {
                job(ashaId, kochi, "2026-03-01", "ACTIVE", mgrId);
                yield null;
            }
        };
        if (request != null) {
            request.andExpect(status().is2xxSuccessful());
        }
        assertThat(datesOf(ashaId)).isEqualTo(ashas);
        assertThat(datesOf(nina)).isEqualTo(ninas);
        assertThat(results()).as("the days that are there follow the change").isNotEqualTo(before);
    }

    /** The day stays, as an absence; the empty days between it and her first punch stay empty. */
    @Test
    void aCancelledLeaveBeforeTheFirstPunchIsNotTheBeginning() throws Exception {
        lateStart();
        var saved = datesOf(ashaId);
        send(hr, post("/api/v1/leave-requests/" + leaveId + "/cancel"),
                cancel("2026-11-04", "2026-11-04")).andExpect(status().is2xxSuccessful());
        setDefault(goa, named("Goa hours", "G", "09:00", "18:00"), null);
        assertThat(datesOf(ashaId)).isEqualTo(saved);
        assertThat(statusOf(LocalDate.of(2026, 11, 4))).isEqualTo("ABSENT");
    }

    /** Days HR had worked out on purpose are saved days: they stay, and follow a change like every other day. */
    @Test
    void savedDaysStay() throws Exception {
        lateStart();
        send(admin, post("/api/v1/attendance/recalculate"),
                "{\"employeeId\":\"" + ashaId + "\",\"from\":\"2026-11-02\",\"to\":\"2026-11-13\"}").andExpect(status().isOk());
        assertThat(datesOf(ashaId)).startsWith("2026-11-02", "2026-11-03").hasSize(12);
        assertThat(statusOf(MONDAY)).isEqualTo("NO_SHIFT");
        var saved = datesOf(ashaId);
        setDefault(goa, named("Goa hours", "G", "09:00", "18:00"), null);
        assertThat(datesOf(ashaId)).isEqualTo(saved);
        assertThat(statusOf(MONDAY)).isEqualTo("ABSENT");
    }

    /** With a night shift, the first punch at 01:00 counts for the evening before: that day is her first day then. */
    @Test
    void aNightShiftMayMoveTheFirstDayToTheEveningBefore() throws Exception {
        goa = branch("Goa", INDIA, entity);
        job(ashaId, goa, "2026-01-02", "ACTIVE", mgrId);
        clock.now = LAST.atTime(12, 0).atZone(INDIA).toInstant();
        hrPunch(ashaId, "IN", LAST, "01:00");
        hrPunch(ashaId, "OUT", LAST, "06:00");
        assertThat(datesOf(ashaId)).containsExactly("2026-11-13");
        setDefault(goa, named("Night", "N", "22:00", "06:00"), null);
        assertThat(datesOf(ashaId)).containsExactly("2026-11-12", "2026-11-13");
        assertThat(JsonPath.<Object>read(day(ashaId, LAST.minusDays(1)), "$.firstIn")).isNotNull();
        assertThat(JsonPath.<Object>read(day(ashaId, LAST), "$.firstIn")).isNull();
    }

    // ----- helpers -----

    private List<String> datesOf(String employeeId) {
        return resultsOf(employeeId).keySet().stream().map(k -> k.substring(k.indexOf(' ') + 1)).toList();
    }

    /** What the app did before: everybody in the company again. It must find nothing to change. */
    private void assertNothingLeftToDo(Map<String, String> people, LocalDate from) {
        var now = results();
        asCompany(() -> {
            people.values().forEach(id -> daily.calendarChangedFrom(UUID.fromString(id), from));
            return null;
        });
        assertThat(results()).isEqualTo(now);
    }

    /** Every stored day and the day each punch counts for, with everything but the time of the calculation. */
    private Map<String, String> results() {
        var out = new TreeMap<String, String>();
        inCompany(company, () -> dayRepository.findAll()).forEach(d -> out.put(d.getEmployeeId() + " " + d.getWorkDate(), text(d)));
        inCompany(company, () -> punchRepository.findAll()).forEach(p -> out.put("punch " + p.getEmployeeId() + " " + p.getId(), "" + p.getBusinessDate()));
        return out;
    }

    private Map<String, String> resultsOf(String employeeId) {
        var out = new TreeMap<>(results());
        out.keySet().removeIf(k -> !k.startsWith(employeeId));
        return out;
    }

    private static String text(AttendanceDay day) {
        var out = new StringBuilder();
        for (var property : BeanUtils.getPropertyDescriptors(AttendanceDay.class)) {
            if (property.getReadMethod() != null && !Set.of("class", "version", "updatedAt", "updatedBy", "calculatedAt").contains(property.getName())) {
                try {
                    var value = property.getReadMethod().invoke(day);
                    out.append(property.getName()).append('=').append(value).append(' ');
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return out.toString();
    }

    private int late(String employeeId, String date) throws Exception {
        return JsonPath.<Integer>read(day(employeeId, LocalDate.parse(date)), "$.lateMinutes");
    }

    private String named(String name, String code, String start, String end) throws Exception {
        return created("/api/v1/shifts", shiftJson(start, end, 60, 480, 240, null).replace("\"Shift\"", "\"" + name + "\"").replace("\"S\"", "\"" + code + "\""));
    }

    private void setDefault(String branch, String shift, String from) throws Exception {
        send(admin, put("/api/v1/shifts/branch-defaults/" + branch), "{\"shiftId\":\"" + shift + "\""
                + (from == null ? "" : ",\"validFrom\":\"" + from + "\"") + "}").andExpect(status().isNoContent());
    }
}

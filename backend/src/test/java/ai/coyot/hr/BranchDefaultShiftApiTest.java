package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Changing the default shift of a branch works out again only the people who work, or worked, at that branch from that
 * day on. The proof that nobody is forgotten: working out everybody afterwards changes nothing any more.
 */
class BranchDefaultShiftApiTest extends LeaveApiSupport {

    private static final LocalDate LAST = LocalDate.of(2026, 11, 13);

    @Autowired AttendanceDayRepository dayRepository;
    @Autowired PunchRepository punchRepository;
    @Autowired DailyAttendance daily;

    private String goa;
    private String goaShift;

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

    // ----- helpers -----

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

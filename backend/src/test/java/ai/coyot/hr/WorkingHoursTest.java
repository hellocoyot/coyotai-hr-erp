package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.attendance.application.AttendanceBatch;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The hours people are paid on, as they really happen: live punches and the hourly job on a clock the test sets, for
 * branches on both sides of UTC. Own context, because of the clock.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=working-hours")
class WorkingHoursTest extends IntegrationTest {

    /** A clock that stands where the test puts it. */
    static final class TestClock extends Clock {
        volatile Instant now = Instant.now();

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @TestConfiguration
    static class Clocks {
        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }
    }

    record Person(UUID id, Cookie session) {
    }

    static final String PASSWORD = "violet-harbour-42";
    static final String ORG = "/api/v1/organization";
    static final String PUNCHES = "/api/v1/punches";
    static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
    /** A Monday after 25 December 2026, when a punch-out after midnight began to close the evening before. */
    static final LocalDate LATER = LocalDate.of(2026, 12, 28);
    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    static final ZoneId LOS_ANGELES = ZoneId.of("America/Los_Angeles");

    @Autowired TestClock clock;
    @Autowired MockMvc mvc;
    @Autowired CompanyService companies;
    @Autowired UserRepository users;
    @Autowired EmployeeRepository employees;
    @Autowired PasswordEncoder encoder;
    @Autowired TransactionTemplate transaction;
    @Autowired AttendanceBatch batch;
    @Autowired ai.coyot.hr.attendance.application.DaysOffWorked daysOffWorked;
    @Autowired ai.coyot.hr.attendance.infrastructure.EmployeeWeeklyOffsRepository ownOffRows;
    @Autowired ai.coyot.hr.attendance.infrastructure.EmployeePunchingRepository punchingRows;
    @Autowired ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository extraRows;

    UUID company;
    Person admin;
    Person asha;
    Person mgr;
    String entity;
    String department;
    String nurse;
    String permanent;
    String ashaId;
    String mgrId;

    @BeforeEach
    void setUp() throws Exception {
        clock.now = Instant.now();
        company = companies.createCompany("Hours " + UUID.randomUUID(), null);
        admin = person(true);
        asha = person(false);
        mgr = person(false);
        entity = entity("Hours Pvt");
        department = created(ORG + "/departments", "{\"name\":\"Care\"}");
        nurse = created(ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        permanent = JsonPath.<List<String>>read(read(admin, ORG + "/lists/employment_types"),
                "$.items[?(@.name=='Permanent')].id").get(0);
        mgrId = employee("Mira");
        ashaId = employee("Asha");
        link(mgrId, mgr);
        link(ashaId, asha);
    }

    // ----- overtime of a normal day -----

    @Test
    void overtimeOfALiveDayIsCountedOnceTheDayIsOver() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        punch(asha, "IN", MONDAY.atTime(9, 0), INDIA);
        everyHour(MONDAY.atTime(9, 10), MONDAY.atTime(19, 10), INDIA);
        punch(asha, "OUT", MONDAY.atTime(20, 0), INDIA);
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("PRESENT");
        everyHour(MONDAY.atTime(20, 10), MONDAY.plusDays(1).atTime(8, 10), INDIA);
        var over = day(ashaId, MONDAY);
        assertThat(JsonPath.<Integer>read(over, "$.workedMinutes")).isEqualTo(600);
        assertThat(JsonPath.<Integer>read(over, "$.overtimeMinutes")).isEqualTo(120);
        assertThat(JsonPath.<String>read(over, "$.overtimeStatus")).isEqualTo("PENDING");
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].type"))
                .containsExactly("attendance.overtime");
        // The days before the first punch are not made up as absent.
        assertThat(JsonPath.<Integer>read(read(admin, "/api/v1/attendance/days?from=" + MONDAY.minusDays(5) + "&to="
                + MONDAY.minusDays(1) + "&employeeId=" + ashaId), "$.total")).isZero();
    }

    @Test
    void overtimeOfALiveNightShiftIsCountedOnceTheNightIsOver() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "22:00", "06:00", 30, 450, 225);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        punch(asha, "IN", MONDAY.atTime(22, 0), INDIA);
        everyHour(MONDAY.atTime(22, 10), MONDAY.plusDays(1).atTime(6, 10), INDIA);
        punch(asha, "OUT", MONDAY.plusDays(1).atTime(7, 0), INDIA);
        everyHour(MONDAY.plusDays(1).atTime(7, 10), MONDAY.plusDays(1).atTime(18, 10), INDIA);
        var over = day(ashaId, MONDAY);
        assertThat(JsonPath.<String>read(over, "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(over, "$.overtimeMinutes")).isEqualTo(60);
    }

    // ----- branches on both sides of UTC -----

    @Test
    void aNewJoinerInSydneyCanPunchInOnTheFirstMorning() throws Exception {
        var sydney = branch("Sydney", SYDNEY, entity);
        job(ashaId, sydney, MONDAY.toString(), "ACTIVE", null);
        clock.now = MONDAY.atTime(8, 55).atZone(SYDNEY).toInstant();
        tryPunch(asha, "IN").andExpect(status().isCreated());
    }

    @Test
    void someoneOnTheirLastDayInLosAngelesCanPunchOut() throws Exception {
        var la = branch("Los Angeles", LOS_ANGELES, entity);
        job(ashaId, la, "2026-01-01", "ACTIVE", null);
        job(ashaId, la, MONDAY.plusDays(1).toString(), "EXITED", null);
        punch(asha, "IN", MONDAY.atTime(9, 0), LOS_ANGELES);
        clock.now = MONDAY.atTime(17, 30).atZone(LOS_ANGELES).toInstant();
        tryPunch(asha, "OUT").andExpect(status().isCreated());
    }

    @Test
    void someoneWhoseLastNightShiftEndsTheNextMorningCanPunchOut() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "22:00", "06:00", 30, 450, 225);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        job(ashaId, kochi, MONDAY.plusDays(1).toString(), "EXITED", null);
        punch(asha, "IN", MONDAY.atTime(22, 0), INDIA);
        clock.now = MONDAY.plusDays(1).atTime(6, 5).atZone(INDIA).toInstant();
        tryPunch(asha, "OUT").andExpect(status().isCreated());
        everyHour(MONDAY.plusDays(1).atTime(6, 10), MONDAY.plusDays(1).atTime(12, 10), INDIA);
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("PRESENT");
        // The next evening there is no work any more.
        clock.now = MONDAY.plusDays(1).atTime(21, 55).atZone(INDIA).toInstant();
        tryPunch(asha, "IN").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.not-active"));
    }

    // ----- "from today" means today where the company works -----

    @Test
    void newHoursWithNoDateNeverReachYesterday() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        var shift = shift(kochi, "09:00", "18:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        clock.now = MONDAY.plusDays(1).atTime(2, 0).atZone(INDIA).toInstant();
        hrPunch(ashaId, "IN", MONDAY, "09:00");
        hrPunch(ashaId, "OUT", MONDAY, "18:00");
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("PRESENT");
        // At two in the morning on Tuesday the full day becomes 9 hours. Monday was worked under the old hours.
        send(admin, put("/api/v1/shifts/" + shift), shiftJson("09:00", "19:00", 60, 540, 240, 0)).andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("PRESENT");
    }

    // ----- job changes entered afterwards -----

    @Test
    void aLeavingDateEnteredLateTakesTheAbsentDaysAway() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        punch(asha, "IN", MONDAY.atTime(9, 0), INDIA);
        punch(asha, "OUT", MONDAY.atTime(18, 0), INDIA);
        everyHour(MONDAY.plusDays(3).atTime(0, 10), MONDAY.plusDays(3).atTime(2, 10), INDIA);
        assertThat(absent()).isEqualTo(2);
        job(ashaId, kochi, MONDAY.plusDays(1).toString(), "EXITED", null);
        assertThat(absent()).isZero();
    }

    @Test
    void aBackDatedMoveToAnotherLegalCompanyDoesNotOpenALockedMonth() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        var other = branch("Pune", INDIA, entity("Other Pvt"));
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        clock.now = MONDAY.plusMonths(1).atTime(12, 0).atZone(INDIA).toInstant();
        hrPunch(ashaId, "IN", MONDAY, "09:00");
        hrPunch(ashaId, "OUT", MONDAY, "18:00");
        lock().andExpect(status().isNoContent());
        var before = day(ashaId, MONDAY);
        job(ashaId, other, "2026-11-01", "ACTIVE", null);
        send(admin, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + MONDAY
                + "\",\"to\":\"" + MONDAY + "\"}").andExpect(status().is2xxSuccessful());
        assertThat(day(ashaId, MONDAY)).isEqualTo(before);
    }

    // ----- overtime after the normal hours -----

    @Test
    void lateMinutesAreMadeUpFirstAndAHalfSaturdayHasOvertimeToo() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var version = JsonPath.<Integer>read(read(admin, ORG + "/branches"), "$.items[0].version");
        send(admin, put(ORG + "/branches/" + kochi), "{\"name\":\"Kochi\",\"legalEntityId\":\"" + entity + "\",\"timeZone\":\"" + INDIA
                + "\",\"version\":" + version + ",\"weeklyOffs\":[{\"dayOfWeek\":6,\"weeks\":[1,2,3,4,5],\"halfDay\":true},"
                + "{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}],\"weeklyOffsFrom\":\"2026-01-01\"}").andExpect(status().is2xxSuccessful());
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        var saturday = LATER.plusDays(5);
        var oldLate = LocalDate.of(2026, 12, 24);
        var oldSaturday = LocalDate.of(2026, 12, 19);
        clock.now = LATER.plusDays(10).atTime(12, 0).atZone(INDIA).toInstant();
        for (var date : List.of(LATER, oldLate)) { // an hour late, and two hours after the end
            hrPunch(ashaId, "IN", date, "10:00");
            hrPunch(ashaId, "OUT", date, "20:00");
        }
        hrPunch(ashaId, "IN", LATER.plusDays(1), "10:00"); // only the hours of a normal day
        hrPunch(ashaId, "OUT", LATER.plusDays(1), "19:00");
        for (var date : List.of(saturday, oldSaturday)) {
            hrPunch(ashaId, "IN", date, "09:00");
            hrPunch(ashaId, "OUT", date, "18:00");
        }
        assertThat(overtimeOf(LATER)).isEqualTo(60);
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.lateMinutes")).isEqualTo(60);
        assertThat(overtimeOf(LATER.plusDays(1))).isZero();
        assertThat(overtimeOf(saturday)).isEqualTo(240);
        assertThat(JsonPath.<String>read(day(ashaId, saturday), "$.overtimeStatus")).isEqualTo("PENDING");
        // Both wait for the manager, the half Saturday like any other day; the earlier days keep their result.
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].title").toString())
                .contains("Mon 28 Dec 2026: 1h 00m", "Sat 2 Jan 2027: 4h 00m");
        send(admin, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + oldSaturday
                + "\",\"to\":\"" + oldLate + "\"}").andExpect(status().is2xxSuccessful());
        assertThat(overtimeOf(oldLate)).isEqualTo(120);
        assertThat(overtimeOf(oldSaturday)).isZero();
    }

    private int overtimeOf(LocalDate date) throws Exception {
        return JsonPath.<Integer>read(day(ashaId, date), "$.overtimeMinutes");
    }

    // ----- shifts that end or start around midnight -----

    @Test
    void anEveningShiftThatEndsAfterMidnightKeepsItsHours() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "14:00", "23:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        punch(asha, "IN", LATER.atTime(14, 0), INDIA);
        everyHour(LATER.atTime(14, 10), LATER.plusDays(1).atTime(0, 10), INDIA);
        // Past midnight and still in: the day waits for the punch-out, and the screen shows the evening's punch.
        assertThat(JsonPath.<String>read(day(ashaId, LATER), "$.status")).isEqualTo("IN_PROGRESS");
        assertThat(JsonPath.<List<String>>read(read(asha, "/api/v1/me/punches/today"), "$.punches[*].kind")).containsExactly("IN");
        punch(asha, "OUT", LATER.plusDays(1).atTime(0, 15), INDIA);
        everyHour(LATER.plusDays(1).atTime(1, 10), LATER.plusDays(1).atTime(6, 10), INDIA);
        var over = day(ashaId, LATER);
        assertThat(JsonPath.<String>read(over, "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(over, "$.workedMinutes")).isEqualTo(555);
        assertThat(JsonPath.<Integer>read(over, "$.overtimeMinutes")).isEqualTo(75);
        assertThat(JsonPath.<String>read(day(ashaId, LATER.plusDays(1)), "$.status")).isEqualTo("IN_PROGRESS");
    }

    @Test
    void someoneWhoNeverPunchesOutHasAMissingPunchAfterFive() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "14:00", "23:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        punch(asha, "IN", LATER.atTime(14, 0), INDIA);
        everyHour(LATER.atTime(14, 10), LATER.plusDays(1).atTime(4, 10), INDIA);
        assertThat(JsonPath.<String>read(day(ashaId, LATER), "$.status")).isEqualTo("IN_PROGRESS");
        everyHour(LATER.plusDays(1).atTime(5, 10), LATER.plusDays(1).atTime(5, 10), INDIA);
        assertThat(JsonPath.<String>read(day(ashaId, LATER), "$.status")).isEqualTo("MISSING_PUNCH");
    }

    @Test
    void someoneWhoseLastEveningEndsAfterMidnightCanPunchOut() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "14:00", "23:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        job(ashaId, kochi, LATER.plusDays(1).toString(), "EXITED", null);
        punch(asha, "IN", LATER.atTime(14, 0), INDIA);
        clock.now = LATER.plusDays(1).atTime(0, 10).atZone(INDIA).toInstant();
        tryPunch(asha, "OUT").andExpect(status().isCreated());
        assertThat(JsonPath.<String>read(day(ashaId, LATER), "$.status")).isEqualTo("PRESENT");
        tryPunch(asha, "IN").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.not-active"));
    }

    @Test
    void aShiftThatStartsAtMidnightCountsPeopleWhoComeEarly() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "00:00", "08:00", 30, 450, 225);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        for (var i = 0; i < 2; i++) {
            punch(asha, "IN", LATER.plusDays(i).atTime(23, 50), INDIA);
            everyHour(LATER.plusDays(i + 1).atTime(0, 10), LATER.plusDays(i + 1).atTime(7, 10), INDIA);
            punch(asha, "OUT", LATER.plusDays(i + 1).atTime(8, 0), INDIA);
        }
        everyHour(LATER.plusDays(3).atTime(0, 10), LATER.plusDays(3).atTime(1, 10), INDIA);
        for (var i = 1; i <= 2; i++) {
            assertThat(JsonPath.<String>read(day(ashaId, LATER.plusDays(i)), "$.status")).isEqualTo("PRESENT");
            assertThat(JsonPath.<Integer>read(day(ashaId, LATER.plusDays(i)), "$.workedMinutes")).isEqualTo(460);
        }
    }

    @Test
    void hrMayAddThePunchesInAnyOrder() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "14:00", "23:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        clock.now = LATER.plusDays(3).atTime(12, 0).atZone(INDIA).toInstant();
        // Tuesday first, then Monday's punch-out after midnight, and its punch-in last.
        hrPunch(ashaId, "IN", LATER.plusDays(1), "14:00");
        hrPunch(ashaId, "OUT", LATER.plusDays(1), "23:00");
        hrPunch(ashaId, "OUT", LATER.plusDays(1), "00:15");
        hrPunch(ashaId, "IN", LATER, "14:00");
        assertThat(JsonPath.<String>read(day(ashaId, LATER), "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.workedMinutes")).isEqualTo(555);
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER.plusDays(1)), "$.workedMinutes")).isEqualTo(480);
    }

    // ----- a shift entered after it was worked -----

    private String otherShift(String name, String start, String end, int full) throws Exception {
        return created("/api/v1/shifts", shiftJson(start, end, 30, full, 225, null)
                .replace("\"Shift\"", "\"" + name + "\"").replace("\"S\"", "\"" + name + "\""));
    }

    private ResultActions give(String shift, LocalDate from) throws Exception {
        return send(admin, put("/api/v1/employees/" + ashaId + "/shifts"), "{\"shiftId\":\"" + shift + "\",\"validFrom\":\"" + from + "\"}");
    }

    @Test
    void aNightShiftEnteredAfterItWasWorkedPutsThePunchesRight() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var night = otherShift("Night", "22:00", "06:00", 450);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        punch(asha, "IN", MONDAY.atTime(22, 0), INDIA);
        punch(asha, "OUT", MONDAY.plusDays(1).atTime(6, 0), INDIA);
        everyHour(MONDAY.plusDays(2).atTime(12, 10), MONDAY.plusDays(2).atTime(12, 10), INDIA);
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("MISSING_PUNCH");
        give(night, MONDAY).andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(day(ashaId, MONDAY), "$.workedMinutes")).isEqualTo(450);
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY.plusDays(1)), "$.status")).isEqualTo("ABSENT");
        var list = read(admin, PUNCHES + "?from=" + MONDAY + "&to=" + MONDAY.plusDays(1) + "&employeeId=" + ashaId);
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].businessDate")).containsOnly(MONDAY.toString());
        // Back to days: the punch-out goes back to its own date.
        send(admin, put("/api/v1/employees/" + ashaId + "/shifts"), "{\"validFrom\":\"" + MONDAY + "\"}").andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("MISSING_PUNCH");
    }

    @Test
    void aMidnightShiftEnteredLateTakesThePunchInOfTheEveningBefore() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var midnight = otherShift("Midnight", "00:00", "08:00", 450);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        punch(asha, "IN", LATER.atTime(9, 0), INDIA);
        punch(asha, "OUT", LATER.atTime(18, 0), INDIA);
        punch(asha, "IN", LATER.atTime(23, 50), INDIA);
        punch(asha, "OUT", LATER.plusDays(1).atTime(8, 0), INDIA);
        clock.now = LATER.plusDays(1).atTime(12, 0).atZone(INDIA).toInstant();
        give(midnight, LATER.plusDays(1)).andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.workedMinutes")).isEqualTo(480);
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER.plusDays(1)), "$.workedMinutes")).isEqualTo(460);
    }

    @Test
    void aShiftChangeNeverMovesAPunchOutOfALockedMonth() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var midnight = otherShift("Midnight", "00:00", "08:00", 450);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        var last = LocalDate.of(2026, 12, 31);
        punch(asha, "IN", last.atTime(23, 50), INDIA);
        punch(asha, "OUT", last.plusDays(1).atTime(8, 0), INDIA);
        clock.now = last.plusDays(3).atTime(12, 0).atZone(INDIA).toInstant();
        everyHour(last.plusDays(3).atTime(12, 0), last.plusDays(3).atTime(12, 0), INDIA);
        send(admin, post("/api/v1/attendance/days/absent"), "{\"employeeId\":\"" + ashaId + "\",\"date\":\"" + last
                + "\",\"reason\":\"Checked by HR\"}").andExpect(status().isNoContent());
        send(admin, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entity + "\",\"month\":\"2026-12-01\"}")
                .andExpect(status().isNoContent());
        // The midnight shift of 1 January would take the punch-in of 31 December, but December is locked.
        give(midnight, last.plusDays(1)).andExpect(status().is2xxSuccessful());
        give(midnight, last).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
        var list = read(admin, PUNCHES + "?from=" + last + "&to=" + last.plusDays(1) + "&employeeId=" + ashaId);
        assertThat(JsonPath.<List<String>>read(list, "$.items[?(@.kind=='IN')].businessDate")).containsExactly(last.toString());
        assertThat(JsonPath.<String>read(day(ashaId, last), "$.status")).isEqualTo("ABSENT");
    }

    @Test
    void calculatingAgainKeepsTheRuleOfEarlierDays() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "14:00", "23:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        punch(asha, "IN", MONDAY.atTime(14, 0), INDIA);
        punch(asha, "OUT", MONDAY.plusDays(1).atTime(0, 15), INDIA);
        everyHour(MONDAY.plusDays(2).atTime(12, 10), MONDAY.plusDays(2).atTime(12, 10), INDIA);
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("MISSING_PUNCH");
        send(admin, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + MONDAY
                + "\",\"to\":\"" + MONDAY.plusDays(1) + "\"}").andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("MISSING_PUNCH");
    }

    // ----- the month lock and waiting overtime -----

    @Test
    void aMonthWithWaitingOvertimeCannotBeLocked() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        clock.now = MONDAY.plusMonths(1).atTime(12, 0).atZone(INDIA).toInstant();
        hrPunch(ashaId, "IN", MONDAY, "09:00");
        hrPunch(ashaId, "OUT", MONDAY, "20:00");
        lock().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.waiting"));
        var request = JsonPath.<String>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id");
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "").andExpect(status().isNoContent());
        lock().andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.overtimeStatus")).isEqualTo("APPROVED");
    }

    // ----- days without a shift, missing set-up, and people without a sign-in -----

    @Test
    void aMonthWithDaysWithoutAShiftIsShownAndCannotBeLocked() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        punch(asha, "IN", MONDAY.atTime(9, 0), INDIA);
        punch(asha, "OUT", MONDAY.atTime(18, 0), INDIA);
        clock.now = MONDAY.plusMonths(1).atTime(12, 0).atZone(INDIA).toInstant();
        lock().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.no-shift"))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0]").value("Asha Test, 2026-11-01"));
        var file = read(admin, "/api/v1/reports/attendance-totals/run?size=50&f.from=2026-11-01&f.to=2026-11-30");
        var keys = JsonPath.<List<String>>read(file, "$.columns[*].key");
        assertThat(JsonPath.<List<Object>>read(file, "$.rows[0]").get(keys.indexOf("noShift")).toString()).isEqualTo("30");
        // A shift from the first of the month solves them all.
        var id = created("/api/v1/shifts", shiftJson("09:00", "18:00", 60, 480, 240, null));
        give(id, LocalDate.of(2026, 11, 1)).andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(day(ashaId, MONDAY), "$.status")).isEqualTo("PRESENT");
        lock().andExpect(status().isNoContent());
    }

    @Test
    void hrSeesWhatIsStillMissingInTheSetUp() throws Exception {
        clock.now = LocalDate.of(2026, 10, 31).atTime(12, 0).atZone(INDIA).toInstant();
        var check = "/api/v1/attendance/setup-check";
        assertThat(JsonPath.<List<Object>>read(read(admin, check), "$[*]")).isEmpty(); // nobody works anywhere yet
        var kochi = branch("Kochi", INDIA, entity);
        branch("Empty branch", INDIA, entity);
        job(mgrId, kochi, "2026-01-01", "ACTIVE", null);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        var ravi = employee("Ravi");
        job(ravi, kochi, "2026-01-01", "ACTIVE", null);
        var all = read(admin, check);
        assertThat(JsonPath.<List<String>>read(all, "$[*].kind")).containsExactly("NO_SHIFT", "NO_WEEKLY_OFF", "NO_HOLIDAYS", "NO_MANAGER");
        assertThat(JsonPath.<Integer>read(all, "$[0].people")).isEqualTo(3);
        assertThat(JsonPath.<List<String>>read(all, "$[0].names")).containsExactly("Kochi");
        assertThat(JsonPath.<Integer>read(all, "$[2].year")).isEqualTo(2026);
        // Mira leads the company: someone reports to them, so only Ravi's manager was forgotten.
        assertThat(JsonPath.<List<String>>read(all, "$[3].names")).containsExactly("Ravi Test");
        // A shift for the branch, a weekly off and a holiday solve three of them; from November next year is asked for too.
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var version = JsonPath.<Integer>read(read(admin, ORG + "/branches"), "$.items[1].version");
        send(admin, put(ORG + "/branches/" + kochi), "{\"name\":\"Kochi\",\"legalEntityId\":\"" + entity + "\",\"timeZone\":\"" + INDIA
                + "\",\"version\":" + version + ",\"weeklyOffs\":[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]}")
                .andExpect(status().is2xxSuccessful());
        var calendar = created("/api/v1/holiday-calendars/sample", "{\"year\":2026}");
        send(admin, put("/api/v1/holiday-calendars/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}")
                .andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<List<String>>read(read(admin, check), "$[*].kind")).containsExactly("NO_MANAGER");
        clock.now = LocalDate.of(2026, 11, 1).atTime(12, 0).atZone(INDIA).toInstant();
        var november = read(admin, check);
        assertThat(JsonPath.<List<String>>read(november, "$[*].kind")).containsExactly("NO_HOLIDAYS", "NO_MANAGER");
        assertThat(JsonPath.<Integer>read(november, "$[0].year")).isEqualTo(2027);
        job(ravi, kochi, "2026-11-01", "ACTIVE", mgrId);
        assertThat(JsonPath.<List<String>>read(read(admin, check), "$[*].kind")).containsExactly("NO_HOLIDAYS");
        mvc.perform(get(check).cookie(asha.session())).andExpect(status().isForbidden());
    }

    @Test
    void hrDecidesTheOvertimeOfSomeoneWithoutASignIn() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var ravi = employee("Ravi");
        job(ravi, kochi, "2026-01-01", "ACTIVE", mgrId);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        clock.now = MONDAY.plusMonths(1).atTime(12, 0).atZone(INDIA).toInstant();
        for (var who : List.of(ravi, ashaId)) {
            hrPunch(who, "IN", MONDAY, "09:00");
            hrPunch(who, "OUT", MONDAY, "20:00");
        }
        assertThat(JsonPath.<Boolean>read(day(ravi, MONDAY), "$.overtimeForHr")).isTrue();
        assertThat(JsonPath.<Boolean>read(day(ashaId, MONDAY), "$.overtimeForHr")).isFalse();
        var decide = "/api/v1/attendance/days/overtime";
        var body = "{\"employeeId\":\"" + ravi + "\",\"date\":\"" + MONDAY + "\",\"approve\":";
        // Asha can sign in, so hers goes to her manager. A rejection needs a reason, and an employee decides nothing.
        send(admin, post(decide), body.replace(ravi, ashaId) + "true}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("overtime.not-for-hr"));
        send(admin, post(decide), body + "false}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.reason"));
        send(asha, post(decide), body + "true}").andExpect(status().isForbidden());
        // Another company does not reach him.
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var mine = company;
        company = other;
        var stranger = person(true);
        company = mine;
        send(stranger, post(decide), body + "true}").andExpect(status().is4xxClientError());
        assertThat(JsonPath.<String>read(day(ravi, MONDAY), "$.overtimeStatus")).isEqualTo("PENDING");
        // It holds up the lock until HR has decided.
        var request = JsonPath.<String>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id");
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "").andExpect(status().isNoContent());
        lock().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.waiting"))
                .andExpect(jsonPath("$.items[0]").value("Ravi Test, " + MONDAY));
        send(admin, post(decide), body + "true}").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(day(ravi, MONDAY), "$.overtimeStatus")).isEqualTo("APPROVED");
        lock().andExpect(status().isNoContent());
        send(admin, post(decide), body + "true}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
    }

    // ----- work on a weekly off or holiday (days from 25 December 2026) -----

    /** 27 December 2026 is a Sunday; it is noon on the Monday after. */
    private static final LocalDate SUNDAY = LATER.minusDays(1);

    private String sundayWork() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        var version = JsonPath.<Integer>read(read(admin, ORG + "/branches"), "$.items[0].version");
        send(admin, put(ORG + "/branches/" + kochi), "{\"name\":\"Kochi\",\"legalEntityId\":\"" + entity + "\",\"timeZone\":\"" + INDIA
                + "\",\"version\":" + version + ",\"weeklyOffs\":[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}],"
                + "\"weeklyOffsFrom\":\"2026-01-01\"}").andExpect(status().is2xxSuccessful());
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        clock.now = LATER.atTime(12, 0).atZone(INDIA).toInstant();
        worked(ashaId, SUNDAY, "18:00");
        return kochi;
    }

    private void worked(String employeeId, LocalDate date, String until) throws Exception {
        hrPunch(employeeId, "IN", date, "09:00");
        hrPunch(employeeId, "OUT", date, until);
    }

    private String dayOffStatus(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.dayOffStatus");
    }

    /** The minutes of each day off that earn something. */
    private List<Integer> earning() {
        return asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), LocalDate.of(2026, 11, 1), LATER).stream()
                .map(w -> w.workedMinutes()).toList());
    }

    private String waitingDayOff() throws Exception {
        var ids = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[?(@.type=='attendance.dayoff')].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    @Test
    void workOnADayOffEarnsNothingUntilTheManagerApprovesIt() throws Exception {
        sundayWork();
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("PENDING");
        assertThat(earning()).isEmpty();
        send(mgr, post("/api/v1/approvals/" + waitingDayOff() + "/approve"), "").andExpect(status().isNoContent());
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("APPROVED");
        assertThat(earning()).containsExactly(480);
        // Other hours are asked again; the hours stay on the day when the manager says no.
        hrPunch(ashaId, "OUT", SUNDAY, "19:00");
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("PENDING");
        assertThat(earning()).isEmpty();
        send(mgr, post("/api/v1/approvals/" + waitingDayOff() + "/reject"), "{\"note\":\"Not agreed\"}").andExpect(status().isNoContent());
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("REJECTED");
        assertThat(JsonPath.<Integer>read(day(ashaId, SUNDAY), "$.workedMinutes")).isEqualTo(540);
        assertThat(earning()).isEmpty();
    }

    @Test
    void aDayOffThatIsNotOverIsNotAskedYetAndEarnsNothing() throws Exception {
        sundayWork();
        send(mgr, post("/api/v1/approvals/" + waitingDayOff() + "/approve"), "").andExpect(status().isNoContent());
        clock.now = SUNDAY.plusDays(7).atTime(19, 0).atZone(INDIA).toInstant();
        worked(ashaId, SUNDAY.plusDays(7), "18:00");
        assertThat(dayOffStatus(SUNDAY.plusDays(7))).isEqualTo("NONE");
        assertThat(JsonPath.<Boolean>read(day(ashaId, SUNDAY.plusDays(7)), "$.workedOnOffDay")).isTrue();
        assertThat(asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), SUNDAY, SUNDAY.plusDays(7)))).hasSize(1);
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].type")).isEmpty();
    }

    @Test
    void aMonthWithWaitingDayOffWorkCannotBeLocked() throws Exception {
        sundayWork();
        clock.now = LATER.plusDays(7).atTime(12, 0).atZone(INDIA).toInstant();
        lock("2026-12-01").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.waiting"))
                .andExpect(jsonPath("$.items[0]").value("Asha Test, " + SUNDAY));
        assertThat(JsonPath.<Integer>read(read(admin, "/api/v1/attendance/totals?from=2026-12-01&to=2026-12-31"), "$[0].workedOffPendingDays")).isOne();
        var request = waitingDayOff();
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "").andExpect(status().isNoContent());
        lock("2026-12-01").andExpect(status().isNoContent());
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("APPROVED");
    }

    @Test
    void earlierDaysOffKeepTheirResult() throws Exception {
        sundayWork();
        worked(ashaId, SUNDAY.minusDays(7), "18:00");
        assertThat(dayOffStatus(SUNDAY.minusDays(7))).isEqualTo("NONE");
        assertThat(earning()).containsExactly(480);
    }

    @Test
    void theCompanyCanSwitchTheApprovalOffFromADate() throws Exception {
        sundayWork();
        var rules = read(admin, "/api/v1/attendance/rules");
        assertThat(JsonPath.<Boolean>read(rules, "$.dayOffNeedsApproval")).isTrue();
        var off = rules.replace("\"dayOffNeedsApproval\":true", "\"dayOffNeedsApproval\":false");
        off = off.substring(0, off.length() - 1) + ",\"rulesFrom\":\"";
        send(admin, put("/api/v1/attendance/rules"), off + LATER + "\"}").andExpect(status().isNoContent());
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("PENDING"); // before the date, so it still waits
        rules = read(admin, "/api/v1/attendance/rules");
        var on = rules.replace("\"dayOffNeedsApproval\":false", "\"dayOffNeedsApproval\":true");
        send(admin, put("/api/v1/attendance/rules"), on.substring(0, on.length() - 1) + ",\"rulesFrom\":\"" + LATER + "\"}")
                .andExpect(status().isNoContent());
        rules = read(admin, "/api/v1/attendance/rules").replace("\"dayOffNeedsApproval\":true", "\"dayOffNeedsApproval\":false");
        send(admin, put("/api/v1/attendance/rules"), rules.substring(0, rules.length() - 1) + ",\"rulesFrom\":\"" + SUNDAY + "\"}")
                .andExpect(status().isNoContent());
        assertThat(dayOffStatus(SUNDAY)).isEqualTo("NONE");
        assertThat(earning()).containsExactly(480);
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].type")).isEmpty();
    }

    @Test
    void hrDecidesDayOffWorkOfSomeoneWithoutASignIn() throws Exception {
        var kochi = sundayWork();
        var ravi = employee("Ravi");
        job(ravi, kochi, "2026-01-01", "ACTIVE", mgrId);
        worked(ravi, SUNDAY, "14:00");
        assertThat(JsonPath.<Boolean>read(day(ravi, SUNDAY), "$.dayOffForHr")).isTrue();
        assertThat(JsonPath.<Boolean>read(day(ashaId, SUNDAY), "$.dayOffForHr")).isFalse();
        var decide = "/api/v1/attendance/days/day-off";
        var body = "{\"employeeId\":\"" + ravi + "\",\"date\":\"" + SUNDAY + "\",\"approve\":";
        send(admin, post(decide), body.replace(ravi, ashaId) + "true}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("day-off.not-for-hr"));
        send(admin, post(decide), body + "false}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.reason"));
        send(asha, post(decide), body + "true}").andExpect(status().isForbidden());
        // Another company does not reach him.
        var mine = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var stranger = person(true);
        company = mine;
        send(stranger, post(decide), body + "true}").andExpect(status().is4xxClientError());
        assertThat(JsonPath.<String>read(day(ravi, SUNDAY), "$.dayOffStatus")).isEqualTo("PENDING");
        send(admin, post(decide), body + "true}").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(day(ravi, SUNDAY), "$.dayOffStatus")).isEqualTo("APPROVED");
    }

    // ----- one person's own weekly offs, and people who do not need to punch -----

    private static final String EVERY = "\"weeks\":[1,2,3,4,5]";
    private static final String WEDNESDAYS = "[{\"dayOfWeek\":3," + EVERY + ",\"halfDay\":false}]";

    private ResultActions ownOffs(Person who, String employeeId, String pattern, LocalDate from) throws Exception {
        return send(who, put("/api/v1/employees/" + employeeId + "/working-time/weekly-offs"),
                "{\"weeklyOffs\":" + pattern + ",\"validFrom\":\"" + from + "\"}");
    }

    private ResultActions punching(Person who, String employeeId, boolean needed, LocalDate from) throws Exception {
        return send(who, put("/api/v1/employees/" + employeeId + "/working-time/punching"),
                "{\"punchNeeded\":" + needed + ",\"validFrom\":\"" + from + "\"}");
    }

    private String workingTime(String employeeId) throws Exception {
        return read(admin, "/api/v1/employees/" + employeeId + "/working-time");
    }

    private String statusOf(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.status");
    }

    private void calculate(LocalDate from, LocalDate to) throws Exception {
        send(admin, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + from + "\",\"to\":\""
                + to + "\"}").andExpect(status().isOk());
    }

    @Test
    void ownWeeklyOffsCountFromTheirDateInsteadOfTheBranchs() throws Exception {
        sundayWork(); // the branch is closed on Sundays
        clock.now = LATER.plusDays(6).atTime(12, 0).atZone(INDIA).toInstant(); // Sunday 3 January 2027
        calculate(LATER.minusDays(5), LATER.plusDays(5));
        var wednesday = LATER.plusDays(2);
        assertThat(statusOf(wednesday)).isEqualTo("ABSENT");
        ownOffs(admin, ashaId, WEDNESDAYS, LATER).andExpect(status().isNoContent());
        assertThat(statusOf(wednesday)).isEqualTo("WEEKLY_OFF");
        assertThat(statusOf(LATER.minusDays(5))).isEqualTo("ABSENT"); // the Wednesday before the date
        assertThat(statusOf(SUNDAY)).isEqualTo("WEEKLY_OFF");
        clock.now = LATER.plusDays(7).atTime(12, 0).atZone(INDIA).toInstant();
        calculate(LATER, LATER.plusDays(6));
        assertThat(statusOf(LATER.plusDays(6))).isEqualTo("ABSENT"); // her Sundays are working days now
        // Work on her own day off goes to her manager like any other day off.
        worked(ashaId, wednesday, "18:00");
        assertThat(dayOffStatus(wednesday)).isEqualTo("PENDING");
        var view = workingTime(ashaId);
        assertThat(JsonPath.<Boolean>read(view, "$.ownWeeklyOffs")).isTrue();
        assertThat(JsonPath.<List<Integer>>read(view, "$.weeklyOffs[*].dayOfWeek")).containsExactly(3);
        assertThat(JsonPath.<List<Integer>>read(read(asha, "/api/v1/me/time"), "$.weeklyOffs[*].dayOfWeek")).containsExactly(3);
        // Back to the branch's from Thursday: Wednesday keeps what it was.
        ownOffs(admin, ashaId, "null", LATER.plusDays(3)).andExpect(status().isNoContent());
        assertThat(statusOf(wednesday)).isEqualTo("WEEKLY_OFF");
        assertThat(statusOf(LATER.plusDays(6))).isEqualTo("WEEKLY_OFF");
        view = workingTime(ashaId);
        assertThat(JsonPath.<Boolean>read(view, "$.ownWeeklyOffs")).isFalse();
        assertThat(JsonPath.<List<Integer>>read(view, "$.weeklyOffs[*].dayOfWeek")).containsExactly(7);
        assertThat(JsonPath.<List<Boolean>>read(view, "$.weeklyOffHistory[*].own")).containsExactly(true, false);
    }

    @Test
    void ownWeeklyOffsMayBeHalfInSomeWeeksOrNone() throws Exception {
        sundayWork();
        clock.now = LATER.plusDays(8).atTime(12, 0).atZone(INDIA).toInstant();
        // The first Saturday of the month is half: 2 January 2027 is one.
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":6,\"weeks\":[1,3],\"halfDay\":true}]", LATER).andExpect(status().isNoContent());
        worked(ashaId, LATER.plusDays(5), "13:00");
        assertThat(statusOf(LATER.plusDays(5))).isEqualTo("PRESENT");
        ownOffs(admin, ashaId, "[]", LATER).andExpect(status().isNoContent());
        assertThat(statusOf(LATER.plusDays(5))).isEqualTo("HALF_DAY");
        assertThat(statusOf(LATER.plusDays(6))).isEqualTo("ABSENT");
        assertThat(JsonPath.<Boolean>read(workingTime(ashaId), "$.ownWeeklyOffs")).isTrue();
    }

    @Test
    void ownWeeklyOffsAndPunchingAreCheckedAndProtected() throws Exception {
        sundayWork();
        for (var wrong : List.of("[{\"dayOfWeek\":8," + EVERY + ",\"halfDay\":false}]", "[{\"dayOfWeek\":3,\"weeks\":[],\"halfDay\":false}]",
                "[{\"dayOfWeek\":3," + EVERY + ",\"halfDay\":false},{\"dayOfWeek\":3,\"weeks\":[1],\"halfDay\":true}]")) {
            ownOffs(admin, ashaId, wrong, LATER).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("weekly-offs.pattern"));
        }
        ownOffs(asha, ashaId, WEDNESDAYS, LATER).andExpect(status().isForbidden());
        punching(asha, ashaId, false, LATER).andExpect(status().isForbidden());
        var mine = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var stranger = person(true);
        company = mine;
        ownOffs(stranger, ashaId, WEDNESDAYS, LATER).andExpect(status().is4xxClientError());
        punching(stranger, ashaId, false, LATER).andExpect(status().is4xxClientError());
        send(stranger, get("/api/v1/employees/" + ashaId + "/working-time"), "").andExpect(status().is4xxClientError());
        assertThat(JsonPath.<List<?>>read(workingTime(ashaId), "$.weeklyOffHistory")).isEmpty();
        assertThat(JsonPath.<List<?>>read(workingTime(ashaId), "$.punchingHistory")).isEmpty();
        // The rows themselves are closed to another company.
        ownOffs(admin, ashaId, WEDNESDAYS, LATER).andExpect(status().isNoContent());
        punching(admin, ashaId, false, LATER).andExpect(status().isNoContent());
        var other = TenantContext.runAs(new TenantContext.Scope(null, companies.createCompany("Third " + UUID.randomUUID(), null)),
                () -> List.of(ownOffRows.findAll().size(), punchingRows.findAll().size(),
                        ownOffRows.findByEmployeeIdOrderByValidFromAsc(UUID.fromString(ashaId)).size()));
        assertThat(other).containsExactly(0, 0, 0);
        // A locked month takes no change.
        clock.now = MONDAY.plusMonths(1).atTime(12, 0).atZone(INDIA).toInstant();
        punching(admin, ashaId, false, MONDAY.withDayOfMonth(1)).andExpect(status().isNoContent());
        lock().andExpect(status().isNoContent());
        ownOffs(admin, ashaId, WEDNESDAYS, MONDAY).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
        punching(admin, ashaId, true, MONDAY).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
    }

    @Test
    void someoneWhoDoesNotNeedToPunchIsPresentOnWorkingDays() throws Exception {
        sundayWork();
        clock.now = LATER.plusDays(3).atTime(12, 0).atZone(INDIA).toInstant(); // Thursday
        calculate(SUNDAY.minusDays(1), LATER.plusDays(2));
        assertThat(statusOf(LATER)).isEqualTo("ABSENT");
        // A forgotten punch-out, and a late short day with an evening that would have been overtime.
        hrPunch(ashaId, "IN", LATER.plusDays(1), "09:00");
        hrPunch(ashaId, "IN", LATER.plusDays(2), "13:00");
        hrPunch(ashaId, "OUT", LATER.plusDays(2), "15:00");
        punching(admin, ashaId, false, LATER).andExpect(status().isNoContent());
        assertThat(statusOf(SUNDAY.minusDays(1))).isEqualTo("ABSENT"); // before the date
        assertThat(statusOf(SUNDAY)).isEqualTo("WEEKLY_OFF");
        for (var i = 0; i < 3; i++) {
            var row = day(ashaId, LATER.plusDays(i));
            assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("PRESENT");
            assertThat(JsonPath.<Integer>read(row, "$.lateMinutes")).isZero();
            assertThat(JsonPath.<Integer>read(row, "$.overtimeMinutes")).isZero();
            assertThat(JsonPath.<Boolean>read(row, "$.punchNotNeeded")).isTrue();
        }
        assertThat(statusOf(LATER.plusDays(3))).isEqualTo("IN_PROGRESS"); // today is not over
        assertThat(asCompany(batch::sendAlerts)).isZero();
        // From Tuesday she punches again.
        punching(admin, ashaId, true, LATER.plusDays(1)).andExpect(status().isNoContent());
        assertThat(statusOf(LATER)).isEqualTo("PRESENT");
        assertThat(statusOf(LATER.plusDays(1))).isEqualTo("MISSING_PUNCH");
        assertThat(asCompany(batch::sendAlerts)).isOne();
    }

    @Test
    void aDirectorWithoutAShiftOrPunchesDoesNotHoldUpTheLock() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        clock.now = MONDAY.plusMonths(1).atTime(12, 0).atZone(INDIA).toInstant();
        var check = read(admin, "/api/v1/attendance/setup-check");
        assertThat(JsonPath.<List<Integer>>read(check, "$[?(@.kind=='NO_SHIFT')].people")).containsExactly(1);
        assertThat(JsonPath.<List<String>>read(check, "$[*].kind")).contains("NO_WEEKLY_OFF");
        lock().andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.no-shift"));
        punching(admin, ashaId, false, LocalDate.of(2026, 11, 1)).andExpect(status().isNoContent());
        ownOffs(admin, ashaId, WEDNESDAYS, LocalDate.of(2026, 11, 1)).andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(read(admin, "/api/v1/attendance/setup-check"), "$[*].kind"))
                .doesNotContain("NO_SHIFT", "NO_WEEKLY_OFF");
        // November 2026 has 30 days, 4 of them Wednesdays; the days were filled at once, though she never punched.
        var totals = read(admin, "/api/v1/attendance/totals?from=2026-11-01&to=2026-11-30");
        assertThat(JsonPath.<Integer>read(totals, "$[0].present")).isEqualTo(26);
        assertThat(JsonPath.<Integer>read(totals, "$[0].weeklyOffs")).isEqualTo(4);
        lock().andExpect(status().isNoContent());
    }

    // ----- an excused late arrival or early leaving: the approver picks (rule R3) -----

    /** Asks to remove the marks of the day and returns the approval request. */
    private String excuse(LocalDate date) throws Exception {
        send(asha, post("/api/v1/me/corrections"), "{\"date\":\"" + date + "\",\"type\":\"REGULARIZATION\","
                + "\"effect\":\"REMOVE_MARKS\",\"reason\":\"The buses were on strike\"}").andExpect(status().isCreated());
        var inbox = read(mgr, "/api/v1/approvals/inbox?size=50");
        return JsonPath.<List<String>>read(inbox, "$.items[?(@.type=='attendance.correction')].id").getFirst();
    }

    private ResultActions approve(Person who, String request, String body) throws Exception {
        return send(who, post("/api/v1/approvals/" + request + "/approve"), body);
    }

    private void isDay(LocalDate date, String status, int worked, int credit, int overtime) throws Exception {
        var row = day(ashaId, date);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo(status);
        assertThat(JsonPath.<Integer>read(row, "$.workedMinutes")).isEqualTo(worked);
        assertThat(JsonPath.<Integer>read(row, "$.creditMinutes")).isEqualTo(credit);
        assertThat(JsonPath.<Integer>read(row, "$.overtimeMinutes")).isEqualTo(overtime);
    }

    @Test
    void theApproverPicksWhetherAnExcuseGivesCredit() throws Exception {
        sundayWork();
        clock.now = LATER.plusDays(3).atTime(12, 0).atZone(INDIA).toInstant();
        for (var i = 0; i < 2; i++) { // Monday and Tuesday: an hour late, two hours longer
            hrPunch(ashaId, "IN", LATER.plusDays(i), "10:00");
            hrPunch(ashaId, "OUT", LATER.plusDays(i), "20:00");
        }
        worked(ashaId, LATER.plusDays(2), "16:00"); // Wednesday: leaves two hours early
        isDay(LATER, "PRESENT", 540, 0, 60);
        var request = excuse(LATER);
        var detail = read(mgr, "/api/v1/approvals/" + request);
        assertThat(JsonPath.<List<String>>read(detail, "$.choices")).containsExactly("MARK_ONLY", "WITH_CREDIT");
        // It must be picked, and only from the two.
        for (var body : List.of("", "{\"note\":\"Fine\"}", "{\"choice\":\"DOUBLE\"}")) {
            approve(mgr, request, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("approval.choice"));
        }
        // Not by the person who asked.
        approve(asha, request, "{\"choice\":\"WITH_CREDIT\"}").andExpect(status().is4xxClientError());
        isDay(LATER, "PRESENT", 540, 0, 60);
        approve(mgr, request, "{\"choice\":\"MARK_ONLY\"}").andExpect(status().isNoContent());
        isDay(LATER, "PRESENT", 540, 0, 60);
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.lateMinutes")).isZero();
        assertThat(JsonPath.<String>read(read(asha, "/api/v1/approvals/" + request), "$.choice")).isEqualTo("MARK_ONLY");

        var tuesday = LATER.plusDays(1);
        approve(mgr, excuse(tuesday), "{\"choice\":\"WITH_CREDIT\"}").andExpect(status().isNoContent());
        isDay(tuesday, "PRESENT", 540, 60, 120);
        assertThat(JsonPath.<Integer>read(day(ashaId, tuesday), "$.lateMinutes")).isZero();
        // The manager is asked for the two hours now, not for the one before.
        var titles = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox?size=50"), "$.items[?(@.type=='attendance.overtime')].title");
        assertThat(titles).filteredOn(t -> t.contains("29 Dec")).singleElement().asString().endsWith("2h 00m");

        var wednesday = LATER.plusDays(2);
        isDay(wednesday, "HALF_DAY", 360, 0, 0);
        approve(mgr, excuse(wednesday), "{\"choice\":\"WITH_CREDIT\"}").andExpect(status().isNoContent());
        isDay(wednesday, "PRESENT", 360, 120, 0);
        // It stays after calculating again, and goes when a corrected punch shows there was nothing to excuse.
        calculate(LATER, wednesday);
        isDay(tuesday, "PRESENT", 540, 60, 120);
        isDay(wednesday, "PRESENT", 360, 120, 0);
        hrPunch(ashaId, "OUT", wednesday, "18:00");
        isDay(wednesday, "PRESENT", 480, 0, 0);
    }

    @Test
    void otherRequestsHaveNoChoiceAndARejectedExcuseGivesNothing() throws Exception {
        sundayWork();
        clock.now = LATER.plusDays(1).atTime(12, 0).atZone(INDIA).toInstant();
        hrPunch(ashaId, "IN", LATER, "10:00");
        hrPunch(ashaId, "OUT", LATER, "20:00");
        var overtime = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox?size=50"),
                "$.items[?(@.type=='attendance.overtime')].id").getFirst();
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/" + overtime), "$.choices")).isEmpty();
        approve(mgr, overtime, "{\"choice\":\"WITH_CREDIT\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("approval.choice"));
        send(mgr, post("/api/v1/approvals/" + excuse(LATER) + "/reject"), "{\"note\":\"No strike that day\"}").andExpect(status().isNoContent());
        isDay(LATER, "PRESENT", 540, 0, 60);
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.lateMinutes")).isEqualTo(60);
    }

    // ----- extra shifts, hours over the limit and long duty (rules R1, R2 and R4) -----

    private static final LocalDate TUESDAY = LATER.plusDays(1);
    private static final String EXTRAS = "/api/v1/attendance/extra-shifts";

    private void rules(String more, LocalDate from) throws Exception {
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/attendance/rules"), "$.version");
        tryRules(more, from, version).andExpect(status().is2xxSuccessful());
    }

    private ResultActions tryRules(String more, LocalDate from, int version) throws Exception {
        return send(admin, put("/api/v1/attendance/rules"), "{\"overtimeMinMinutes\":30,\"overtimeDailyLimitMinutes\":240,"
                + "\"overtimeNeedsApproval\":true,\"overtimeRateWorking\":1.5,\"missingInAlertMinutes\":30,\"missingOutAlertMinutes\":60,"
                + "\"version\":" + version + ",\"rulesFrom\":\"" + from + "\"" + more + "}");
    }

    /** A hospital with three shifts of 8 hours and no break; Asha has the morning, the evening or the night. */
    private Map<String, String> hospital(String own) throws Exception {
        clock.now = LATER.minusDays(3).atTime(12, 0).atZone(INDIA).toInstant();
        var kochi = branch("Kochi", INDIA, entity);
        var out = new java.util.HashMap<String, String>();
        out.put("office", shift(kochi, "09:00", "18:00", 60, 480, 240));
        out.put("morning", free("Morning", "06:00", "14:00"));
        out.put("evening", free("Evening", "14:00", "22:00"));
        out.put("night", free("Night", "22:00", "06:00"));
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        give(out.get(own), LocalDate.of(2026, 1, 1)).andExpect(status().is2xxSuccessful());
        rules(",\"extraShifts\":true", LocalDate.of(2026, 12, 25));
        return out;
    }

    private String free(String name, String start, String end) throws Exception {
        return created("/api/v1/shifts", "{\"name\":\"" + name + "\",\"code\":\"" + name + "\",\"flexible\":false,\"startTime\":\"" + start
                + "\",\"endTime\":\"" + end + "\",\"breakMinutes\":0,\"fullDayMinutes\":480,\"halfDayMinutes\":240,\"lateGraceMinutes\":10,"
                + "\"earlyGraceMinutes\":10}");
    }

    private ResultActions extra(Person who, LocalDate date, String shift) throws Exception {
        return send(who, post(EXTRAS), "{\"employeeId\":\"" + ashaId + "\",\"date\":\"" + date + "\",\"shiftId\":\"" + shift + "\"}");
    }

    private String added(LocalDate date, String shift) throws Exception {
        return JsonPath.read(extra(mgr, date, shift).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** Punches as "I14:00" or "O06:00", each "+" one day after Monday; then the morning of the day after the last one. */
    private void works(String... punches) throws Exception {
        var last = LATER;
        for (var text : punches) {
            var later = text.lastIndexOf('+') + 1;
            last = LATER.plusDays(later);
            punch(asha, text.charAt(later) == 'I' ? "IN" : "OUT", last.atTime(LocalTime.parse(text.substring(later + 1))), INDIA);
        }
        everyHour(last.plusDays(1).atTime(11, 10), last.plusDays(1).atTime(12, 10), INDIA);
    }

    /** The own shift: status, worked and overtime. */
    private void own(LocalDate date, String status, int worked, int overtime) throws Exception {
        var day = day(ashaId, date);
        assertThat(List.of(JsonPath.<String>read(day, "$.status"), JsonPath.<Integer>read(day, "$.workedMinutes"),
                JsonPath.<Integer>read(day, "$.overtimeMinutes"))).as(day).isEqualTo(List.of(status, worked, overtime));
    }

    /** An extra shift of the day: state, part, worked, overtime and approval. */
    private void extraIs(LocalDate date, int index, String state, String part, int worked, int overtime, String approval) throws Exception {
        var day = day(ashaId, date);
        var e = "$.extraShifts[" + index + "].";
        assertThat(List.of(JsonPath.<String>read(day, e + "state"), JsonPath.<String>read(day, e + "part"), JsonPath.<Integer>read(day, e + "workedMinutes"),
                JsonPath.<Integer>read(day, e + "overtimeMinutes"), JsonPath.<String>read(day, e + "approvalStatus"))).as(day)
                .isEqualTo(List.of(state, part, worked, overtime, approval));
    }

    private int longDuty(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.longDutyMinutes");
    }

    @Test
    void theHoursOverTheOvertimeLimitAreShownAndNotCounted() throws Exception {
        hospital("morning");
        works("I06:00", "O22:00");
        own(LATER, "PRESENT", 960, 240);
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.overLimitMinutes")).isEqualTo(240);
        var request = JsonPath.<String>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id");
        assertThat(read(mgr, "/api/v1/approvals/" + request)).contains("Over the limit", "4h 00m more, not counted (limit 4h 00m a day)");
        assertThat(JsonPath.<Integer>read(read(admin, "/api/v1/attendance/totals?from=" + LATER + "&to=" + LATER), "$[0].overLimitMinutes")).isEqualTo(240);
    }

    @Test
    void anEveningNurseWhoStaysForTheNightHasBothShifts() throws Exception {
        var shifts = hospital("evening");
        var id = added(LATER, shifts.get("night"));
        assertThat(JsonPath.<List<String>>read(read(asha, "/api/v1/me/attendance/extra-shifts"), "$[*].id")).containsExactly(id);
        punch(asha, "IN", LATER.atTime(14, 0), INDIA);
        everyHour(LATER.atTime(14, 10), TUESDAY.atTime(5, 10), INDIA);
        assertThat(statusOf(LATER)).isEqualTo("IN_PROGRESS");
        assertThat(JsonPath.<List<String>>read(read(asha, "/api/v1/me/punches/today"), "$.punches[*].kind")).containsExactly("IN");
        punch(asha, "OUT", TUESDAY.atTime(6, 0), INDIA);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "NONE"); // the night is not over until ten
        everyHour(TUESDAY.atTime(6, 10), TUESDAY.atTime(12, 10), INDIA);
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(longDuty(LATER)).isEqualTo(960);
        // Only the approval makes it count.
        var totals = "/api/v1/attendance/totals?from=" + LATER + "&to=" + LATER;
        assertThat(JsonPath.<Integer>read(read(admin, totals), "$[0].extraOvertimeApprovedMinutes")).isZero();
        assertThat(JsonPath.<Integer>read(read(admin, totals), "$[0].extraShiftsPending")).isEqualTo(1);
        var inbox = read(mgr, "/api/v1/approvals/inbox");
        assertThat(JsonPath.<List<String>>read(inbox, "$.items[*].type")).containsExactly("attendance.extrashift");
        approve(mgr, JsonPath.read(inbox, "$.items[0].id"), "{}").andExpect(status().is2xxSuccessful());
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "APPROVED");
        assertThat(JsonPath.<Integer>read(read(admin, totals), "$[0].extraOvertimeApprovedMinutes")).isEqualTo(480);
        assertThat(JsonPath.<Integer>read(read(admin, totals), "$[0].workedMinutes")).isEqualTo(960);
        // Calculating again changes nothing.
        calculate(LATER, TUESDAY);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "APPROVED");
    }

    @Test
    void anExtraShiftAddedAfterwardsPutsThePunchesRightAndRemovingItTakesItBack() throws Exception {
        var shifts = hospital("evening");
        works("I14:00", "+O06:00");
        own(LATER, "MISSING_PUNCH", 0, 0);
        var id = added(LATER, shifts.get("night"));
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        send(mgr, post(EXTRAS + "/" + id + "/remove"), "{}").andExpect(status().isNoContent());
        own(LATER, "MISSING_PUNCH", 0, 0);
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].id")).isEmpty();
        assertThat(JsonPath.<List<String>>read(day(ashaId, LATER), "$.extraShifts")).isEmpty();
    }

    @Test
    void punchingOutAndInBetweenTheShiftsGivesTheSame() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("night"));
        works("I13:50", "O21:58", "I22:03", "+O06:05");
        own(LATER, "PRESENT", 488, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 482, 482, "PENDING");
        assertThat(longDuty(LATER)).isEqualTo(975);
    }

    @Test
    void aNightFollowedByAnExtraMorningIsSharedOverTwoDays() throws Exception {
        var shifts = hospital("night");
        added(TUESDAY, shifts.get("morning"));
        works("I22:00", "+O14:00", "+I22:00", "++O06:00");
        own(LATER, "PRESENT", 480, 0);
        own(TUESDAY, "PRESENT", 480, 0);
        extraIs(TUESDAY, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(longDuty(LATER)).isEqualTo(960);
        assertThat(longDuty(TUESDAY)).isZero(); // eight hours at home in between
    }

    @Test
    void twentyFourHoursWithTwoExtraShifts() throws Exception {
        var shifts = hospital("morning");
        added(LATER, shifts.get("evening"));
        added(LATER, shifts.get("night"));
        works("I06:00", "+O06:05");
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        extraIs(LATER, 1, "WORKED", "FULL", 485, 485, "PENDING");
        assertThat(longDuty(LATER)).isEqualTo(1445);
        assertThat(statusOf(TUESDAY)).isEqualTo("ABSENT"); // the next morning was not worked
        extra(mgr, LATER, shifts.get("office")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("extra.too-many"));
    }

    @Test
    void aGuardWhoStaysIntoTheNextDaysOwnShiftHasAllThree() throws Exception {
        var shifts = hospital("morning");
        added(LATER, shifts.get("evening"));
        added(LATER, shifts.get("night"));
        works("I06:00", "+O14:00");
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        extraIs(LATER, 1, "WORKED", "FULL", 480, 480, "PENDING");
        own(TUESDAY, "PRESENT", 480, 0);
        assertThat(longDuty(LATER)).isEqualTo(1920);
        assertThat(longDuty(TUESDAY)).isZero();
    }

    @Test
    void theHoursAtHomeBetweenTwoShiftsAreNotWork() throws Exception {
        var shifts = hospital("morning");
        added(LATER, shifts.get("night"));
        works("I06:00", "O14:00", "I22:00", "+O06:00");
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(longDuty(LATER)).isZero();
    }

    @Test
    void anExtraShiftBeforeTheOwnOneAndNormalOvertimeAfterIt() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("morning"));
        works("I06:00", "O23:00");
        own(LATER, "PRESENT", 540, 60);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
    }

    @Test
    void anExtraShiftNobodyCameForChangesNothing() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("morning"));
        added(LATER, shifts.get("night"));
        works("I13:30", "O22:10");
        own(LATER, "PRESENT", 520, 0);
        extraIs(LATER, 0, "NOT_WORKED", "NONE", 0, 0, "NONE");
        extraIs(LATER, 1, "NOT_WORKED", "NONE", 0, 0, "NONE");
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].id")).isEmpty();
    }

    @Test
    void onlyTheExtraShiftWorkedLeavesTheOwnShiftAbsent() throws Exception {
        var shifts = hospital("morning");
        added(LATER, shifts.get("night"));
        works("I22:00", "+O02:30");
        own(LATER, "ABSENT", 0, 0);
        extraIs(LATER, 0, "WORKED", "HALF", 270, 270, "PENDING");
    }

    @Test
    void anExtraShiftWithoutAPunchOutIsAMissingPunchAndHoldsUpTheLock() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("night"));
        works("I14:00", "O22:00", "I22:05");
        assertThat(statusOf(LATER)).isEqualTo("MISSING_PUNCH");
        extraIs(LATER, 0, "MISSING_PUNCH", "NONE", 0, 0, "NONE");
        hrPunch(ashaId, "OUT", TUESDAY, "06:00");
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 475, 475, "PENDING");
    }

    @Test
    void onADayOffTheHoursOfAnExtraShiftDoNotAlsoEarnCompOff() throws Exception {
        var shifts = hospital("morning");
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":1,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", LATER).andExpect(status().is2xxSuccessful());
        added(LATER, shifts.get("night"));
        works("I21:30", "+O06:00");
        own(LATER, "WEEKLY_OFF", 0, 0);
        assertThat(JsonPath.<Boolean>read(day(ashaId, LATER), "$.workedOnOffDay")).isFalse();
        extraIs(LATER, 0, "WORKED", "FULL", 510, 480, "PENDING"); // half an hour early is work, but no overtime
        assertThat(earning()).isEmpty();
    }

    @Test
    void onADayOffWorkBeforeTheExtraShiftIsStillWorkOnADayOff() throws Exception {
        var shifts = hospital("morning");
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":1,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", LATER).andExpect(status().is2xxSuccessful());
        added(LATER, shifts.get("evening"));
        works("I06:00", "O22:00");
        own(LATER, "WEEKLY_OFF", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].type"))
                .containsExactlyInAnyOrder("attendance.dayoff", "attendance.extrashift");
    }

    @Test
    void theCompanyChoosesHowAnExtraShiftCountsAndWhetherTheLimitHolds() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("night"));
        works("I14:00", "+O06:00");
        rules(",\"extraShiftLimited\":true", LocalDate.of(2026, 12, 25));
        extraIs(LATER, 0, "WORKED", "FULL", 480, 240, "PENDING");
        assertThat(JsonPath.<Integer>read(day(ashaId, LATER), "$.extraShifts[0].overLimitMinutes")).isEqualTo(240);
        rules(",\"extraShiftCounts\":\"SECOND_SHIFT\"", LocalDate.of(2026, 12, 25));
        extraIs(LATER, 0, "WORKED", "FULL", 480, 0, "PENDING");
        var inbox = read(mgr, "/api/v1/approvals/inbox");
        assertThat(JsonPath.<List<String>>read(inbox, "$.items[*].id")).hasSize(1);
        approve(mgr, JsonPath.read(inbox, "$.items[0].id"), "{}").andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<Double>read(read(admin, "/api/v1/attendance/totals?from=" + LATER + "&to=" + LATER), "$[0].extraShiftsApproved")).isEqualTo(1.0);
        // From Tuesday it counts as overtime again: Monday keeps its rule.
        rules(",\"extraShiftCounts\":\"OVERTIME\"", TUESDAY);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 0, "APPROVED");
        // Switching off is refused while a later extra shift stands.
        added(TUESDAY, shifts.get("night"));
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/attendance/rules"), "$.version");
        tryRules(",\"extraShifts\":false", TUESDAY, version).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("rules.extra-in-use"));
    }

    @Test
    void theLongDutyWarningFollowsTheCompanysHoursAndCanBeOff() throws Exception {
        hospital("morning");
        works("I06:00", "O10:00", "I10:45", "O19:30"); // 13 and a half hours; the pause is not a rest
        assertThat(longDuty(LATER)).isEqualTo(810);
        rules(",\"longDutyMinutes\":840", LATER);
        assertThat(longDuty(LATER)).isZero();
        rules(",\"longDutyMinutes\":600", LATER);
        assertThat(longDuty(LATER)).isEqualTo(810);
        rules(",\"longDutyMinutes\":0", LATER);
        assertThat(longDuty(LATER)).isZero();
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/attendance/rules"), "$.version");
        tryRules(",\"longDutyMinutes\":60", LATER, version).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("rules.long-duty"));
    }

    @Test
    void remindersKnowAboutExtraShifts() throws Exception {
        var shifts = hospital("morning");
        added(LATER, shifts.get("evening"));
        added(LATER, shifts.get("night"));
        punch(asha, "IN", LATER.atTime(6, 0), INDIA);
        for (var hour = 7; hour < 24 + 14; hour++) { // in for all three, and then for her own shift on Tuesday
            clock.now = LATER.atStartOfDay().plusHours(hour).plusMinutes(35).atZone(INDIA).toInstant();
            asCompany(() -> batch.sendAlerts());
        }
        assertThat(alerts()).isEmpty();
        clock.now = TUESDAY.atTime(15, 5).atZone(INDIA).toInstant();
        asCompany(() -> batch.sendAlerts());
        assertThat(alerts()).containsExactly("attendance.missing-out");
    }

    private List<String> alerts() throws Exception {
        return JsonPath.<List<String>>read(read(asha, "/api/v1/notifications?page=0&size=50"), "$.items[*].type").stream()
                .filter(t -> t.startsWith("attendance.missing")).toList();
    }

    @Test
    void aForgottenPunchOutOfAnExtraNightCanBeAskedForByThePerson() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("night"));
        works("I14:00");
        everyHour(TUESDAY.atTime(11, 10), TUESDAY.atTime(12, 10), INDIA);
        assertThat(statusOf(LATER)).isEqualTo("MISSING_PUNCH");
        var ask = "{\"date\":\"" + LATER + "\",\"type\":\"CORRECTION\",\"reason\":\"Forgot to punch out\",\"add\":[{\"kind\":\"OUT\",\"time\":\"06:00\"}],\"remove\":[]}";
        send(asha, post("/api/v1/me/corrections"), ask).andExpect(status().is2xxSuccessful());
        approve(mgr, JsonPath.read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id"), "{}").andExpect(status().is2xxSuccessful());
        own(LATER, "PRESENT", 480, 0);
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
    }

    @Test
    void anExtraNightAtTheEndOfTheMonthBelongsToItsFirstDay() throws Exception {
        var shifts = hospital("evening");
        var last = LocalDate.of(2026, 12, 31);
        added(last, shifts.get("night"));
        works("+++I14:00", "++++O06:00");
        own(last, "PRESENT", 480, 0);
        extraIs(last, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(JsonPath.<Integer>read(read(admin, "/api/v1/attendance/totals?from=2027-01-01&to=2027-01-31"), "$[0].extraShiftsPending")).isZero();
    }

    @Test
    void newHoursOfTheShiftReachTheExtraShiftToo() throws Exception {
        var shifts = hospital("evening");
        added(LATER, shifts.get("night"));
        works("I14:00", "+O06:00");
        var night = JsonPath.<List<Integer>>read(read(admin, "/api/v1/shifts"), "$[?(@.id=='" + shifts.get("night") + "')].version").get(0);
        send(admin, put("/api/v1/shifts/" + shifts.get("night")), "{\"name\":\"Night\",\"code\":\"Night\",\"flexible\":false,\"startTime\":\"22:00\","
                + "\"endTime\":\"06:00\",\"breakMinutes\":60,\"fullDayMinutes\":420,\"halfDayMinutes\":240,\"lateGraceMinutes\":10,\"earlyGraceMinutes\":10,"
                + "\"appliesFrom\":\"" + LATER + "\",\"version\":" + night + "}").andExpect(status().is2xxSuccessful());
        extraIs(LATER, 0, "WORKED", "FULL", 420, 420, "PENDING");
    }

    @Test
    void extraShiftsAreCheckedAndProtected() throws Exception {
        var shifts = hospital("evening");
        extra(asha, LATER, shifts.get("night")).andExpect(status().isForbidden());
        extra(mgr, LATER, shifts.get("office")).andExpect(jsonPath("$.code").value("extra.overlap"));
        extra(mgr, LATER, shifts.get("evening")).andExpect(jsonPath("$.code").value("extra.overlap"));
        extra(mgr, LocalDate.of(2026, 12, 24), shifts.get("night")).andExpect(jsonPath("$.code").value("extra.date"));
        extra(mgr, LATER, UUID.randomUUID().toString()).andExpect(jsonPath("$.code").value("shift.unknown"));
        var idle = employee("Nobody");
        send(admin, post(EXTRAS), "{\"employeeId\":\"" + idle + "\",\"date\":\"" + LATER + "\",\"shiftId\":\"" + shifts.get("night") + "\"}")
                .andExpect(jsonPath("$.code").value("extra.not-employed"));
        var id = added(LATER, shifts.get("night"));
        extra(admin, LATER, shifts.get("night")).andExpect(jsonPath("$.code").value("extra.twice"));
        send(asha, post(EXTRAS + "/" + id + "/remove"), "{}").andExpect(status().isForbidden());
        send(admin, post(EXTRAS + "/" + id + "/decide"), "{\"approve\":true}").andExpect(jsonPath("$.code").value("extra.not-for-hr"));
        rules(",\"extraShifts\":false", LATER.plusDays(30));
        extra(mgr, LATER.plusDays(31), shifts.get("night")).andExpect(jsonPath("$.code").value("extra.off"));
        // Another company sees and changes nothing of it.
        var home = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var stranger = person(true);
        assertThat(JsonPath.<List<String>>read(read(stranger, EXTRAS), "$.items[*].id")).isEmpty();
        send(stranger, post(EXTRAS + "/" + id + "/remove"), "{}").andExpect(status().isNotFound());
        send(stranger, post(EXTRAS + "/" + id + "/decide"), "{\"approve\":true}").andExpect(status().isNotFound());
        extra(stranger, LATER, shifts.get("night")).andExpect(status().is4xxClientError());
        assertThat(asCompany(() -> extraRows.findAll())).isEmpty();
        company = home;
        assertThat(asCompany(() -> extraRows.findAll())).hasSize(1);
    }

    @Test
    void aLockedMonthRefusesExtraShiftsAndWaitsForTheirApproval() throws Exception {
        var shifts = hospital("evening");
        var id = added(LATER, shifts.get("night"));
        clock.now = LocalDate.of(2027, 1, 20).atTime(12, 0).atZone(INDIA).toInstant();
        for (var p : List.of("IN 2026-12-28 14:00", "OUT 2026-12-29 06:00")) {
            var t = p.split(" ");
            hrPunch(ashaId, t[0], LocalDate.parse(t[1]), t[2]);
        }
        extraIs(LATER, 0, "WORKED", "FULL", 480, 480, "PENDING");
        lock("2026-12-01").andExpect(jsonPath("$.code").value("lock.waiting"));
        approve(mgr, JsonPath.read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id"), "{}").andExpect(status().is2xxSuccessful());
        lock("2026-12-01").andExpect(status().isNoContent());
        send(mgr, post(EXTRAS + "/" + id + "/remove"), "{}").andExpect(jsonPath("$.code").value("month.locked"));
        extra(mgr, TUESDAY, shifts.get("night")).andExpect(jsonPath("$.code").value("month.locked"));
        extra(mgr, LocalDate.of(2027, 1, 1), shifts.get("night")).andExpect(status().isCreated());
    }

    @Test
    void someoneWithoutASignInIsDecidedByHrAndSomeoneWhoNeedNotPunchWorksAsPlanned() throws Exception {
        var shifts = hospital("evening");
        var ravi = employee("Ravi");
        job(ravi, JsonPath.<List<String>>read(read(admin, ORG + "/branches"), "$.items[*].id").get(0), "2026-01-01", "ACTIVE", mgrId);
        punching(admin, ravi, false, LATER).andExpect(status().is2xxSuccessful());
        var body = "{\"employeeId\":\"" + ravi + "\",\"date\":\"" + LATER + "\",\"shiftId\":\"" + shifts.get("night") + "\"}";
        var id = JsonPath.<String>read(send(mgr, post(EXTRAS), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        everyHour(TUESDAY.atTime(11, 10), TUESDAY.atTime(12, 10), INDIA);
        var e = JsonPath.<List<Map<String, Object>>>read(day(ravi, LATER), "$.extraShifts").getFirst();
        assertThat(e).containsEntry("state", "WORKED").containsEntry("workedMinutes", 480).containsEntry("forHr", true);
        send(admin, post(EXTRAS + "/" + id + "/decide"), "{\"approve\":false}").andExpect(jsonPath("$.code").value("punch.reason"));
        send(admin, post(EXTRAS + "/" + id + "/decide"), "{\"approve\":true}").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(day(ravi, LATER), "$.extraShifts[0].approvalStatus")).isEqualTo("APPROVED");
    }

    // ----- two punches at the same moment -----

    @Test
    void twoPunchesAtTheSameMomentAreBothKept() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", null);
        for (var i = 0; i < 6; i++) {
            clock.now = MONDAY.plusDays(i).atTime(9, 0).atZone(INDIA).toInstant();
            try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
                var both = pool.invokeAll(List.<java.util.concurrent.Callable<Integer>>of(
                        () -> tryPunch(asha, "IN").andReturn().getResponse().getStatus(),
                        () -> tryPunch(asha, "IN").andReturn().getResponse().getStatus()));
                assertThat(both.get(0).get()).isEqualTo(201);
                assertThat(both.get(1).get()).isEqualTo(201);
            }
        }
    }

    // ----- helpers -----

    /** The hourly job, at ten past every hour of the branch's clock. */
    private void everyHour(LocalDateTime from, LocalDateTime to, ZoneId zone) {
        for (var at = from; !at.isAfter(to); at = at.plusHours(1)) {
            clock.now = at.atZone(zone).toInstant();
            asCompany(batch::calculateClosedDays);
        }
    }

    private void punch(Person who, String kind, LocalDateTime at, ZoneId zone) throws Exception {
        clock.now = at.atZone(zone).toInstant();
        tryPunch(who, kind).andExpect(status().isCreated());
    }

    private ResultActions tryPunch(Person who, String kind) throws Exception {
        return mvc.perform(post("/api/v1/me/punches").cookie(who.session()).with(csrf())
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) Mobile")
                .contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"" + kind + "\"}"));
    }

    private void hrPunch(String employeeId, String kind, LocalDate date, String time) throws Exception {
        created(PUNCHES, "{\"employeeId\":\"" + employeeId + "\",\"kind\":\"" + kind + "\",\"date\":\"" + date
                + "\",\"time\":\"" + time + "\",\"reason\":\"Phone died\"}");
    }

    private String day(String employeeId, LocalDate day) throws Exception {
        var page = read(admin, "/api/v1/attendance/days?from=" + day + "&to=" + day + "&employeeId=" + employeeId);
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(1);
        return JsonPath.parse((Object) JsonPath.read(page, "$.items[0]")).jsonString();
    }

    private int absent() throws Exception {
        var t = read(admin, "/api/v1/attendance/totals?from=" + MONDAY + "&to=" + MONDAY.plusDays(2));
        return JsonPath.<List<Integer>>read(t, "$[?(@.employeeId=='" + ashaId + "')].absent").get(0);
    }

    private ResultActions lock() throws Exception {
        return lock("2026-11-01");
    }

    private ResultActions lock(String month) throws Exception {
        return send(admin, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entity + "\",\"month\":\"" + month + "\"}");
    }

    private String entity(String name) throws Exception {
        return created(ORG + "/legal-entities", "{\"name\":\"" + name + "\",\"countryCode\":\"IN\",\"currency\":\"INR\","
                + "\"fiscalYearStartMonth\":4,\"registrations\":{\"PAN\":\"AAAAA0000A\",\"TAN\":\"\"}}");
    }

    private String branch(String name, ZoneId zone, String legalEntity) throws Exception {
        return created(ORG + "/branches", "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + legalEntity + "\",\"timeZone\":\""
                + zone + "\",\"weeklyOffs\":[]}");
    }

    /** A shift that is the branch's default. */
    private String shift(String branch, String start, String end, int rest, int full, int half) throws Exception {
        var id = created("/api/v1/shifts", shiftJson(start, end, rest, full, half, null));
        send(admin, put("/api/v1/shifts/branch-defaults/" + branch), "{\"shiftId\":\"" + id + "\"}").andExpect(status().isNoContent());
        return id;
    }

    private static String shiftJson(String start, String end, int rest, int full, int half, Integer version) {
        return "{\"name\":\"Shift\",\"code\":\"S\",\"flexible\":false,\"startTime\":\"" + start + "\",\"endTime\":\"" + end
                + "\",\"breakMinutes\":" + rest + ",\"fullDayMinutes\":" + full + ",\"halfDayMinutes\":" + half
                + ",\"lateGraceMinutes\":10,\"earlyGraceMinutes\":10" + (version == null ? "" : ",\"version\":" + version) + "}";
    }

    private String employee(String first) throws Exception {
        return created("/api/v1/employees", "{\"firstName\":\"" + first + "\",\"lastName\":\"Test\","
                + "\"dateOfBirth\":\"1991-05-05\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}");
    }

    private void job(String employeeId, String branch, String from, String employment, String manager) throws Exception {
        var joined = from.compareTo("2026-01-01") > 0 && !"EXITED".equals(employment) && first(employeeId) ? from : "2026-01-01";
        send(admin, post("/api/v1/employees/" + employeeId + "/job"), "{\"effectiveFrom\":\"" + from + "\",\"dateOfJoining\":\""
                + joined + "\",\"designationId\":\"" + nurse + "\",\"departmentId\":\"" + department + "\",\"locationId\":\""
                + branch + "\",\"employmentTypeId\":\"" + permanent + "\",\"employmentStatus\":\"" + employment + "\""
                + (manager == null ? "" : ",\"reportingManagerId\":\"" + manager + "\"") + "}").andExpect(status().isNoContent());
    }

    private boolean first(String employeeId) {
        return asCompany(() -> employees.findById(UUID.fromString(employeeId)).orElseThrow().getDateOfJoining() == null);
    }

    private void link(String employeeId, Person who) {
        asCompany(() -> {
            var employee = employees.findById(UUID.fromString(employeeId)).orElseThrow();
            employee.setUserId(who.id());
            employee.touch(who.id(), Instant.now());
            return employees.saveAndFlush(employee).getId();
        });
    }

    private String read(Person who, String path) throws Exception {
        return mvc.perform(get(path).cookie(who.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String created(String path, String body) throws Exception {
        return JsonPath.read(send(admin, post(path), body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asCompany(java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), work::get);
    }

    private Person person(boolean companyAdmin) throws Exception {
        var email = "w" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var saved = users.save(user);
        companies.addMember(company, saved.getId(), companyAdmin, null);
        var cookie = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        return new Person(saved.getId(), cookie);
    }
}

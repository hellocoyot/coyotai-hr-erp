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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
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
        return send(admin, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entity + "\",\"month\":\"2026-11-01\"}");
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

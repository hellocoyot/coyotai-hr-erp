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

/** What the tests of working hours share: a company with a manager and a nurse, and a clock that the test sets. */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=working-hours")
@org.springframework.context.annotation.Import(WorkingHoursSupport.Clocks.class)
abstract class WorkingHoursSupport extends IntegrationTest {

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

    static final LocalDate TUESDAY = LATER.plusDays(1);
    static final String EXTRAS = "/api/v1/attendance/extra-work";

    void rules(String more, LocalDate from) throws Exception {
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/attendance/rules"), "$.version");
        tryRules(more, from, version).andExpect(status().is2xxSuccessful());
    }

    ResultActions tryRules(String more, LocalDate from, int version) throws Exception {
        return send(admin, put("/api/v1/attendance/rules"), "{\"overtimeMinMinutes\":30,\"overtimeDailyLimitMinutes\":240,"
                + "\"overtimeNeedsApproval\":true,\"overtimeRateWorking\":1.5,\"missingInAlertMinutes\":30,\"missingOutAlertMinutes\":60,"
                + "\"version\":" + version + ",\"rulesFrom\":\"" + from + "\"" + more + "}");
    }

    /** A hospital with three shifts of 8 hours and no break; Asha has the morning, the evening or the night. */
    Map<String, String> hospital(String own) throws Exception {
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

    String free(String name, String start, String end) throws Exception {
        return created("/api/v1/shifts", "{\"name\":\"" + name + "\",\"code\":\"" + name + "\",\"flexible\":false,\"startTime\":\"" + start
                + "\",\"endTime\":\"" + end + "\",\"breakMinutes\":0,\"fullDayMinutes\":480,\"halfDayMinutes\":240,\"lateGraceMinutes\":10,"
                + "\"earlyGraceMinutes\":10}");
    }

    ResultActions extra(Person who, LocalDate date, String shift) throws Exception {
        return send(who, post(EXTRAS), extraBody(ashaId, date, shift));
    }

    static String extraBody(String employee, LocalDate date, String shift) {
        return "{\"employeeId\":\"" + employee + "\",\"kind\":\"EXTRA_SHIFT\",\"date\":\"" + date + "\",\"shiftId\":\"" + shift
                + "\",\"reason\":\"Too few people\"}";
    }

    static String idOf(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    /** Asked by the manager and accepted by Asha. */
    String added(LocalDate date, String shift) throws Exception {
        return accepted(idOf(extra(mgr, date, shift)));
    }

    String accepted(String id) throws Exception {
        send(asha, post(EXTRAS + "/" + id + "/answer"), "{\"accept\":true}").andExpect(status().isNoContent());
        return id;
    }

    /** Punches as "I14:00" or "O06:00", each "+" one day after Monday; then the morning of the day after the last one. */
    void works(String... punches) throws Exception {
        var last = LATER;
        for (var text : punches) {
            var later = text.lastIndexOf('+') + 1;
            last = LATER.plusDays(later);
            punch(asha, text.charAt(later) == 'I' ? "IN" : "OUT", last.atTime(LocalTime.parse(text.substring(later + 1))), INDIA);
        }
        everyHour(last.plusDays(1).atTime(11, 10), last.plusDays(1).atTime(12, 10), INDIA);
    }

    /** The own shift: status, worked and overtime. */
    void own(LocalDate date, String status, int worked, int overtime) throws Exception {
        var day = day(ashaId, date);
        assertThat(List.of(JsonPath.<String>read(day, "$.status"), JsonPath.<Integer>read(day, "$.workedMinutes"),
                JsonPath.<Integer>read(day, "$.overtimeMinutes"))).as(day).isEqualTo(List.of(status, worked, overtime));
    }

    /** An extra shift of the day: state, part, worked, overtime and approval. */
    void extraIs(LocalDate date, int index, String state, String part, int worked, int overtime, String approval) throws Exception {
        var day = day(ashaId, date);
        var e = "$.extraWork[" + index + "].";
        assertThat(List.of(JsonPath.<String>read(day, e + "state"), JsonPath.<String>read(day, e + "part"), JsonPath.<Integer>read(day, e + "workedMinutes"),
                JsonPath.<Integer>read(day, e + "overtimeMinutes"), JsonPath.<String>read(day, e + "approvalStatus"))).as(day)
                .isEqualTo(List.of(state, part, worked, overtime, approval));
    }

    int longDuty(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.longDutyMinutes");
    }

    ResultActions give(String shift, LocalDate from) throws Exception {
        return send(admin, put("/api/v1/employees/" + ashaId + "/shifts"), "{\"shiftId\":\"" + shift + "\",\"validFrom\":\"" + from + "\"}");
    }

    ResultActions approve(Person who, String request, String body) throws Exception {
        return send(who, post("/api/v1/approvals/" + request + "/approve"), body);
    }

    String statusOf(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.status");
    }

    ResultActions ownOffs(Person who, String employeeId, String pattern, LocalDate from) throws Exception {
        return send(who, put("/api/v1/employees/" + employeeId + "/working-time/weekly-offs"),
                "{\"weeklyOffs\":" + pattern + ",\"validFrom\":\"" + from + "\"}");
    }

    /** The minutes of each day off that earn something. */
    List<Integer> earning() {
        return asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), LocalDate.of(2026, 11, 1), LATER).stream()
                .map(w -> w.workedMinutes()).toList());
    }

    // ----- helpers -----

    /** The hourly job, at ten past every hour of the branch's clock. */
    void everyHour(LocalDateTime from, LocalDateTime to, ZoneId zone) {
        for (var at = from; !at.isAfter(to); at = at.plusHours(1)) {
            clock.now = at.atZone(zone).toInstant();
            asCompany(batch::calculateClosedDays);
        }
    }

    void punch(Person who, String kind, LocalDateTime at, ZoneId zone) throws Exception {
        clock.now = at.atZone(zone).toInstant();
        tryPunch(who, kind).andExpect(status().isCreated());
    }

    ResultActions tryPunch(Person who, String kind) throws Exception {
        return mvc.perform(post("/api/v1/me/punches").cookie(who.session()).with(csrf())
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) Mobile")
                .contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"" + kind + "\"}"));
    }

    void hrPunch(String employeeId, String kind, LocalDate date, String time) throws Exception {
        created(PUNCHES, "{\"employeeId\":\"" + employeeId + "\",\"kind\":\"" + kind + "\",\"date\":\"" + date
                + "\",\"time\":\"" + time + "\",\"reason\":\"Phone died\"}");
    }

    String day(String employeeId, LocalDate day) throws Exception {
        var page = read(admin, "/api/v1/attendance/days?from=" + day + "&to=" + day + "&employeeId=" + employeeId);
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(1);
        return JsonPath.parse((Object) JsonPath.read(page, "$.items[0]")).jsonString();
    }

    int absent() throws Exception {
        var t = read(admin, "/api/v1/attendance/totals?from=" + MONDAY + "&to=" + MONDAY.plusDays(2));
        return JsonPath.<List<Integer>>read(t, "$[?(@.employeeId=='" + ashaId + "')].absent").get(0);
    }

    ResultActions lock() throws Exception {
        return lock("2026-11-01");
    }

    ResultActions lock(String month) throws Exception {
        return send(admin, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entity + "\",\"month\":\"" + month + "\"}");
    }

    String entity(String name) throws Exception {
        return created(ORG + "/legal-entities", "{\"name\":\"" + name + "\",\"countryCode\":\"IN\",\"currency\":\"INR\","
                + "\"fiscalYearStartMonth\":4,\"registrations\":{\"PAN\":\"AAAAA0000A\",\"TAN\":\"\"}}");
    }

    String branch(String name, ZoneId zone, String legalEntity) throws Exception {
        return created(ORG + "/branches", "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + legalEntity + "\",\"timeZone\":\""
                + zone + "\",\"weeklyOffs\":[]}");
    }

    /** A shift that is the branch's default. */
    String shift(String branch, String start, String end, int rest, int full, int half) throws Exception {
        var id = created("/api/v1/shifts", shiftJson(start, end, rest, full, half, null));
        send(admin, put("/api/v1/shifts/branch-defaults/" + branch), "{\"shiftId\":\"" + id + "\"}").andExpect(status().isNoContent());
        return id;
    }

    static String shiftJson(String start, String end, int rest, int full, int half, Integer version) {
        return "{\"name\":\"Shift\",\"code\":\"S\",\"flexible\":false,\"startTime\":\"" + start + "\",\"endTime\":\"" + end
                + "\",\"breakMinutes\":" + rest + ",\"fullDayMinutes\":" + full + ",\"halfDayMinutes\":" + half
                + ",\"lateGraceMinutes\":10,\"earlyGraceMinutes\":10" + (version == null ? "" : ",\"version\":" + version) + "}";
    }

    String employee(String first) throws Exception {
        return created("/api/v1/employees", "{\"firstName\":\"" + first + "\",\"lastName\":\"Test\","
                + "\"dateOfBirth\":\"1991-05-05\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}");
    }

    void job(String employeeId, String branch, String from, String employment, String manager) throws Exception {
        var joined = from.compareTo("2026-01-01") > 0 && !"EXITED".equals(employment) && first(employeeId) ? from : "2026-01-01";
        send(admin, post("/api/v1/employees/" + employeeId + "/job"), "{\"effectiveFrom\":\"" + from + "\",\"dateOfJoining\":\""
                + joined + "\",\"designationId\":\"" + nurse + "\",\"departmentId\":\"" + department + "\",\"locationId\":\""
                + branch + "\",\"employmentTypeId\":\"" + permanent + "\",\"employmentStatus\":\"" + employment + "\""
                + (manager == null ? "" : ",\"reportingManagerId\":\"" + manager + "\"") + "}").andExpect(status().isNoContent());
    }

    boolean first(String employeeId) {
        return asCompany(() -> employees.findById(UUID.fromString(employeeId)).orElseThrow().getDateOfJoining() == null);
    }

    void link(String employeeId, Person who) {
        asCompany(() -> {
            var employee = employees.findById(UUID.fromString(employeeId)).orElseThrow();
            employee.setUserId(who.id());
            employee.touch(who.id(), Instant.now());
            return employees.saveAndFlush(employee).getId();
        });
    }

    String read(Person who, String path) throws Exception {
        return mvc.perform(get(path).cookie(who.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    String created(String path, String body) throws Exception {
        return JsonPath.read(send(admin, post(path), body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
    }

    ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    <T> T asCompany(java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), work::get);
    }

    Person person(boolean companyAdmin) throws Exception {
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

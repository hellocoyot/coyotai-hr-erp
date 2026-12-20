package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.attendance.application.WorkCalendar;
import ai.coyot.hr.attendance.application.WorkCalendar.Kind;
import ai.coyot.hr.attendance.application.WorkCalendar.ShiftSource;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Step 2.1: shifts, shifts per person, a default shift per branch, dated weekly offs, holiday calendars and the one
 * service that answers "what is this day for this person". Known answers use fixed dates (December 2026: the 1st is a
 * Tuesday, so the Saturdays are the 5th, 12th, 19th and 26th, and August 2026 has five Saturdays). Own context.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=timesetup")
class TimeSetupApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String SHIFTS = "/api/v1/shifts";
    static final String CALENDARS = "/api/v1/holiday-calendars";
    static final LocalDate TODAY = LocalDate.now(java.time.ZoneOffset.UTC);

    record Person(UUID id, Cookie session) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    RoleService roleService;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EmployeeRepository employees;
    @Autowired
    WorkCalendar workCalendar;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;      // HR manager: shifts, holidays, assigning
    Person puneHr;   // HR executive limited to the Pune branch: may assign, may not set up
    Person asha;     // an employee in Kochi
    String entityA;
    String kochi;
    String pune;
    String ashaId;
    String raviId;
    String branchB;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrA = person(companyA, false);
        puneHr = person(companyA, false);
        asha = person(companyA, false);
        assign(companyA, adminA, hrA, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        entityA = created(adminA, ORG + "/legal-entities", """
                {"name":"Alpha Pvt","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4,"registrations":{"PAN":"AAAAA0000A","TAN":""}}""");
        // Kochi: every Sunday, the 2nd and 4th Saturday, and the 3rd Wednesday as a half day.
        kochi = created(adminA, ORG + "/branches", branch("Kochi A", entityA, """
                [{"dayOfWeek":7,"weeks":[1,2,3,4,5],"halfDay":false},{"dayOfWeek":6,"weeks":[2,4],"halfDay":false},
                 {"dayOfWeek":3,"weeks":[3],"halfDay":true}]"""));
        pune = created(adminA, ORG + "/branches", branch("Pune A", entityA, "[]"));
        assign(companyA, adminA, puneHr, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(pune)));
        var legalB = created(adminB, ORG + "/legal-entities", """
                {"name":"Beta Pvt","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4,"registrations":{"PAN":"AAAAA0000A","TAN":""}}""");
        branchB = created(adminB, ORG + "/branches", branch("Kochi B", legalB, "[]"));
        var department = created(adminA, ORG + "/departments", "{\"name\":\"Care\"}");
        var nurse = created(adminA, ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        var permanent = JsonPath.<List<String>>read(mvcGet(adminA, ORG + "/lists/employment_types"),
                "$.items[?(@.name=='Permanent')].id").get(0);
        ashaId = employee(hrA, "Asha", "Nair");
        job(hrA, ashaId, kochi, department, nurse, permanent);
        raviId = employee(hrA, "Ravi", "Menon");
        job(hrA, raviId, pune, department, nurse, permanent);
        link(companyA, ashaId, asha);
    }

    // ----- shifts -----

    @Test
    void shiftsKeepTheirRulesAndOnlyHrSetsThemUp() throws Exception {
        var night = created(hrA, SHIFTS, shift("Night", "N", false, "22:00", "06:00", 30, 450, 225, 10, 5));
        var list = mvcGet(hrA, SHIFTS);
        assertThat(JsonPath.<Boolean>read(list, "$[0].crossesMidnight")).isTrue();
        assertThat(JsonPath.<Integer>read(list, "$[0].breakMinutes")).isEqualTo(30);
        // A flexible shift has no fixed start, so no grace time is kept.
        var flexible = created(hrA, SHIFTS, shift("Flexible", "F", true, "07:00", "19:00", 60, 480, 240, 15, 15));
        assertThat(TimeSetupApiTest.<Integer>pick(mvcGet(hrA, SHIFTS), "$", "code", "F", "lateGraceMinutes")).isZero();
        assertThat(TimeSetupApiTest.<Boolean>pick(mvcGet(hrA, SHIFTS), "$", "code", "F", "crossesMidnight")).isFalse();
        // The rules.
        refused(hrA, SHIFTS, shift("Bad hours", "B1", false, "09:00", "18:00", 60, 240, 240, 10, 10), "shift.hours");
        refused(hrA, SHIFTS, shift("Bad half", "B2", false, "09:00", "18:00", 60, 480, 10, 10, 10), "shift.hours");
        refused(hrA, SHIFTS, shift("Same time", "B3", false, "09:00", "09:00", 0, 480, 240, 10, 10), "shift.times");
        refused(hrA, SHIFTS, shift("Long break", "B4", false, "09:00", "10:00", 90, 40, 20, 10, 10), "shift.break-long");
        refused(hrA, SHIFTS, shift("Short window", "B5", true, "09:00", "16:00", 60, 480, 240, 0, 0), "shift.window-short");
        refused(hrA, SHIFTS, shift("Window over midnight", "B6", true, "20:00", "06:00", 0, 480, 240, 0, 0), "shift.flexible-window");
        refused(hrA, SHIFTS, shift("Odd break", "B7", false, "09:00", "18:00", 300, 480, 240, 10, 10), "shift.minutes");
        refused(hrA, SHIFTS, shift("night", "N9", false, "22:00", "06:00", 30, 450, 225, 10, 10), "shift.name-taken");
        refused(hrA, SHIFTS, shift("Another", "n", false, "22:00", "06:00", 30, 450, 225, 10, 10), "shift.name-taken");
        // A stale copy is refused.
        var version = TimeSetupApiTest.<Integer>pick(mvcGet(hrA, SHIFTS), "$", "code", "N", "version");
        send(hrA, put(SHIFTS + "/" + night), shift("Night", "N", false, "22:00", "06:00", 45, 450, 225, 10, 5, version))
                .andExpect(status().isNoContent());
        send(hrA, put(SHIFTS + "/" + night), shift("Night", "N", false, "22:00", "06:00", 45, 450, 225, 10, 5, version))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("record.changed"));
        // Switched off, never deleted; a switched-off shift cannot be given to anyone.
        send(hrA, put(SHIFTS + "/" + flexible + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        assertThat(TimeSetupApiTest.<Boolean>pick(mvcGet(hrA, SHIFTS), "$", "code", "F", "active")).isFalse();
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + flexible + "\",\"validFrom\":\"2026-12-01\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("shift.switched-off"));
        // People without the permission cannot set up or even list; the HR executive may list (to assign) but not change.
        mvc.perform(get(SHIFTS).cookie(asha.session())).andExpect(status().isForbidden());
        send(asha, post(SHIFTS), shift("Mine", "M", false, "09:00", "18:00", 60, 480, 240, 10, 10)).andExpect(status().isForbidden());
        mvc.perform(get(SHIFTS).cookie(puneHr.session())).andExpect(status().isOk());
        send(puneHr, post(SHIFTS), shift("Mine", "M", false, "09:00", "18:00", 60, 480, 240, 10, 10)).andExpect(status().isForbidden());
        // Every change is in the audit log.
        var audited = asCompany(companyA, () -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where entity_type = 'Shift'", Integer.class));
        assertThat(audited).isGreaterThanOrEqualTo(4);
    }

    @Test
    void peopleGetShiftsWithinTheirReachAndTheBranchDefaultFillsTheGaps() throws Exception {
        var general = created(hrA, SHIFTS, shift("General", "G", false, "09:00", "18:00", 60, 480, 240, 10, 10));
        var early = created(hrA, SHIFTS, shift("Early", "E", false, "06:00", "14:00", 30, 420, 210, 10, 10));
        // No shift anywhere yet: none.
        assertThat(JsonPath.<String>read(mvcGet(hrA, API + "/" + ashaId + "/shifts"), "$.source")).isEqualTo("NONE");
        // The branch default is used for people without their own shift.
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + general + "\"}").andExpect(status().isNoContent());
        var asKochi = mvcGet(hrA, API + "/" + ashaId + "/shifts");
        assertThat(JsonPath.<String>read(asKochi, "$.source")).isEqualTo("BRANCH_DEFAULT");
        assertThat(JsonPath.<String>read(asKochi, "$.current.name")).isEqualTo("General");
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, SHIFTS + "/branch-defaults"), "$[*].shiftId")).containsExactly(general);
        // A default cannot be switched off while a branch uses it.
        send(hrA, put(SHIFTS + "/" + general + "/active"), "{\"active\":false}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("shift.is-default"));
        // Giving a person a shift from a date (a past date is fine) and correcting it with the same date.
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + early + "\",\"validFrom\":\"2026-01-01\"}").andExpect(status().isNoContent());
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + early + "\",\"validFrom\":\"2026-01-01\"}").andExpect(status().isNoContent());
        var own = mvcGet(hrA, API + "/" + ashaId + "/shifts");
        assertThat(JsonPath.<List<String>>read(own, "$.history[*].shiftName")).containsExactly("Early");
        assertThat(JsonPath.<String>read(own, "$.source")).isEqualTo("OWN");
        // "Branch default from a date" is a line with no shift.
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"validFrom\":\"2026-12-20\"}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, API + "/" + ashaId + "/shifts"), "$.history[*].validFrom"))
                .containsExactly("2026-01-01", "2026-12-20");
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + early + "\"}").andExpect(status().isBadRequest());
        // The person sees their own shift but not other people's.
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, API + "/" + ashaId + "/shifts"), "$.canAssign")).isFalse();
        mvc.perform(get(API + "/" + raviId + "/shifts").cookie(asha.session())).andExpect(status().isForbidden());
        send(asha, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + early + "\",\"validFrom\":\"2026-12-21\"}")
                .andExpect(status().isForbidden());
        // The HR executive limited to Pune reaches Ravi (Pune) and not Asha (Kochi).
        send(puneHr, put(API + "/" + raviId + "/shifts"), "{\"shiftId\":\"" + early + "\",\"validFrom\":\"2026-12-01\"}").andExpect(status().isNoContent());
        send(puneHr, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + early + "\",\"validFrom\":\"2026-12-22\"}").andExpect(status().isForbidden());
        mvc.perform(get(API + "/" + ashaId + "/shifts").cookie(puneHr.session())).andExpect(status().isForbidden());
        // Many at once: one result for each, the unreachable one reported and the rest done.
        var results = send(puneHr, post(SHIFTS + "/assign"), "{\"employeeIds\":[\"" + raviId + "\",\"" + ashaId + "\",\""
                + UUID.randomUUID() + "\"],\"shiftId\":\"" + general + "\",\"validFrom\":\"2026-12-10\"}")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(results, "$[*].done")).containsExactly(true, false, false);
        assertThat(JsonPath.<List<String>>read(results, "$[*].code")).containsExactly(null, "not-allowed", "not-found");
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, API + "/" + raviId + "/shifts"), "$.history[*].shiftName"))
                .containsExactly("Early", "General");
        send(hrA, post(SHIFTS + "/assign"), "{\"employeeIds\":[],\"validFrom\":\"2026-12-10\"}").andExpect(status().isBadRequest());
    }

    // ----- weekly offs, holidays and the day rules -----

    @Test
    void weeklyOffsAreDatedSoPastDaysKeepTheirPattern() throws Exception {
        var branches = mvcGet(adminA, ORG + "/branches");
        assertThat(TimeSetupApiTest.<List<Object>>pick(branches, "$.items", "id", kochi, "weeklyOffs")).hasSize(3);
        int version = TimeSetupApiTest.<Integer>pick(branches, "$.items", "id", kochi, "version");
        // Same pattern again: nothing new. A new pattern from 14 December: a second version, the first one stays.
        putBranch(kochi, version, "[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false},{\"dayOfWeek\":6,\"weeks\":[2,4],\"halfDay\":false},"
                + "{\"dayOfWeek\":3,\"weeks\":[3],\"halfDay\":true}]", null);
        assertThat(TimeSetupApiTest.<List<Object>>pick(mvcGet(adminA, ORG + "/branches"), "$.items", "id", kochi, "weeklyOffHistory")).hasSize(1);
        version = TimeSetupApiTest.<Integer>pick(mvcGet(adminA, ORG + "/branches"), "$.items", "id", kochi, "version");
        putBranch(kochi, version, "[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", "2026-12-14");
        var changed = mvcGet(adminA, ORG + "/branches");
        List<java.util.Map<String, Object>> history = TimeSetupApiTest.pick(changed, "$.items", "id", kochi, "weeklyOffHistory");
        assertThat(history.stream().map(v -> v.get("from"))).containsExactly("1970-01-01", "2026-12-14");
        assertThat((List<?>) history.get(0).get("weeklyOffs")).hasSize(3);
        assertThat((List<?>) history.get(1).get("weeklyOffs")).hasSize(1);
        // The day rules read the pattern that was in force: the 12th is still the 2nd Saturday off, the 26th is not.
        assertThat(kind(ashaId, "2026-12-12")).isEqualTo(Kind.WEEKLY_OFF);
        assertThat(kind(ashaId, "2026-12-26")).isEqualTo(Kind.WORKING);
        assertThat(kind(ashaId, "2026-12-27")).isEqualTo(Kind.WEEKLY_OFF);   // Sundays stay
        // A version with no weekly offs at all can be saved too.
        version = TimeSetupApiTest.<Integer>pick(mvcGet(adminA, ORG + "/branches"), "$.items", "id", kochi, "version");
        putBranch(kochi, version, "[]", "2027-01-01");
        assertThat(kind(ashaId, "2026-12-27")).isEqualTo(Kind.WEEKLY_OFF);
        assertThat(kind(ashaId, "2027-01-03")).isEqualTo(Kind.WORKING);
    }

    @Test
    void theDayRulesGiveKnownAnswers() throws Exception {
        // 2nd and 4th Saturday: December has four Saturdays, August has five (the 5th is a working day).
        assertThat(kind(ashaId, "2026-12-05")).isEqualTo(Kind.WORKING);
        assertThat(kind(ashaId, "2026-12-12")).isEqualTo(Kind.WEEKLY_OFF);
        assertThat(kind(ashaId, "2026-12-19")).isEqualTo(Kind.WORKING);
        assertThat(kind(ashaId, "2026-12-26")).isEqualTo(Kind.WEEKLY_OFF);
        assertThat(kind(ashaId, "2026-08-22")).isEqualTo(Kind.WEEKLY_OFF);   // 4th Saturday of August
        assertThat(kind(ashaId, "2026-08-29")).isEqualTo(Kind.WORKING);      // the 5th Saturday
        assertThat(kind(ashaId, "2026-12-20")).isEqualTo(Kind.WEEKLY_OFF);   // Sunday
        assertThat(kind(ashaId, "2026-12-21")).isEqualTo(Kind.WORKING);
        // The 3rd Wednesday is a half-day weekly off: a working day whose half is off.
        var wednesday = day(ashaId, "2026-12-16");
        assertThat(wednesday.kind()).isEqualTo(Kind.WORKING);
        assertThat(wednesday.halfDayOff()).isTrue();
        assertThat(day(ashaId, "2026-12-09").halfDayOff()).isFalse();
        // Holidays: public, optional, on a weekly off, and on a half-day off.
        var calendar = created(hrA, CALENDARS, "{\"name\":\"Kochi 2026\",\"year\":2026,\"country\":\"IN\",\"optionalLimit\":2}");
        holiday(calendar, "2026-12-25", "Christmas", false);
        holiday(calendar, "2026-12-24", "Christmas Eve", true);
        holiday(calendar, "2026-12-12", "Founders day", false);
        holiday(calendar, "2026-12-16", "Care day", false);
        send(hrA, put(CALENDARS + "/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        var christmas = day(ashaId, "2026-12-25");
        assertThat(christmas.kind()).isEqualTo(Kind.HOLIDAY);
        assertThat(christmas.holidayName()).isEqualTo("Christmas");
        var eve = day(ashaId, "2026-12-24");
        assertThat(eve.kind()).isEqualTo(Kind.WORKING);                       // optional: nothing changes until picked
        assertThat(eve.optionalHolidayName()).isEqualTo("Christmas Eve");
        assertThat(eve.holidayName()).isNull();
        var founders = day(ashaId, "2026-12-12");                             // a holiday on a weekly off counts once
        assertThat(founders.kind()).isEqualTo(Kind.WEEKLY_OFF);
        assertThat(founders.holidayName()).isEqualTo("Founders day");
        var care = day(ashaId, "2026-12-16");                                 // a public holiday beats a half-day off
        assertThat(care.kind()).isEqualTo(Kind.HOLIDAY);
        assertThat(care.halfDayOff()).isFalse();
        // The calendar is for 2026 only: the same date next year has no holiday.
        assertThat(kind(ashaId, "2027-12-24")).isEqualTo(Kind.WORKING);
        assertThat(day(ashaId, "2027-12-25").holidayName()).isNull();
        // Ravi works in Pune, which follows no calendar and has no weekly offs.
        assertThat(kind(raviId, "2026-12-25")).isEqualTo(Kind.WORKING);
        assertThat(kind(raviId, "2026-12-20")).isEqualTo(Kind.WORKING);
        // Shifts by date: own shift from the 15th, the branch default from the 20th, none before any.
        var general = created(hrA, SHIFTS, shift("General", "G", false, "09:00", "18:00", 60, 480, 240, 10, 10));
        var night = created(hrA, SHIFTS, shift("Night", "N", false, "22:00", "06:00", 30, 450, 225, 10, 5));
        var morning = created(hrA, SHIFTS, shift("Morning", "M", false, "06:00", "14:00", 30, 450, 225, 10, 5));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + general + "\"}").andExpect(status().isNoContent());
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + night + "\",\"validFrom\":\"2026-12-01\"}").andExpect(status().isNoContent());
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + morning + "\",\"validFrom\":\"2026-12-15\"}").andExpect(status().isNoContent());
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"validFrom\":\"2026-12-20\"}").andExpect(status().isNoContent());
        assertThat(day(ashaId, "2026-11-30").shiftSource()).isEqualTo(ShiftSource.BRANCH_DEFAULT);
        assertThat(day(ashaId, "2026-12-14").shift().name()).isEqualTo("Night");
        assertThat(day(ashaId, "2026-12-14").shift().crossesMidnight()).isTrue();
        assertThat(day(ashaId, "2026-12-14").shift().earlyGraceMinutes()).isEqualTo(5);
        assertThat(day(ashaId, "2026-12-15").shift().name()).isEqualTo("Morning");
        assertThat(day(ashaId, "2026-12-19").shiftSource()).isEqualTo(ShiftSource.OWN);
        assertThat(day(ashaId, "2026-12-20").shift().name()).isEqualTo("General");
        assertThat(day(ashaId, "2026-12-20").shiftSource()).isEqualTo(ShiftSource.BRANCH_DEFAULT);
        assertThat(day(raviId, "2026-12-20").shift()).isNull();               // Pune has no default shift
        assertThat(day(raviId, "2026-12-20").shiftSource()).isEqualTo(ShiftSource.NONE);
        // A person with no job has no branch: an ordinary day, no shift.
        var jobless = employee(hrA, "Jo", "Less");
        assertThat(kind(jobless, "2026-12-20")).isEqualTo(Kind.WORKING);
        assertThat(day(jobless, "2026-12-20").locationId()).isNull();
    }

    @Test
    void holidayCalendarsHaveHolidaysBranchesCopiesAndASampleList() throws Exception {
        var calendar = created(hrA, CALENDARS, "{\"name\":\"Kochi 2026\",\"year\":2026,\"country\":\"in\",\"optionalLimit\":2}");
        assertThat(JsonPath.<String>read(mvcGet(hrA, CALENDARS), "$[0].country")).isEqualTo("IN");
        refusedBody(post(CALENDARS), "{\"name\":\"Kochi 2026\",\"year\":2026,\"optionalLimit\":2}", "calendar.name-taken");
        refusedBody(post(CALENDARS), "{\"name\":\"X\",\"year\":1999,\"optionalLimit\":2}", "calendar.year");
        refusedBody(post(CALENDARS), "{\"name\":\"X\",\"year\":2026,\"optionalLimit\":31}", "calendar.optional-limit");
        refusedBody(post(CALENDARS), "{\"name\":\"\",\"year\":2026,\"optionalLimit\":2}", "calendar.name");
        // Holidays: the date must be in the calendar's year and used once.
        var christmas = holiday(calendar, "2026-12-25", "Christmas", false);
        refusedBody(post(CALENDARS + "/" + calendar + "/holidays"), "{\"date\":\"2027-01-01\",\"name\":\"Next year\",\"optional\":false}", "holiday.year");
        refusedBody(post(CALENDARS + "/" + calendar + "/holidays"), "{\"date\":\"2026-12-25\",\"name\":\"Twice\",\"optional\":false}", "holiday.date-taken");
        refusedBody(post(CALENDARS + "/" + calendar + "/holidays"), "{\"date\":\"2026-12-26\",\"name\":\"\",\"optional\":false}", "holiday.name");
        var eve = holiday(calendar, "2026-12-24", "Christmas Eve", true);
        send(hrA, delete(CALENDARS + "/" + calendar + "/holidays/" + eve), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, CALENDARS + "/" + calendar + "/holidays"), "$[*].name")).containsExactly("Christmas");
        assertThat(holiday(calendar, "2026-12-24", "Christmas Eve", true)).isEqualTo(eve);   // taken out earlier, brought back
        // A holiday can be renamed and moved (a new date takes the old one out).
        int version = TimeSetupApiTest.<Integer>pick(mvcGet(hrA, CALENDARS + "/" + calendar + "/holidays"), "$", "id", christmas, "version");
        send(hrA, put(CALENDARS + "/" + calendar + "/holidays/" + christmas),
                "{\"date\":\"2026-12-25\",\"name\":\"Christmas Day\",\"optional\":false,\"version\":" + version + "}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, CALENDARS + "/" + calendar + "/holidays"), "$[*].name")).containsExactly("Christmas Eve", "Christmas Day");
        // The year of a calendar is fixed.
        var listed = mvcGet(hrA, CALENDARS);
        int calendarVersion = TimeSetupApiTest.<Integer>pick(listed, "$", "id", calendar, "version");
        send(hrA, put(CALENDARS + "/" + calendar), "{\"name\":\"Kochi 2026\",\"year\":2027,\"optionalLimit\":2,\"version\":" + calendarVersion + "}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("calendar.year-fixed"));
        // Branches follow a calendar; a branch has one calendar a year, so a second one takes it over.
        send(hrA, put(CALENDARS + "/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\",\"" + pune + "\"]}").andExpect(status().isNoContent());
        assertThat(TimeSetupApiTest.<List<String>>pick(mvcGet(hrA, CALENDARS), "$", "id", calendar, "branchIds")).containsExactlyInAnyOrder(kochi, pune);
        var other = created(hrA, CALENDARS, "{\"name\":\"Alternative 2026\",\"year\":2026,\"optionalLimit\":0}");
        send(hrA, put(CALENDARS + "/" + other + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        assertThat(TimeSetupApiTest.<List<String>>pick(mvcGet(hrA, CALENDARS), "$", "id", calendar, "branchIds")).containsExactly(pune);
        refusedBody(put(CALENDARS + "/" + other + "/active"), "{\"active\":false}", "calendar.in-use");
        refusedBody(put(CALENDARS + "/" + other + "/branches"), "{\"branchIds\":[\"" + branchB + "\"]}", "calendar.branch");
        // Copy to next year: the same dates a year on; 29 February has no date in a common year.
        var copy = send(hrA, post(CALENDARS + "/" + calendar + "/copy"), "").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var copyId = JsonPath.<String>read(copy, "$.id");
        assertThat(JsonPath.<Integer>read(copy, "$.skipped")).isZero();
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, CALENDARS + "/" + copyId + "/holidays"), "$[*].date")).containsExactly("2027-12-24", "2027-12-25");
        assertThat(TimeSetupApiTest.<Integer>pick(mvcGet(hrA, CALENDARS), "$", "id", copyId, "year")).isEqualTo(2027);
        refusedBody(post(CALENDARS + "/" + calendar + "/copy"), "", "calendar.name-taken");
        var leap = created(hrA, CALENDARS, "{\"name\":\"Leap\",\"year\":2028,\"optionalLimit\":0}");
        holiday(leap, "2028-02-29", "Leap day", false);
        holiday(leap, "2028-03-01", "Day after", false);
        var leapCopy = send(hrA, post(CALENDARS + "/" + leap + "/copy"), "").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Integer>read(leapCopy, "$.skipped")).isEqualTo(1);
        // The sample list is marked SAMPLE until HR confirms it.
        var sample = created(hrA, CALENDARS + "/sample", "{\"year\":2026}");
        var sampleView = mvcGet(hrA, CALENDARS);
        assertThat(TimeSetupApiTest.<Boolean>pick(sampleView, "$", "id", sample, "sample")).isTrue();
        assertThat(TimeSetupApiTest.<Integer>pick(sampleView, "$", "id", sample, "holidayCount")).isEqualTo(4);
        refusedBody(post(CALENDARS + "/sample"), "{\"year\":2026}", "calendar.name-taken");
        send(hrA, post(CALENDARS + "/" + sample + "/confirm"), "").andExpect(status().isNoContent());
        assertThat(TimeSetupApiTest.<Boolean>pick(mvcGet(hrA, CALENDARS), "$", "id", sample, "sample")).isFalse();
        // Only HR with the setup permission.
        mvc.perform(get(CALENDARS).cookie(asha.session())).andExpect(status().isForbidden());
        mvc.perform(get(CALENDARS).cookie(puneHr.session())).andExpect(status().isForbidden());
    }

    @Test
    void anEmployeeSeesTheirOwnShiftWeeklyOffsAndHolidays() throws Exception {
        var general = created(hrA, SHIFTS, shift("General", "G", false, "09:00", "18:00", 60, 480, 240, 10, 10));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + general + "\"}").andExpect(status().isNoContent());
        var calendar = created(hrA, CALENDARS, "{\"name\":\"Kochi 2026\",\"year\":2026,\"optionalLimit\":2}");
        holiday(calendar, "2026-12-25", "Christmas", false);
        holiday(calendar, "2026-12-27", "Sunday festival", false);   // a Sunday: Kochi's weekly off
        holiday(calendar, "2026-12-24", "Christmas Eve", true);
        send(hrA, put(CALENDARS + "/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        var mine = mvcGet(asha, "/api/v1/me/time?year=2026");
        assertThat(JsonPath.<String>read(mine, "$.shift.name")).isEqualTo("General");
        assertThat(JsonPath.<String>read(mine, "$.shiftSource")).isEqualTo("BRANCH_DEFAULT");
        assertThat(JsonPath.<String>read(mine, "$.branchName")).isEqualTo("Kochi A");
        assertThat(JsonPath.<String>read(mine, "$.calendarName")).isEqualTo("Kochi 2026");
        assertThat(JsonPath.<Integer>read(mine, "$.optionalLimit")).isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(mine, "$.holidays[*].date")).containsExactly("2026-12-24", "2026-12-25", "2026-12-27");
        assertThat(JsonPath.<List<Boolean>>read(mine, "$.holidays[*].onWeeklyOff")).containsExactly(false, false, true);
        assertThat(JsonPath.<List<Boolean>>read(mine, "$.holidays[*].optional")).containsExactly(true, false, false);
        assertThat(JsonPath.<Integer>read(mine, "$.weeklyOffs.length()")).isEqualTo(3);
        // A year with no calendar for the branch has no holidays. A person with no employee record has no page.
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, "/api/v1/me/time?year=2027"), "$.holidays")).isEmpty();
        mvc.perform(get("/api/v1/me/time").cookie(hrA.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/time?year=1900").cookie(asha.session())).andExpect(status().isBadRequest());
    }

    // ----- another company -----

    @Test
    void anotherCompanyCannotReadChangeOrDeleteAnything() throws Exception {
        var shiftA = created(hrA, SHIFTS, shift("General", "G", false, "09:00", "18:00", 60, 480, 240, 10, 10));
        var calendarA = created(hrA, CALENDARS, "{\"name\":\"Kochi 2026\",\"year\":2026,\"optionalLimit\":2}");
        var holidayA = holiday(calendarA, "2026-12-25", "Christmas", false);
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + shiftA + "\",\"validFrom\":\"2026-12-01\"}").andExpect(status().isNoContent());
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + shiftA + "\"}").andExpect(status().isNoContent());
        send(hrA, put(CALENDARS + "/" + calendarA + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        // Through the API, company B's admin sees nothing of A and cannot reach it.
        assertThat(JsonPath.<List<Object>>read(mvcGet(adminB, SHIFTS), "$")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(mvcGet(adminB, CALENDARS), "$")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(mvcGet(adminB, SHIFTS + "/branch-defaults"), "$")).isEmpty();
        mvc.perform(get(CALENDARS + "/" + calendarA + "/holidays").cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, put(SHIFTS + "/" + shiftA + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        send(adminB, put(SHIFTS + "/" + shiftA), shift("Hacked", "H", false, "09:00", "18:00", 60, 480, 240, 10, 10, 0)).andExpect(status().isNotFound());
        send(adminB, put(CALENDARS + "/" + calendarA + "/branches"), "{\"branchIds\":[]}").andExpect(status().isNotFound());
        send(adminB, delete(CALENDARS + "/" + calendarA + "/holidays/" + holidayA), "").andExpect(status().isNotFound());
        send(adminB, put(CALENDARS + "/" + calendarA + "/holidays/" + holidayA), "{\"date\":\"2026-12-25\",\"name\":\"X\",\"optional\":false,\"version\":0}").andExpect(status().isNotFound());
        mvc.perform(get(API + "/" + ashaId + "/shifts").cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, put(API + "/" + ashaId + "/shifts"), "{\"shiftId\":\"" + shiftA + "\",\"validFrom\":\"2026-12-02\"}").andExpect(status().isNotFound());
        send(adminB, put(SHIFTS + "/branch-defaults/" + branchB), "{\"shiftId\":\"" + shiftA + "\"}").andExpect(status().isBadRequest());
        send(adminB, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":null}").andExpect(status().isNotFound());
        // Straight at the database as company B: the rows are invisible and cannot be changed or removed.
        for (var table : List.of("shifts", "employee_shifts", "location_default_shifts", "holiday_calendars", "holidays",
                "location_holiday_calendars")) {
            var counts = asCompany(companyB, () -> {
                var jdbc = new JdbcTemplate(dataSource);
                return List.of(jdbc.queryForObject("select count(*) from " + table, Integer.class),
                        jdbc.update("update " + table + " set updated_by = null"),
                        jdbc.update("delete from " + table));
            });
            assertThat(counts).as(table).containsExactly(0, 0, 0);
            var still = asCompany(companyA, () -> new JdbcTemplate(dataSource).queryForObject("select count(*) from " + table, Integer.class));
            assertThat(still).as(table + " of company A").isGreaterThan(0);
        }
        // Company B's own weekly offs and time are its own.
        assertThat(JsonPath.<List<Object>>read(mvcGet(adminB, ORG + "/branches"), "$.items[0].weeklyOffHistory")).isEmpty();
    }

    // ----- helpers -----

    /** The {@code field} of the element of the list at {@code list} whose {@code key} is {@code value}. */
    @SuppressWarnings("unchecked")
    private static <T> T pick(String json, String list, String key, String value, String field) {
        List<Object> found = JsonPath.read(json, list + "[?(@." + key + "=='" + value + "')]");
        return (T) ((java.util.Map<String, Object>) found.get(0)).get(field);
    }

    private WorkCalendar.WorkDay day(String employeeId, String date) {
        return asCompany(companyA, () -> workCalendar.day(UUID.fromString(employeeId), LocalDate.parse(date)));
    }

    private Kind kind(String employeeId, String date) {
        return day(employeeId, date).kind();
    }

    private String holiday(String calendar, String date, String name, boolean optional) throws Exception {
        return created(hrA, CALENDARS + "/" + calendar + "/holidays",
                "{\"date\":\"" + date + "\",\"name\":\"" + name + "\",\"optional\":" + optional + "}");
    }

    private static String shift(String name, String code, boolean flexible, String start, String end, int breakMinutes,
            int full, int half, int late, int early) {
        return shift(name, code, flexible, start, end, breakMinutes, full, half, late, early, null);
    }

    private static String shift(String name, String code, boolean flexible, String start, String end, int breakMinutes,
            int full, int half, int late, int early, Integer version) {
        return "{\"name\":\"" + name + "\",\"code\":\"" + code + "\",\"flexible\":" + flexible + ",\"startTime\":\"" + start
                + "\",\"endTime\":\"" + end + "\",\"breakMinutes\":" + breakMinutes + ",\"fullDayMinutes\":" + full
                + ",\"halfDayMinutes\":" + half + ",\"lateGraceMinutes\":" + late + ",\"earlyGraceMinutes\":" + early
                + (version == null ? "" : ",\"version\":" + version) + "}";
    }

    private void refused(Person who, String path, String body, String code) throws Exception {
        send(who, post(path), body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    private void refusedBody(MockHttpServletRequestBuilder request, String body, String code) throws Exception {
        send(hrA, request, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    private void putBranch(String id, int version, String offs, String from) throws Exception {
        send(adminA, put(ORG + "/branches/" + id), "{\"name\":\"Kochi A\",\"legalEntityId\":\"" + entityA
                + "\",\"timeZone\":\"Asia/Kolkata\",\"weeklyOffs\":" + offs + (from == null ? "" : ",\"weeklyOffsFrom\":\"" + from + "\"")
                + ",\"version\":" + version + "}").andExpect(status().isOk());
    }

    private static String branch(String name, String legalEntityId, String offs) {
        return "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + legalEntityId + "\",\"timeZone\":\"Asia/Kolkata\",\"weeklyOffs\":" + offs + "}";
    }

    private String employee(Person who, String first, String last) throws Exception {
        return created(who, API, "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last
                + "\",\"dateOfBirth\":\"1991-05-05\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}");
    }

    private void job(Person who, String employeeId, String branchId, String department, String designation, String type)
            throws Exception {
        send(who, post(API + "/" + employeeId + "/job"), "{\"effectiveFrom\":\"2026-01-01\",\"dateOfJoining\":\"2026-01-01\""
                + ",\"designationId\":\"" + designation + "\",\"departmentId\":\"" + department + "\",\"locationId\":\"" + branchId
                + "\",\"employmentTypeId\":\"" + type + "\",\"employmentStatus\":\"ACTIVE\"}").andExpect(status().isNoContent());
    }

    private void link(UUID company, String employeeId, Person who) {
        asCompany(company, () -> {
            var employee = employees.findById(UUID.fromString(employeeId)).orElseThrow();
            employee.setUserId(who.id());
            employee.touch(who.id(), Instant.now());
            employees.saveAndFlush(employee);
            return null;
        });
    }

    private String mvcGet(Person who, String path) throws Exception {
        return mvc.perform(get(path).cookie(who.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String created(Person who, String path, String body) throws Exception {
        return JsonPath.read(send(who, post(path), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asCompany(UUID company, java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), () -> transaction.execute(tx -> work.get()));
    }

    private void assign(UUID company, Person by, Person who, BuiltinRole role, ScopeType scope, List<UUID> ids) {
        TenantContext.runAs(new TenantContext.Scope(by.id(), company, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(), List.of(
                    new RoleService.Assignment(role, null, scope, ids)));
            return null;
        });
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "j" + UUID.randomUUID() + "@example.test";
        var user = User.invited(email, "Test Person", false, Instant.now());
        user.setPassword(encoder.encode(PASSWORD), Instant.now());
        var saved = users.save(user);
        companies.addMember(company, saved.getId(), admin, null);
        var cookie = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        return new Person(saved.getId(), cookie);
    }
}

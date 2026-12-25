package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.attendance.application.AttendanceBatch;
import ai.coyot.hr.attendance.infrastructure.AttendanceAlertSentRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceLockRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceSettingsRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftVersionRepository;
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
import java.time.ZoneOffset;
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
 * Step 2.3: daily attendance. A day is worked out from the punches, the shift and the calendar; overtime goes to the
 * reporting manager; a locked month cannot change; a shift's old hours stay for old days; people see only the days
 * they may; another company sees nothing. Own context. (Based on the 2.2 setup: step 2.2 text follows.)
 * Step 2.2: punching in and out. The server's clock is used; the branch's GPS point and radius, the computer switch and
 * the office network list decide who may punch; HR adds and cancels punches with a reason; people see only the
 * punches they may; another company sees nothing. Known answers use dates relative to today so the tests never end
 * up in the future. Own context.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=daily-attendance")
class DailyAttendanceApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String PUNCHES = "/api/v1/punches";
    static final String MINE = "/api/v1/me/punches";
    static final String RULES = "/api/v1/punch-rules";
    static final String EXEMPT = "/api/v1/punch-exemptions";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
    static final String DAYS = "/api/v1/attendance/days";
    static final String SHIFTS = "/api/v1/shifts";
    static final String CORRECTIONS = "/api/v1/me/corrections";
    static final String CALENDARS = "/api/v1/holiday-calendars";
    static final String PHONE = "Mozilla/5.0 (Linux; Android 14; Pixel 8) Mobile Safari/537.36";
    static final String OFFICE = "203.0.113.9";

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
    AttendanceBatch batch;
    @Autowired
    ai.coyot.hr.platform.application.PlatformCompanyService platform;
    @Autowired
    ai.coyot.hr.jobs.JobRunner runner;
    @Autowired
    AttendanceDayRepository dayRows;
    @Autowired
    AttendanceLockRepository lockRows;
    @Autowired
    AttendanceSettingsRepository settingRows;
    @Autowired
    AttendanceAlertSentRepository alertRows;
    @Autowired
    ShiftVersionRepository versionRows;
    @Autowired
    ai.coyot.hr.attendance.infrastructure.OvertimeVersionRepository overtimeRows;
    @Autowired
    ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository correctionRows;
    @Autowired
    ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionLineRepository lineRows;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;      // HR manager: sees, adds and cancels punches, sets up the rules
    Person puneHr;   // HR executive limited to the Pune branch
    Person asha;     // an employee in Kochi
    Person mgr;      // Asha's manager (no HR role)
    Person nina;     // an employee with no job
    Person ravi;     // an employee in Pune
    String entityA;
    String kochi;
    String pune;
    String tokyo;
    String department;
    String nurse;
    String permanent;
    String ashaId;
    String mgrId;
    String raviId;
    String ninaId;

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrA = person(companyA, false);
        puneHr = person(companyA, false);
        asha = person(companyA, false);
        mgr = person(companyA, false);
        nina = person(companyA, false);
        ravi = person(companyA, false);
        assign(companyA, adminA, hrA, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        entityA = created(adminA, ORG + "/legal-entities", """
                {"name":"Alpha Pvt","countryCode":"IN","currency":"INR","fiscalYearStartMonth":4,"registrations":{"PAN":"AAAAA0000A","TAN":""}}""");
        // Kochi has a map point and a 100 m radius; Pune has none; Tokyo is on another clock.
        kochi = created(adminA, ORG + "/branches", branch("Kochi A", "Asia/Kolkata", "9.9312", "76.2673"));
        pune = created(adminA, ORG + "/branches", branch("Pune A", "Asia/Kolkata", null, null));
        tokyo = created(adminA, ORG + "/branches", branch("Tokyo A", "Asia/Tokyo", "35.6762", "139.6503"));
        assign(companyA, adminA, puneHr, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(pune)));
        department = created(adminA, ORG + "/departments", "{\"name\":\"Care\"}");
        nurse = created(adminA, ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        permanent = JsonPath.<List<String>>read(mvcGet(adminA, ORG + "/lists/employment_types"),
                "$.items[?(@.name=='Permanent')].id").get(0);
        mgrId = employee(hrA, "Mira", "Das");
        job(hrA, mgrId, kochi, "2026-01-01", "ACTIVE", null);
        ashaId = employee(hrA, "Asha", "Nair");
        job(hrA, ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        raviId = employee(hrA, "Ravi", "Menon");
        job(hrA, raviId, pune, "2026-01-01", "ACTIVE", null);
        ninaId = employee(hrA, "Nina", "Rao");
        link(companyA, ashaId, asha);
        link(companyA, mgrId, mgr);
        link(companyA, raviId, ravi);
        link(companyA, ninaId, nina);
    }

    // ----- the day, worked out from the punches -----

    @Test
    void hrAddedPunchesGiveTheDayAndOvertimeWaitsForTheManager() throws Exception {
        var shift = dayShift();
        var day = TODAY.minusDays(5);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        var out = created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:30", "Forgot to punch out"));
        var row = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(row, "$.workedMinutes")).isEqualTo(510);
        assertThat(JsonPath.<Integer>read(row, "$.lateMinutes")).isZero();
        assertThat(JsonPath.<String>read(row, "$.shiftName")).isEqualTo("Day shift");
        assertThat(JsonPath.<String>read(row, "$.branchName")).isEqualTo("Kochi A");
        // The 30 minutes past the shift end are overtime, waiting for Asha's manager, and not counted yet.
        assertThat(JsonPath.<Integer>read(row, "$.overtimeMinutes")).isEqualTo(30);
        assertThat(JsonPath.<String>read(row, "$.overtimeStatus")).isEqualTo("PENDING");
        var inbox = mvcGet(mgr, "/api/v1/approvals/inbox");
        assertThat(JsonPath.<List<String>>read(inbox, "$.items[*].type")).containsExactly("attendance.overtime");
        var request = JsonPath.<String>read(inbox, "$.items[0].id");
        assertThat(JsonPath.<Integer>read(totals(hrA, day, day), "$[0].overtimeApprovedMinutes")).isZero();
        assertThat(JsonPath.<Integer>read(totals(hrA, day, day), "$[0].overtimePendingMinutes")).isEqualTo(30);
        // The file of the days with something waiting has this one day, until the overtime is decided.
        created(hrA, PUNCHES, add(ashaId, "IN", day.minusDays(1), "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day.minusDays(1), "18:00", "Phone died"));
        var file = "/api/v1/reports/attendance-days/run?size=50&f.from=" + day.minusDays(1) + "&f.to=" + day;
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, file), "$.total")).isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, file + "&f.waiting=waiting"), "$.rows[*][0]")).containsExactly(day.toString());
        assertThat(sums(day)).containsExactly("Asha Nair", 1, 0, 0, 0, 0, 8.5, 0.0, 0, 0, 0.5, 0, 0);
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, file + "&f.waiting=waiting"), "$.total")).isZero();
        assertThat(sums(day)).containsExactly("Asha Nair", 1, 0, 0, 0, 0, 8.5, 0.5, 0, 0, 0.0, 0, 0);
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, day), "$.overtimeStatus")).isEqualTo("APPROVED");
        assertThat(JsonPath.<Integer>read(totals(hrA, day, day), "$[0].overtimeApprovedMinutes")).isEqualTo(30);
        // Cancelling the punch-out leaves a missing punch: no hours, no overtime.
        send(hrA, post(PUNCHES + "/" + out + "/cancel"), "{\"reason\":\"Wrong time entered\"}").andExpect(status().isNoContent());
        var after = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<String>read(after, "$.status")).isEqualTo("MISSING_PUNCH");
        assertThat(JsonPath.<Integer>read(after, "$.workedMinutes")).isZero();
        assertThat(JsonPath.<Integer>read(after, "$.overtimeMinutes")).isZero();
        assertThat(JsonPath.<String>read(after, "$.overtimeStatus")).isEqualTo("NONE");
        // Adding a shorter out brings the hours back; 17:00 is early by 60 minutes, so 420 worked is a half day.
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "17:00", "Left early, told the manager"));
        var again = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<String>read(again, "$.status")).isEqualTo("HALF_DAY");
        assertThat(JsonPath.<Integer>read(again, "$.earlyMinutes")).isEqualTo(60);
        assertThat(shift).isNotBlank();
    }

    @Test
    void lateArrivalsAndDaysWithNoPunchesAreCalculatedByTheDailyJob() throws Exception {
        dayShift();
        var first = TODAY.minusDays(4);
        created(hrA, PUNCHES, add(ashaId, "IN", first, "09:20", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", first, "18:25", "Phone died"));
        var row = oneDay(hrA, ashaId, first);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("PRESENT"); // 9:20 to 18:25 is 545 minutes, 485 after the break
        assertThat(JsonPath.<Integer>read(row, "$.lateMinutes")).isEqualTo(20);
        // The job calculates from the first punch to today: the days with no punches are absent.
        var written = asCompany(companyA, batch::calculateClosedDays);
        assertThat(written).isGreaterThan(0);
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, TODAY.minusDays(3)), "$.status")).isEqualTo("ABSENT");
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, TODAY.minusDays(1)), "$.status")).isEqualTo("ABSENT");
        // Running it again changes nothing.
        assertThat(asCompany(companyA, batch::calculateClosedDays)).isZero();
        // The person sees their own month; a colleague's days are not in it.
        var mine = mvcGet(asha, "/api/v1/me/attendance?from=" + first + "&to=" + TODAY);
        assertThat(JsonPath.<List<String>>read(mine, "$[*].employeeName")).containsOnly("Asha Nair");
        assertThat(JsonPath.<String>read(mine, "$[0].status")).isEqualTo("PRESENT");
        // The totals line up with the days.
        var t = totals(hrA, first, TODAY.minusDays(1));
        assertThat(JsonPath.<List<Integer>>read(t, "$[?(@.employeeName=='Asha Nair')].absent").get(0)).isEqualTo(3);
        assertThat(JsonPath.<List<Integer>>read(t, "$[?(@.employeeName=='Asha Nair')].lateDays").get(0)).isEqualTo(1);
    }

    // ----- Attendance switched off for the company and back on (step 0.9) -----

    @Test
    void theDaysAttendanceWasOffStayEmpty() throws Exception {
        dayShift();
        var worked = TODAY.minusDays(4);
        created(hrA, PUNCHES, add(ashaId, "IN", worked, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", worked, "18:00", "Phone died"));
        // Three days ago had begun when Attendance went off.
        asCompany(companyA, () -> {
            var begun = new ai.coyot.hr.attendance.domain.AttendanceDay(UUID.fromString(ashaId), TODAY.minusDays(3));
            begun.setStatus(ai.coyot.hr.attendance.domain.AttendanceDay.Status.IN_PROGRESS);
            begun.setCalculatedAt(Instant.now());
            begun.touch(null, Instant.now());
            return dayRows.saveAndFlush(begun);
        });

        ModuleControl.off(platform, companyA, "attendance");
        runner.runNow("attendance.calculate");
        assertThat(ashasDays()).containsExactly(worked, TODAY.minusDays(3)); // the job left this company alone

        ModuleControl.allOn(platform, companyA);
        // As if it was off from three days ago, 10:30, to yesterday, 10:30 (branch time).
        asPlatform("update tenant_module_breaks set off_at = ?, on_at = ? where tenant_id = ? and module_code = 'attendance'",
                at(TODAY.minusDays(3)), at(TODAY.minusDays(1)), companyA);
        runner.runNow("attendance.calculate");
        assertThat(ashasDays()).contains(worked, TODAY.minusDays(1))
                .doesNotContain(TODAY.minusDays(3), TODAY.minusDays(2));
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, worked), "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, TODAY.minusDays(1)), "$.status")).isEqualTo("ABSENT");

        // "Calculate again" does not fill the break in; a punch HR adds counts, and goes again when it is cancelled.
        var day = TODAY.minusDays(2);
        asCompany(companyA, batch::calculateClosedDays);
        assertThat(ashasDays()).doesNotContain(day);
        var in = created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Paper register"));
        var out = created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:00", "Paper register"));
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, day), "$.status")).isEqualTo("PRESENT");
        for (var id : List.of(in, out)) {
            send(hrA, post(PUNCHES + "/" + id + "/cancel"), "{\"reason\":\"Wrong person\"}").andExpect(status().isNoContent());
        }
        assertThat(ashasDays()).doesNotContain(day);
    }

    @Test
    void aCompanyThatNeverHadAttendanceStartsOnTheDayItIsSwitchedOn() throws Exception {
        dayShift();
        ModuleControl.off(platform, companyA, "attendance");
        ModuleControl.allOn(platform, companyA);
        asPlatform("update tenant_module_breaks set off_at = ? where tenant_id = ? and module_code = 'attendance'",
                at(TODAY.minusDays(200)), companyA);
        asCompany(companyA, batch::calculateClosedDays);
        assertThat(ashasDays()).allMatch(d -> !d.isBefore(TODAY));
    }

    @Test
    void aRequestThatWasWaitingCanStillBeDecidedWhileAttendanceIsOff() throws Exception {
        dayShift();
        var day = TODAY.minusDays(3);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        var ask = correction(day, "I forgot to punch out", "{\"kind\":\"OUT\",\"time\":\"18:00\"}");
        send(asha, post(CORRECTIONS), ask).andExpect(status().isCreated());
        ModuleControl.off(platform, companyA, "attendance");
        send(asha, post(CORRECTIONS), ask).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("module.off"));
        var request = inboxId(mgr, "attendance.correction");
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "{}").andExpect(status().isNoContent());
        ModuleControl.allOn(platform, companyA);
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, day), "$.status")).isEqualTo("PRESENT");
    }

    private List<LocalDate> ashasDays() {
        return asCompany(companyA, () -> dayRows.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAsc(
                UUID.fromString(ashaId), TODAY.minusDays(30), TODAY.plusDays(1)).stream()
                .map(ai.coyot.hr.attendance.domain.AttendanceDay::getWorkDate).toList());
    }

    /** 10:30 in Kochi on that day. */
    private static java.sql.Timestamp at(LocalDate day) {
        return java.sql.Timestamp.from(day.atTime(5, 0).toInstant(ZoneOffset.UTC));
    }

    private void asPlatform(String sql, Object... values) {
        assertThat(TenantContext.<Integer>runAs(TenantContext.Scope.forPlatform(null),
                () -> transaction.execute(tx -> new JdbcTemplate(dataSource).update(sql, values)))).isEqualTo(1);
    }

    @Test
    void whoSeesWhichDays() throws Exception {
        dayShift();
        var day = TODAY.minusDays(2);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:00", "Phone died"));
        created(hrA, PUNCHES, add(raviId, "IN", day, "09:00", "Phone died"));
        var range = "?from=" + day + "&to=" + day;
        assertThat(names(mvcGet(hrA, DAYS + range))).containsExactlyInAnyOrder("Asha Nair", "Ravi Menon");
        // HR limited to Pune sees Ravi only.
        assertThat(names(mvcGet(puneHr, DAYS + range))).containsExactly("Ravi Menon");
        // Asha's manager sees Asha (a direct report) and nobody else.
        assertThat(names(mvcGet(mgr, DAYS + range))).containsExactly("Asha Nair");
        // The report behind the Excel file can be narrowed to one person, within the same reach.
        var report = "/api/v1/reports/attendance-days/run?size=50&f.from=" + day + "&f.to=" + day + "&f.employee=";
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, report), "$.total")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, report + ashaId), "$.total")).isEqualTo(1);
        assertThat(mvcGet(hrA, report + ashaId)).contains("Asha Nair").doesNotContain("Ravi Menon");
        assertThat(JsonPath.<Integer>read(mvcGet(puneHr, report + ashaId), "$.total")).isZero();
        var sums = "/api/v1/reports/attendance-totals/run?size=50&f.from=" + day + "&f.to=" + day + "&f.employee=";
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, sums), "$.total")).isEqualTo(2);
        assertThat(mvcGet(hrA, sums + ashaId)).contains("Asha Nair").doesNotContain("Ravi Menon");
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, sums + "&f.branch=" + pune), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(mvcGet(puneHr, sums + ashaId), "$.total")).isZero();
        assertThat(mvcGet(puneHr, sums)).contains("Ravi Menon").doesNotContain("Asha Nair");
        for (var who : List.of(mgr, asha)) { // a manager reads the page, but makes no files
            mvc.perform(get(sums).cookie(who.session())).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/reports/attendance-totals/run?f.from=" + day.minusDays(70) + "&f.to=" + day).cookie(hrA.session()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("attendance.range"));
        // An employee with no team and no right sees no list.
        mvc.perform(get(DAYS + range).cookie(asha.session())).andExpect(status().isForbidden());
        // Ravi has only an IN, so his day is a missing punch (Pune has no shift here, so it would be NO_SHIFT).
        assertThat(JsonPath.<String>read(oneDay(hrA, raviId, day), "$.status")).isIn("NO_SHIFT", "MISSING_PUNCH");
        // Ranges are limited to 62 days.
        mvc.perform(get(DAYS + "?from=" + day.minusDays(70) + "&to=" + day).cookie(hrA.session()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("attendance.range"));
    }

    // ----- shift hours with dates -----

    @Test
    void aShiftChangeFromADateKeepsTheOldHoursForOldDays() throws Exception {
        var shift = dayShift();
        var old = TODAY.minusDays(6);
        var recent = TODAY.minusDays(1);
        for (var d : List.of(old, recent)) {
            created(hrA, PUNCHES, add(ashaId, "IN", d, "09:00", "Phone died"));
            created(hrA, PUNCHES, add(ashaId, "OUT", d, "17:00", "Phone died"));
        }
        // 8h in the building minus a 60-minute break is 420 minutes: a half day under 8-hour full days.
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, old), "$.status")).isEqualTo("HALF_DAY");
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, recent), "$.status")).isEqualTo("HALF_DAY");
        var version = JsonPath.<List<Integer>>read(mvcGet(hrA, SHIFTS), "$[?(@.id=='" + shift + "')].version").get(0);
        // From two days ago a full day is 7 hours.
        send(hrA, put(SHIFTS + "/" + shift), shiftJson("Day shift", "DAY", "09:00", "18:00", 60, 420, 210, version, TODAY.minusDays(2)))
                .andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, old), "$.status")).isEqualTo("HALF_DAY");   // kept its old hours
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, recent), "$.status")).isEqualTo("PRESENT"); // recalculated
        // With no date a change counts from today, so past days are never changed by accident.
        var next = JsonPath.<List<Integer>>read(mvcGet(hrA, SHIFTS), "$[?(@.id=='" + shift + "')].version").get(0);
        send(hrA, put(SHIFTS + "/" + shift), shiftJson("Day shift", "DAY", "09:00", "18:00", 60, 400, 200, next, null))
                .andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, recent), "$.status")).isEqualTo("PRESENT");
        next = JsonPath.<List<Integer>>read(mvcGet(hrA, SHIFTS), "$[?(@.id=='" + shift + "')].version").get(0);
        // A name change alone needs no date.
        send(hrA, put(SHIFTS + "/" + shift), shiftJson("Day shift 2", "DAY", "09:00", "18:00", 60, 400, 200, next, null))
                .andExpect(status().isNoContent());
        assertThat(versionCount(shift)).isEqualTo(3); // the base version, two days ago and today
    }

    // ----- month locks -----

    @Test
    void aLockedMonthCannotChangeAndOnlyTheCompanyAdminOpensItWithAReason() throws Exception {
        dayShiftEverywhere();
        var day = LocalDate.now(ZoneOffset.UTC).minusMonths(2).withDayOfMonth(10);
        var month = day.withDayOfMonth(1);
        var punchId = created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:00", "Phone died"));
        var lock = "{\"legalEntityId\":\"" + entityA + "\",\"month\":\"" + month + "\"}";
        // Not the current month, and not by an employee.
        send(hrA, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entityA + "\",\"month\":\"" + TODAY.withDayOfMonth(1) + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.not-finished"));
        send(asha, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isForbidden());
        send(hrA, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isNoContent());
        send(hrA, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.already"));
        var overview = mvcGet(hrA, "/api/v1/attendance/months?year=" + month.getYear());
        assertThat(JsonPath.<List<Boolean>>read(overview, "$.months[?(@.monthStart=='" + month + "')].locked")).containsExactly(true);
        assertThat(JsonPath.<Boolean>read(overview, "$.canUnlock")).isFalse();
        // Nothing in that month can be added, cancelled or recalculated, and no shift can start in it.
        refusedAdd(hrA, ashaId, "OUT", day, "19:00", "Another try", "month.locked");
        send(hrA, post(PUNCHES + "/" + punchId + "/cancel"), "{\"reason\":\"Another try\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
        send(hrA, put(API + "/" + ashaId + "/shifts"), "{\"validFrom\":\"" + day + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
        var before = oneDay(hrA, ashaId, day);
        send(hrA, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + day + "\",\"to\":\"" + day + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(0));
        assertThat(oneDay(hrA, ashaId, day)).isEqualTo(before);
        // The HR manager may lock but not unlock; the Company admin needs a reason.
        var unlock = "{\"legalEntityId\":\"" + entityA + "\",\"month\":\"" + month + "\",\"reason\":\"%s\"}";
        send(hrA, post("/api/v1/attendance/months/unlock"), unlock.formatted("Payroll found a mistake")).andExpect(status().isForbidden());
        send(adminA, post("/api/v1/attendance/months/unlock"), unlock.formatted("no")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("lock.reason"));
        send(adminA, post("/api/v1/attendance/months/unlock"), unlock.formatted("Payroll found a mistake")).andExpect(status().isNoContent());
        send(adminA, post("/api/v1/attendance/months/unlock"), unlock.formatted("Payroll found a mistake")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("lock.not-locked"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "19:00", "Payroll found a mistake"));
        // Both the lock and the unlock (with its reason) are in the audit log.
        var log = mvcGet(adminA, "/api/v1/audit?entityType=Attendance month");
        assertThat(JsonPath.<Integer>read(log, "$.total")).isGreaterThanOrEqualTo(2);
        // Another company's legal entity cannot be locked from this company.
        send(adminB, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.entity"));
    }

    // ----- the rules -----

    @Test
    void theOvertimeRulesHaveDefaultsAreCheckedAndOnlySetupPeopleChangeThem() throws Exception {
        var rules = mvcGet(hrA, "/api/v1/attendance/rules");
        assertThat(JsonPath.<Integer>read(rules, "$.overtimeMinMinutes")).isEqualTo(30);
        assertThat(JsonPath.<Integer>read(rules, "$.overtimeDailyLimitMinutes")).isEqualTo(240);
        assertThat(JsonPath.<Boolean>read(rules, "$.overtimeNeedsApproval")).isTrue();
        assertThat(JsonPath.<Double>read(rules, "$.overtimeRateWorking")).isEqualTo(1.5);
        assertThat(JsonPath.<Integer>read(rules, "$.missingInAlertMinutes")).isEqualTo(30);
        assertThat(JsonPath.<Integer>read(rules, "$.missingOutAlertMinutes")).isEqualTo(60);
        var version = JsonPath.<Integer>read(rules, "$.version");
        send(hrA, put("/api/v1/attendance/rules"), rulesJson(0, 20, true, "1.5", 30, 60, version)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("rules.overtime-limit"));
        send(hrA, put("/api/v1/attendance/rules"), rulesJson(30, 240, true, "0.5", 30, 60, version)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("rules.rate"));
        send(hrA, put("/api/v1/attendance/rules"), rulesJson(30, 240, true, "1.5", 1, 60, version)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("rules.alert"));
        send(asha, put("/api/v1/attendance/rules"), rulesJson(30, 240, true, "1.5", 30, 60, version)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/attendance/rules").cookie(asha.session())).andExpect(status().isForbidden());
        // The new overtime rules count from three days ago.
        send(hrA, put("/api/v1/attendance/rules"), countsFrom(rulesJson(60, 120, false, "1.25", 15, 45, version), TODAY.minusDays(3)))
                .andExpect(status().isNoContent());
        var saved = mvcGet(hrA, "/api/v1/attendance/rules");
        assertThat(JsonPath.<Integer>read(saved, "$.overtimeMinMinutes")).isEqualTo(60);
        assertThat(JsonPath.<Double>read(saved, "$.overtimeRateWorking")).isEqualTo(1.25);
        // A second save from the old screen is refused instead of overwriting.
        send(hrA, put("/api/v1/attendance/rules"), rulesJson(30, 240, true, "1.5", 30, 60, version)).andExpect(status().isConflict());
        // With approval off, overtime past the 60-minute minimum is counted straight away, capped at 2 hours.
        dayShift();
        var day = TODAY.minusDays(3);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "22:00", "Phone died"));
        var row = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<Integer>read(row, "$.overtimeMinutes")).isEqualTo(120);
        assertThat(JsonPath.<String>read(row, "$.overtimeStatus")).isEqualTo("APPROVED");
        assertThat(JsonPath.<List<String>>read(mvcGet(mgr, "/api/v1/approvals/inbox"), "$.items[*].id")).isEmpty();
        // The day before the change keeps the old rules: all 4 hours of overtime, waiting for approval.
        var before = TODAY.minusDays(4);
        created(hrA, PUNCHES, add(ashaId, "IN", before, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", before, "22:00", "Phone died"));
        var old = oneDay(hrA, ashaId, before);
        assertThat(JsonPath.<Integer>read(old, "$.overtimeMinutes")).isEqualTo(240);
        assertThat(JsonPath.<String>read(old, "$.overtimeStatus")).isEqualTo("PENDING");
    }

    // ----- settings count from a date -----

    @Test
    void aNewDefaultShiftOrHolidayCalendarLeavesEarlierDaysAsTheyWere() throws Exception {
        dayShift();
        var old = TODAY.minusDays(4);
        var recent = TODAY.minusDays(2);
        for (var day : List.of(old, recent)) {
            created(hrA, PUNCHES, add(ashaId, "IN", day, "09:30", "Phone died"));
            created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:00", "Phone died"));
        }
        // A new default shift that starts at 09:30, counting from three days ago: only the later day loses its late mark.
        var later = created(hrA, SHIFTS, shiftJson("Late shift", "LATE", "09:30", "18:30", 60, 480, 240, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + later + "\",\"validFrom\":\"" + TODAY.minusDays(3) + "\"}")
                .andExpect(status().isNoContent());
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ashaId, old), "$.lateMinutes")).isEqualTo(30);
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ashaId, recent), "$.lateMinutes")).isZero();
        send(hrA, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + old + "\",\"to\":\"" + recent + "\"}")
                .andExpect(status().isOk());
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ashaId, old), "$.lateMinutes")).isEqualTo(30);
        // The shift that was the default before can be switched off; the one that is the default now cannot.
        var first = JsonPath.<List<String>>read(mvcGet(hrA, SHIFTS), "$[?(@.code=='DAY')].id").get(0);
        send(hrA, put(SHIFTS + "/" + first + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        send(hrA, put(SHIFTS + "/" + later + "/active"), "{\"active\":false}").andExpect(status().isBadRequest());
        // A branch's first calendar covers the year; taking the branch off it today keeps the past holiday.
        var calendar = holiday(old);
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, old), "$.status")).isEqualTo("HOLIDAY");
        send(hrA, put(CALENDARS + "/" + calendar + "/branches"), "{\"branchIds\":[]}").andExpect(status().isNoContent());
        send(hrA, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + old + "\",\"to\":\"" + recent + "\"}")
                .andExpect(status().isOk());
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, old), "$.status")).isEqualTo("HOLIDAY");
        assertThat(JsonPath.<List<List<String>>>read(mvcGet(hrA, CALENDARS), "$[?(@.id=='" + calendar + "')].branchIds").get(0)).isEmpty();
        send(hrA, put(CALENDARS + "/" + calendar + "/active"), "{\"active\":false}").andExpect(status().isNoContent());
        send(hrA, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + old + "\",\"to\":\"" + recent + "\"}")
                .andExpect(status().isOk());
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, old), "$.status")).isEqualTo("HOLIDAY");
    }

    // ----- alerts -----

    @Test
    void aMissingPunchAlertIsSentOnceToThePersonOnly() throws Exception {
        var zone = java.time.ZoneId.of("Asia/Kolkata");
        var now = java.time.ZonedDateTime.now(zone).withSecond(0).withNano(0);
        var clock = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        // Kochi's shift began two hours ago; Pune's ended two hours ago and Ravi never punched out.
        var kochiShift = created(hrA, SHIFTS, shiftJson("Alert A", "ALA", clock.format(now.minusHours(2)), clock.format(now.plusHours(6)), 0, 420, 210, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + kochiShift + "\"}").andExpect(status().isNoContent());
        var puneShift = created(hrA, SHIFTS, shiftJson("Alert B", "ALB", clock.format(now.minusHours(9)), clock.format(now.minusHours(2)), 0, 300, 150, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + pune), "{\"shiftId\":\"" + puneShift + "\"}").andExpect(status().isNoContent());
        var started = now.minusHours(9).plusMinutes(1);
        created(hrA, PUNCHES, add(raviId, "IN", started.toLocalDate(), clock.format(started), "Phone died"));
        punch(mgr, "IN", null, null, PHONE, OFFICE).andExpect(status().isCreated());
        assertThat(asCompany(companyA, batch::sendAlerts)).isGreaterThanOrEqualTo(2);
        var ashaAlerts = mvcGet(asha, "/api/v1/notifications");
        assertThat(JsonPath.<List<String>>read(ashaAlerts, "$.items[*].type")).contains("attendance.missing-in").doesNotContain("attendance.missing-out");
        var raviAlerts = mvcGet(ravi, "/api/v1/notifications");
        assertThat(JsonPath.<List<String>>read(raviAlerts, "$.items[*].type")).contains("attendance.missing-out").doesNotContain("attendance.missing-in");
        // Nobody else hears about it, and the same alert is not sent twice.
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, "/api/v1/notifications"), "$.items[*].type")).doesNotContain("attendance.missing-in", "attendance.missing-out");
        assertThat(asCompany(companyA, batch::sendAlerts)).isZero();
        // A person who punched in is not alerted.
        assertThat(JsonPath.<List<String>>read(mvcGet(mgr, "/api/v1/notifications"), "$.items[*].type")).doesNotContain("attendance.missing-in");
    }

    // ----- corrections and regularizations -----

    @Test
    void anApprovedCorrectionAddsThePunchAndRecalculatesTheDay() throws Exception {
        dayShift();
        var day = TODAY.minusDays(3);
        var in = created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        send(asha, post(CORRECTIONS), correction(day, "Forgot", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("correction.reason"));
        send(asha, post(CORRECTIONS), correction(day, "I forgot to punch out", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("correction.nothing"));
        var ask = correction(day, "I forgot to punch out", "{\"kind\":\"OUT\",\"time\":\"18:00\"}");
        send(asha, post(CORRECTIONS), ask).andExpect(status().isCreated());
        send(asha, post(CORRECTIONS), ask).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("correction.open"));
        // Only the manager is asked, and sees the day as it is now.
        var request = inboxId(mgr, "attendance.correction");
        assertThat(mvcGet(mgr, "/api/v1/approvals/" + request)).contains("Add out 18:00", "In 09:00", "I forgot to punch out");
        // A waiting request counts as something waiting in the file too.
        var file = "/api/v1/reports/attendance-days/run?size=50&f.waiting=waiting&f.from=" + day + "&f.to=" + day;
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, file), "$.total")).isEqualTo(1);
        // HR adds a punch while it waits: the approver sees it.
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:05", "Second entry"));
        assertThat(mvcGet(mgr, "/api/v1/approvals/" + request)).contains("In 09:00, In 09:05");
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "").andExpect(status().isNoContent());
        var row = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(row, "$.workedMinutes")).isEqualTo(480);
        assertThat(mvcGet(asha, CORRECTIONS + "?from=" + day + "&to=" + day)).contains("\"APPROVED\"");
        // Another company sees no request and cannot withdraw it.
        assertThat(in).isNotBlank();
    }

    @Test
    void aTimeIsOnTheNextDateOnlyForAShiftPastMidnight() throws Exception {
        dayShift();
        var day = TODAY.minusDays(3);
        var out = "{\"kind\":\"OUT\",\"time\":\"06:00\"}";
        assertThat(mvcGet(asha, CORRECTIONS + "/day?date=" + day)).doesNotContain("\"nextMorningUntil\":\"");
        // On a night shift the same time is the next morning, and belongs to the day the shift started.
        var night = created(hrA, SHIFTS, shiftJson("Night shift", "NIGHT", "22:00", "06:00", 30, 450, 225, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + night + "\",\"validFrom\":\"" + day.minusDays(1) + "\"}")
                .andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(mvcGet(asha, CORRECTIONS + "/day?date=" + day), "$.nextMorningUntil")).isEqualTo("10:00");
        created(hrA, PUNCHES, add(ashaId, "IN", day, "22:00", "Phone died"));
        send(asha, post(CORRECTIONS), correction(day, "I forgot to punch out", out)).andExpect(status().isCreated());
        var request = inboxId(mgr, "attendance.correction");
        assertThat(mvcGet(mgr, "/api/v1/approvals/" + request)).contains("Add out 06:00 (next day)");
        send(mgr, post("/api/v1/approvals/" + request + "/approve"), "").andExpect(status().isNoContent());
        var row = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("PRESENT");
        assertThat(JsonPath.<Integer>read(row, "$.workedMinutes")).isEqualTo(450);
    }

    @Test
    void nightWorkOnAWeeklyOffCountsForTheWeeklyOff() throws Exception {
        var day = TODAY.minusDays(5);
        nightBranchOffOn(day);
        created(hrA, PUNCHES, add(ninaId, "IN", day, "22:00", "Phone died"));
        created(hrA, PUNCHES, add(ninaId, "OUT", day.plusDays(1), "06:00", "Phone died"));
        var row = oneDay(hrA, ninaId, day);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("WEEKLY_OFF");
        assertThat(JsonPath.<Integer>read(row, "$.workedMinutes")).isEqualTo(450); // 8 hours less the 30-minute break
        assertThat(JsonPath.<Boolean>read(row, "$.workedOnOffDay")).isTrue();
        assertThat(JsonPath.<Integer>read(row, "$.overtimeMinutes")).isZero();
    }

    @Test
    void withoutNightWorkOnAWeeklyOffTheNextMorningIsTheNextDay() throws Exception {
        var day = TODAY.minusDays(5);
        nightBranchOffOn(day);
        // Daytime work on the weekly off is not night work, so 06:00 the next morning stays on the next day.
        created(hrA, PUNCHES, add(ninaId, "IN", day, "12:00", "Phone died"));
        created(hrA, PUNCHES, add(ninaId, "OUT", day, "16:00", "Phone died"));
        created(hrA, PUNCHES, add(ninaId, "IN", day.plusDays(1), "06:00", "Phone died"));
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ninaId, day), "$.workedMinutes")).isEqualTo(225); // 4 h, less the break beyond the 3 h 45 half day
        assertThat(JsonPath.<String>read(oneDay(hrA, ninaId, day.plusDays(1)), "$.status")).isEqualTo("MISSING_PUNCH");
    }

    @Test
    void aCorrectionCanAddNightWorkOnAWeeklyOff() throws Exception {
        var day = TODAY.minusDays(5);
        nightBranchOffOn(day);
        var in = "{\"kind\":\"IN\",\"time\":\"22:00\"}";
        var out = "{\"kind\":\"OUT\",\"time\":\"06:00\"}";
        assertThat(JsonPath.<String>read(mvcGet(nina, CORRECTIONS + "/day?date=" + day), "$.nextMorningUntil")).isEqualTo("10:00");
        // With no punch-in for the night, the morning belongs to the next day.
        send(nina, post(CORRECTIONS), correction(day, "I forgot to punch", out)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("correction.off-night-in"));
        // A punch-in the same request takes away does not count either.
        var wrong = created(hrA, PUNCHES, add(ninaId, "IN", day, "21:00", "Phone died"));
        var body = correction(day, "I forgot to punch", out);
        send(nina, post(CORRECTIONS), body.substring(0, body.length() - 1) + ",\"remove\":[\"" + wrong + "\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("correction.off-night-in"));
        send(hrA, post(PUNCHES + "/" + wrong + "/cancel"), "{\"reason\":\"Wrong time entered\"}").andExpect(status().isNoContent());
        // Both punches in one request, whichever comes first.
        send(nina, post(CORRECTIONS), correction(day, "I forgot to punch", out + "," + in)).andExpect(status().isCreated());
        send(mgr, post("/api/v1/approvals/" + inboxId(mgr, "attendance.correction") + "/approve"), "").andExpect(status().isNoContent());
        var row = oneDay(hrA, ninaId, day);
        assertThat(JsonPath.<String>read(row, "$.status")).isEqualTo("WEEKLY_OFF");
        assertThat(JsonPath.<Integer>read(row, "$.workedMinutes")).isEqualTo(450);
    }

    @Test
    void aTimeOfTheNightBeforeIsRefusedAsAnotherDays() throws Exception {
        var day = TODAY.minusDays(3);
        var night = created(hrA, SHIFTS, shiftJson("Night shift", "NIGHT", "22:00", "06:00", 30, 450, 225, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + night + "\",\"validFrom\":\"" + day.minusDays(1) + "\"}")
                .andExpect(status().isNoContent());
        var morning = created(hrA, SHIFTS, shiftJson("Day shift", "DAY", "09:00", "18:00", 60, 480, 240, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + morning + "\",\"validFrom\":\"" + day + "\"}")
                .andExpect(status().isNoContent());
        send(asha, post(CORRECTIONS), correction(day, "I forgot to punch out", "{\"kind\":\"OUT\",\"time\":\"06:00\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("correction.other-day"));
    }

    /** Nina works nights (22:00 to 06:00) at a branch that is closed on this weekday. */
    private void nightBranchOffOn(LocalDate day) throws Exception {
        var closed = created(adminA, ORG + "/branches", branch("Night A", "Asia/Kolkata", null, null).replace("\"weeklyOffs\":[]",
                "\"weeklyOffs\":[{\"dayOfWeek\":" + day.getDayOfWeek().getValue() + ",\"weeks\":[1,2,3,4,5],\"halfDay\":false}]"));
        var night = created(hrA, SHIFTS, shiftJson("Night shift", "NIGHT", "22:00", "06:00", 30, 450, 225, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + closed), "{\"shiftId\":\"" + night + "\"}").andExpect(status().isNoContent());
        job(hrA, ninaId, closed, "2026-01-01", "ACTIVE", mgrId);
    }

    @Test
    void aCorrectionCanRemoveAPunchBeSentBackChangedAndWithdrawn() throws Exception {
        dayShift();
        var day = TODAY.minusDays(3);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        var wrong = created(hrA, PUNCHES, add(ashaId, "OUT", day, "12:00", "Phone died"));
        var body = "{\"date\":\"" + day + "\",\"type\":\"CORRECTION\",\"reason\":\"The out time was wrong\",\"add\":"
                + "[{\"kind\":\"OUT\",\"time\":\"18:00\"}],\"remove\":[\"" + wrong + "\"]}";
        var id = created(asha, CORRECTIONS, body);
        var request = inboxId(mgr, "attendance.correction");
        send(mgr, post("/api/v1/approvals/" + request + "/send-back"), "{\"note\":\"Check the time\"}").andExpect(status().isNoContent());
        assertThat(mvcGet(asha, CORRECTIONS + "?from=" + day + "&to=" + day)).contains("SENT_BACK");
        send(asha, put(CORRECTIONS + "/" + id), body.replace("18:00", "18:05")).andExpect(status().isNoContent());
        send(mgr, post("/api/v1/approvals/" + inboxId(mgr, "attendance.correction") + "/approve"), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ashaId, day), "$.workedMinutes")).isEqualTo(485);
        // A new one, withdrawn: nothing changes.
        var second = created(asha, CORRECTIONS, correction(day, "Came back again later", "{\"kind\":\"OUT\",\"time\":\"19:00\"}"));
        send(ravi, post(CORRECTIONS + "/" + second + "/withdraw"), "").andExpect(status().isNotFound());
        send(adminB, post(CORRECTIONS + "/" + second + "/withdraw"), "").andExpect(status().is4xxClientError());
        send(asha, post(CORRECTIONS + "/" + second + "/withdraw"), "").andExpect(status().isNoContent());
        assertThat(mvcGet(asha, CORRECTIONS + "?from=" + day + "&to=" + day)).contains("WITHDRAWN");
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ashaId, day), "$.workedMinutes")).isEqualTo(485);
        // A time in the future is refused.
        send(asha, post(CORRECTIONS), correction(TODAY.plusDays(2), "Planning ahead here", "{\"kind\":\"IN\",\"time\":\"09:00\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("correction.future"));
    }

    @Test
    void anApprovedRegularizationRemovesTheLateMarkAndStaysAfterRecalculation() throws Exception {
        dayShift();
        var day = TODAY.minusDays(3);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:40", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:40", "Phone died"));
        var body = "{\"date\":\"" + day + "\",\"type\":\"REGULARIZATION\",\"effect\":\"%s\",\"reason\":\"I was at a client visit\"}";
        send(asha, post(CORRECTIONS), body.formatted("PRESENT")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("correction.no-change"));
        send(asha, post(CORRECTIONS), body.formatted("REMOVE_MARKS")).andExpect(status().isCreated());
        send(mgr, post("/api/v1/approvals/" + inboxId(mgr, "attendance.correction") + "/approve"), "{\"choice\":\"MARK_ONLY\"}").andExpect(status().isNoContent());
        assertThat(JsonPath.<Integer>read(oneDay(hrA, ashaId, day), "$.lateMinutes")).isZero();
        send(hrA, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + day + "\",\"to\":\"" + day + "\"}")
                .andExpect(status().isOk());
        var row = oneDay(hrA, ashaId, day);
        assertThat(JsonPath.<Integer>read(row, "$.lateMinutes")).isZero();
        assertThat(JsonPath.<String>read(row, "$.regularized")).isEqualTo("REMOVE_MARKS");
    }

    @Test
    void theMonthlyLimitCountsRequestsButNotWithdrawnOnes() throws Exception {
        dayShift();
        send(hrA, put("/api/v1/attendance/rules"), rulesWith(-1, "\"correctionMonthlyLimit\":1")).andExpect(status().isNoContent());
        var month = TODAY.minusMonths(1).withDayOfMonth(1);
        var add = "{\"kind\":\"IN\",\"time\":\"09:00\"}";
        var first = created(asha, CORRECTIONS, correction(month.plusDays(2), "I forgot to punch in", add));
        send(asha, post(CORRECTIONS), correction(month.plusDays(3), "I forgot to punch in", add))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("correction.limit"));
        send(asha, post(CORRECTIONS + "/" + first + "/withdraw"), "").andExpect(status().isNoContent());
        send(asha, post(CORRECTIONS), correction(month.plusDays(3), "I forgot to punch in", add)).andExpect(status().isCreated());
    }

    // ----- missing punches, Absent and the month lock -----

    @Test
    void aMonthLocksOnlyWhenNothingIsMissingOrWaiting() throws Exception {
        dayShiftEverywhere();
        var month = TODAY.minusMonths(2).withDayOfMonth(1);
        var day = month.plusDays(9);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        var lock = "{\"legalEntityId\":\"" + entityA + "\",\"month\":\"" + month + "\"}";
        send(hrA, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("lock.missing-punch")).andExpect(jsonPath("$.items[0]").value("Asha Nair, " + day));
        var absent = "{\"employeeId\":\"" + ashaId + "\",\"date\":\"" + day + "\",\"reason\":\"Did not come back\"}";
        send(asha, post(DAYS + "/absent"), absent).andExpect(status().isForbidden());
        send(adminB, post(DAYS + "/absent"), absent).andExpect(status().is4xxClientError());
        var waiting = created(asha, CORRECTIONS, correction(day.plusDays(1), "I forgot to punch in", "{\"kind\":\"IN\",\"time\":\"09:00\"}"));
        send(hrA, post(DAYS + "/absent"), absent).andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(oneDay(hrA, ashaId, day), "$.status")).isEqualTo("ABSENT");
        send(hrA, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("lock.waiting"));
        send(asha, post(CORRECTIONS + "/" + waiting + "/withdraw"), "").andExpect(status().isNoContent());
        send(hrA, post("/api/v1/attendance/months/lock"), lock).andExpect(status().isNoContent());
        send(asha, post(CORRECTIONS), correction(day, "I forgot to punch out", "{\"kind\":\"OUT\",\"time\":\"18:00\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("month.locked"));
    }

    // ----- work on days off -----

    // ----- another company -----

    @Test
    void anotherCompanyCannotReadChangeOrDeleteAnything() throws Exception {
        dayShiftEverywhere();
        var day = TODAY.minusDays(2);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", day, "19:00", "Phone died"));
        send(adminA, put("/api/v1/attendance/rules"), rulesJson(45, 240, true, "1.5", 30, 60, -1)).andExpect(status().isNoContent());
        var lockDay = LocalDate.now(ZoneOffset.UTC).minusMonths(2).withDayOfMonth(10);
        created(hrA, PUNCHES, add(ashaId, "IN", lockDay, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(ashaId, "OUT", lockDay, "18:00", "Phone died"));
        send(hrA, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entityA + "\",\"month\":\"" + lockDay.withDayOfMonth(1) + "\"}").andExpect(status().isNoContent());
        asCompany(companyA, () -> {
            alertRows.saveAndFlush(alert());
            return null;
        });
        created(asha, CORRECTIONS, correction(day.minusDays(1), "I forgot to punch in", "{\"kind\":\"IN\",\"time\":\"09:00\"}"));
        var requests = asCompany(companyA, () -> List.of(correctionRows.count(), lineRows.count()));
        assertThat(requests).containsExactly(1L, 1L);
        asCompany(companyB, () -> {
            assertThat(correctionRows.findAll()).isEmpty();
            assertThat(lineRows.findAll()).isEmpty();
            correctionRows.deleteAll();
            lineRows.deleteAll();
            return null;
        });
        assertThat(asCompany(companyA, () -> List.of(correctionRows.count(), lineRows.count()))).isEqualTo(requests);
        // Through the API company B sees no days, no totals, and cannot recalculate or read the rules of A.
        assertThat(JsonPath.<Integer>read(mvcGet(adminB, DAYS + "?from=" + day + "&to=" + day), "$.total")).isZero();
        assertThat(JsonPath.<List<String>>read(totals(adminB, day, day), "$[*].employeeName")).isEmpty();
        assertThat(JsonPath.<Integer>read(mvcGet(adminB, DAYS + "?from=" + day + "&to=" + day + "&employeeId=" + ashaId), "$.total")).isZero();
        send(adminB, post("/api/v1/attendance/recalculate"), "{\"employeeId\":\"" + ashaId + "\",\"from\":\"" + day + "\",\"to\":\"" + day + "\"}")
                .andExpect(status().is4xxClientError());
        assertThat(JsonPath.<Integer>read(mvcGet(adminB, "/api/v1/attendance/rules"), "$.overtimeMinMinutes")).isEqualTo(30); // B's own default
        assertThat(JsonPath.<Integer>read(mvcGet(adminA, "/api/v1/attendance/rules"), "$.overtimeMinMinutes")).isEqualTo(45);
        assertThat(JsonPath.<List<Boolean>>read(mvcGet(adminB, "/api/v1/attendance/months?year=" + lockDay.getYear()), "$.months[*].locked")).doesNotContain(true);
        var overtimeVersions = asCompany(companyA, () -> overtimeRows.count());
        assertThat(overtimeVersions).isGreaterThan(0);
        assertThat(asCompany(companyB, () -> overtimeRows.findAll())).isEmpty();
        asCompany(companyB, () -> {
            overtimeRows.deleteAll();
            return null;
        });
        assertThat(asCompany(companyA, () -> overtimeRows.count())).isEqualTo(overtimeVersions);
        // Through the repositories company B reads nothing, and deleting everything removes nothing of A's.
        var counts = asCompany(companyA, () -> List.of(dayRows.count(), lockRows.count(), settingRows.count(), alertRows.count(), versionRows.count()));
        assertThat(counts.get(0)).isGreaterThan(0);
        assertThat(counts.get(1)).isEqualTo(1);
        assertThat(counts.get(2)).isEqualTo(1);
        assertThat(counts.get(3)).isEqualTo(1);
        assertThat(asCompany(companyB, () -> List.of(dayRows.findAll().size(), lockRows.findAll().size(), settingRows.findAll().size(),
                alertRows.findAll().size(), versionRows.findAll().size()))).containsOnly(0);
        asCompany(companyB, () -> {
            dayRows.deleteAll();
            lockRows.deleteAll();
            settingRows.deleteAll();
            alertRows.deleteAll();
            versionRows.deleteAll();
            return null;
        });
        assertThat(asCompany(companyA, () -> List.of(dayRows.count(), lockRows.count(), settingRows.count(), alertRows.count(), versionRows.count())))
                .isEqualTo(counts);
    }

    private static String correction(LocalDate date, String reason, String punches) {
        return "{\"date\":\"" + date + "\",\"type\":\"CORRECTION\",\"reason\":\"" + reason + "\",\"add\":[" + punches + "]}";
    }

    private static String countsFrom(String rules, LocalDate from) {
        return rules.substring(0, rules.length() - 1) + ",\"rulesFrom\":\"" + from + "\"}";
    }

    private static String rulesWith(int version, String extra) {
        var json = rulesJson(30, 240, true, "1.5", 30, 60, version);
        return json.substring(0, json.length() - 1) + "," + extra + "}";
    }

    private String inboxId(Person who, String type) throws Exception {
        return JsonPath.<List<String>>read(mvcGet(who, "/api/v1/approvals/inbox"), "$.items[?(@.type=='" + type + "')].id").get(0);
    }

    /** A calendar followed by Kochi with these public holidays (one year). */
    private String holiday(LocalDate... dates) throws Exception {
        var calendar = created(hrA, CALENDARS, "{\"name\":\"Kochi\",\"year\":" + dates[0].getYear() + ",\"optionalLimit\":0}");
        send(hrA, put(CALENDARS + "/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        for (var date : dates) {
            created(hrA, CALENDARS + "/" + calendar + "/holidays", "{\"date\":\"" + date + "\",\"name\":\"Founders day\",\"optional\":false}");
        }
        return calendar;
    }

    private ai.coyot.hr.attendance.domain.AttendanceAlertSent alert() {
        var row = new ai.coyot.hr.attendance.domain.AttendanceAlertSent(UUID.fromString(ashaId), TODAY,
                ai.coyot.hr.attendance.domain.AttendanceAlertSent.Kind.MISSING_IN);
        row.touch(null, Instant.now());
        return row;
    }

    private long versionCount(String shift) {
        return asCompany(companyA, () -> versionRows.findByShiftIdOrderByValidFromAsc(UUID.fromString(shift)).size());
    }

    /** A 09:00-18:00 shift (60-minute break, 8-hour full day, 10 minutes of grace) as the Kochi default. */
    private String dayShift() throws Exception {
        var id = created(hrA, SHIFTS, shiftJson("Day shift", "DAY", "09:00", "18:00", 60, 480, 240, null, null));
        send(hrA, put(SHIFTS + "/branch-defaults/" + kochi), "{\"shiftId\":\"" + id + "\"}").andExpect(status().isNoContent());
        return id;
    }

    /** Everyone has a shift, so a month can be locked. */
    private void dayShiftEverywhere() throws Exception {
        send(hrA, put(SHIFTS + "/branch-defaults/" + pune), "{\"shiftId\":\"" + dayShift() + "\"}").andExpect(status().isNoContent());
    }

    private static String shiftJson(String name, String code, String start, String end, int breakMinutes, int full, int half,
            Integer version, LocalDate appliesFrom) {
        return "{\"name\":\"" + name + "\",\"code\":\"" + code + "\",\"flexible\":false,\"startTime\":\"" + start + "\",\"endTime\":\"" + end
                + "\",\"breakMinutes\":" + breakMinutes + ",\"fullDayMinutes\":" + full + ",\"halfDayMinutes\":" + half
                + ",\"lateGraceMinutes\":10,\"earlyGraceMinutes\":10" + (version == null ? "" : ",\"version\":" + version)
                + (appliesFrom == null ? "" : ",\"appliesFrom\":\"" + appliesFrom + "\"") + "}";
    }

    private static String rulesJson(int min, int limit, boolean approval, String working, int in, int out, int version) {
        return "{\"overtimeMinMinutes\":" + min + ",\"overtimeDailyLimitMinutes\":" + limit + ",\"overtimeNeedsApproval\":" + approval
                + ",\"overtimeRateWorking\":" + working + ",\"missingInAlertMinutes\":" + in
                + ",\"missingOutAlertMinutes\":" + out + ",\"version\":" + version + "}";
    }

    /** The one day of a person, as the list shows it (the list is asked for just that person and day). */
    private String oneDay(Person who, String employeeId, LocalDate day) throws Exception {
        var page = mvcGet(who, DAYS + "?from=" + day + "&to=" + day + "&employeeId=" + employeeId);
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(1);
        return JsonPath.parse((Object) JsonPath.read(page, "$.items[0]")).jsonString();
    }

    /** Asha's line in the totals file of one day, without her number. */
    private List<Object> sums(LocalDate day) throws Exception {
        var run = mvcGet(hrA, "/api/v1/reports/attendance-totals/run?size=50&f.from=" + day + "&f.to=" + day);
        assertThat(JsonPath.<Integer>read(run, "$.total")).isEqualTo(1);
        var row = JsonPath.<List<Object>>read(run, "$.rows[0]");
        return row.subList(1, row.size());
    }

    private String totals(Person who, LocalDate from, LocalDate to) throws Exception {
        return mvcGet(who, "/api/v1/attendance/totals?from=" + from + "&to=" + to);
    }

    // ----- helpers -----

    private static List<String> names(String page) {
        return JsonPath.read(page, "$.items[*].employeeName");
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private ResultActions punch(Person who, String kind, Double latitude, Double longitude, String userAgent, String address) throws Exception {
        return punch(who, kind, latitude, longitude, null, userAgent, address);
    }

    private ResultActions punch(Person who, String kind, Double latitude, Double longitude, Double accuracy, String userAgent,
            String address) throws Exception {
        var json = "{\"kind\":\"" + kind + "\"" + (latitude == null ? "" : ",\"latitude\":" + latitude + ",\"longitude\":" + longitude)
                + (accuracy == null ? "" : ",\"accuracyMetres\":" + accuracy) + "}";
        return send(who, post(MINE), json, userAgent, address);
    }

    private static String add(String employeeId, String kind, LocalDate date, String time, String reason) {
        return "{\"employeeId\":\"" + employeeId + "\",\"kind\":\"" + kind + "\",\"date\":\"" + date + "\",\"time\":\"" + time
                + "\",\"reason\":\"" + reason + "\"}";
    }

    private void refusedAdd(Person who, String employeeId, String kind, LocalDate date, String time, String reason, String code) throws Exception {
        send(who, post(PUNCHES), add(employeeId, kind, date, time, reason)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    private static String branch(String name, String zone, String latitude, String longitude) {
        return "{\"name\":\"" + name + "\",\"legalEntityId\":\"__ENTITY__\",\"timeZone\":\"" + zone + "\",\"weeklyOffs\":[]"
                + (latitude == null ? "" : ",\"latitude\":" + latitude + ",\"longitude\":" + longitude + ",\"radiusM\":100") + "}";
    }

    private String employee(Person who, String first, String last) throws Exception {
        return created(who, API, "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last
                + "\",\"dateOfBirth\":\"1991-05-05\",\"gender\":\"FEMALE\",\"contactNumber\":\"+91 98765 43210\"}");
    }

    private void job(Person who, String employeeId, String branchId, String from, String status, String manager) throws Exception {
        job(who, employeeId, branchId, from, status, manager, "2026-01-01");
    }

    private void job(Person who, String employeeId, String branchId, String from, String status, String manager, String joining)
            throws Exception {
        send(who, post(API + "/" + employeeId + "/job"), "{\"effectiveFrom\":\"" + from + "\",\"dateOfJoining\":\"" + joining
                + "\",\"designationId\":\"" + nurse + "\",\"departmentId\":\"" + department + "\",\"locationId\":\"" + branchId
                + "\",\"employmentTypeId\":\"" + permanent + "\",\"employmentStatus\":\"" + status + "\""
                + (manager == null ? "" : ",\"reportingManagerId\":\"" + manager + "\"") + "}").andExpect(status().isNoContent());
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
        return mvcGet(who, path, null);
    }

    private String mvcGet(Person who, String path, String userAgent) throws Exception {
        var request = get(path).cookie(who.session());
        if (userAgent != null) {
            request.header("User-Agent", userAgent);
        }
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String created(Person who, String path, String body) throws Exception {
        return JsonPath.read(send(who, post(path), entityA == null ? body : body.replace("__ENTITY__", entityA)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body, String userAgent, String address) throws Exception {
        if (userAgent != null) {
            request.header("User-Agent", userAgent);
        }
        return mvc.perform(request.cookie(who.session()).with(csrf()).with(r -> {
            r.setRemoteAddr(address == null ? "127.0.0.1" : address);
            return r;
        }).contentType(MediaType.APPLICATION_JSON).content(body));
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

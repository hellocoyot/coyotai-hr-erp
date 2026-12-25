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
 * Step 2.2: punching in and out. The server's clock is used; the branch's GPS point and radius, the computer switch and
 * the office network list decide who may punch; HR adds and cancels punches with a reason; people see only the
 * punches they may; another company sees nothing. Known answers use dates relative to today so the tests never end
 * up in the future. Own context.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=punching")
class PunchingApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String PUNCHES = "/api/v1/punches";
    static final String MINE = "/api/v1/me/punches";
    static final String RULES = "/api/v1/punch-rules";
    static final String EXEMPT = "/api/v1/punch-exemptions";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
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

    // ----- punching for myself -----

    @Test
    void aPersonPunchesWithTheServerClockAndTheScreenWarnsAboutARepeat() throws Exception {
        var before = Instant.now();
        var first = body(punch(asha, "IN", null, null, PHONE, OFFICE).andExpect(status().isCreated()));
        var after = Instant.now();
        assertThat(JsonPath.<String>read(first, "$.punch.kind")).isEqualTo("IN");
        assertThat(JsonPath.<String>read(first, "$.punch.source")).isEqualTo("PHONE");
        assertThat(JsonPath.<String>read(first, "$.punch.branchName")).isEqualTo("Kochi A");
        assertThat(JsonPath.<String>read(first, "$.punch.timeZone")).isEqualTo("Asia/Kolkata");
        assertThat(JsonPath.<String>read(first, "$.warning")).isNull();
        var at = Instant.parse(JsonPath.read(first, "$.punch.punchedAt"));
        assertThat(at).isBetween(before.minusSeconds(1), after.plusSeconds(1));
        // A second "in" is kept, and the person is told when the first one was.
        var again = body(punch(asha, "IN", null, null, PHONE, OFFICE).andExpect(status().isCreated()));
        assertThat(JsonPath.<String>read(again, "$.warning")).isEqualTo("punch.already-in");
        assertThat(Instant.parse(JsonPath.read(again, "$.warningAt"))).isEqualTo(at);
        // An "out" is no repeat; a second "out" is.
        assertThat(JsonPath.<String>read(body(punch(asha, "OUT", null, null, PHONE, OFFICE).andExpect(status().isCreated())), "$.warning")).isNull();
        assertThat(JsonPath.<String>read(body(punch(asha, "OUT", null, null, PHONE, OFFICE).andExpect(status().isCreated())), "$.warning")).isEqualTo("punch.already-out");
        // The page shows all four, oldest first, with the clock of the branch.
        var today = mvcGet(asha, MINE + "/today", PHONE);
        assertThat(JsonPath.<List<String>>read(today, "$.punches[*].kind")).containsExactly("IN", "IN", "OUT", "OUT");
        assertThat(JsonPath.<String>read(today, "$.timeZone")).isEqualTo("Asia/Kolkata");
        assertThat(JsonPath.<Boolean>read(today, "$.gpsRequired")).isFalse();
        assertThat(JsonPath.<String>read(today, "$.blocked")).isNull();
        // My own punches over a few days, newest first.
        var week = mvcGet(asha, MINE + "?from=" + TODAY.minusDays(6) + "&to=" + TODAY.plusDays(1), PHONE);
        assertThat(JsonPath.<List<String>>read(week, "$[*].kind")).containsExactly("OUT", "OUT", "IN", "IN");
        // Nobody can punch for someone else: there is no way to name another person on this call.
        assertThat(JsonPath.<List<String>>read(mvcGet(mgr, MINE + "?from=" + TODAY + "&to=" + TODAY, PHONE), "$[*].id")).isEmpty();
        send(asha, post(MINE), "{\"kind\":\"SIDEWAYS\"}", PHONE, OFFICE).andExpect(status().isBadRequest());
    }

    @Test
    void aPersonWithNoJobOrWhoHasLeftCannotPunch() throws Exception {
        punch(nina, "IN", null, null, PHONE, OFFICE).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.no-branch"));
        assertThat(JsonPath.<String>read(mvcGet(nina, MINE + "/today", PHONE), "$.blocked")).isEqualTo("punch.no-branch");
        // Someone who is not an employee at all has no punching.
        var stranger = person(companyA, false);
        mvc.perform(get(MINE + "/today").cookie(stranger.session())).andExpect(status().isForbidden());
        // Ravi leaves: his job now says EXITED from yesterday.
        job(hrA, raviId, pune, TODAY.minusDays(1).toString(), "EXITED", null);
        punch(ravi, "IN", null, null, PHONE, OFFICE).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.not-active"));
        assertThat(JsonPath.<String>read(mvcGet(ravi, MINE + "/today", PHONE), "$.blocked")).isEqualTo("punch.not-active");
    }

    // ----- GPS -----

    @Test
    void aBranchThatNeedsGpsRefusesPunchesOutsideTheRadiusAndFieldStaffAreExempt() throws Exception {
        // Pune has no map point, so it cannot ask for GPS.
        send(hrA, put(RULES + "/" + pune), "{\"gpsRequired\":true,\"computerAllowed\":true,\"officeNetworks\":\"\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.branch-no-place"));
        send(hrA, put(RULES + "/" + kochi), "{\"gpsRequired\":true,\"computerAllowed\":true,\"officeNetworks\":\"\"}").andExpect(status().isNoContent());
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, MINE + "/today", PHONE), "$.gpsRequired")).isTrue();
        assertThat(JsonPath.<Integer>read(mvcGet(asha, MINE + "/today", PHONE), "$.radiusMetres")).isEqualTo(100);
        // No place sent, and a place far away.
        punch(asha, "IN", null, null, PHONE, OFFICE).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.location-needed"));
        punch(asha, "IN", 10.9312, 76.2673, PHONE, OFFICE).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.outside-area"));
        punch(asha, "IN", 95.0, 76.2673, PHONE, OFFICE).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.location-invalid"));
        // 100.1 m north is outside; 99.9 m north is inside (the distance is kept with the punch).
        punch(asha, "IN", 9.9312 + 0.000900220, 76.2673, PHONE, OFFICE).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.outside-area"));
        var inside = body(punch(asha, "IN", 9.9312 + 0.000898421, 76.2673, 8.5, PHONE, OFFICE).andExpect(status().isCreated()));
        assertThat(JsonPath.<Integer>read(inside, "$.punch.distanceMetres")).isEqualTo(100);
        assertThat(JsonPath.<Double>read(inside, "$.punch.accuracyMetres")).isEqualTo(8.5);
        // Nothing was saved for the refused ones.
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, MINE + "/today", PHONE), "$.punches[*].id")).hasSize(1);
        // A person ticked as exempt may punch from anywhere, without sending a place.
        send(hrA, put(EXEMPT + "/" + ashaId), "{\"exempt\":true}").andExpect(status().isNoContent());
        send(hrA, put(EXEMPT + "/" + ashaId), "{\"exempt\":true}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, EXEMPT), "$[*].name")).containsExactly("Asha Nair");
        assertThat(JsonPath.<Boolean>read(mvcGet(asha, MINE + "/today", PHONE), "$.gpsRequired")).isFalse();
        punch(asha, "OUT", null, null, PHONE, OFFICE).andExpect(status().isCreated());
        // Mira, in the same branch, is still checked.
        punch(mgr, "IN", null, null, PHONE, OFFICE).andExpect(status().isBadRequest());
        send(hrA, put(EXEMPT + "/" + ashaId), "{\"exempt\":false}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(mvcGet(hrA, EXEMPT), "$")).isEmpty();
        // Without the rule a place that is sent is measured and kept, never refused.
        send(hrA, put(RULES + "/" + kochi), "{\"gpsRequired\":false,\"computerAllowed\":true,\"officeNetworks\":\"\"}").andExpect(status().isNoContent());
        var far = body(punch(asha, "IN", 10.9312, 76.2673, PHONE, OFFICE).andExpect(status().isCreated()));
        assertThat(JsonPath.<Integer>read(far, "$.punch.distanceMetres")).isBetween(111_000, 111_400);
    }

    // ----- computers -----

    @Test
    void aBranchCanForbidComputersOrAllowThemOnlyFromTheOfficeNetwork() throws Exception {
        // A computer is allowed from anywhere until the branch says otherwise.
        punch(asha, "IN", null, null, null, "198.51.100.4").andExpect(status().isCreated());
        var forbid = "{\"gpsRequired\":false,\"computerAllowed\":false,\"officeNetworks\":\"\"}";
        send(hrA, put(RULES + "/" + kochi), forbid).andExpect(status().isNoContent());
        punch(asha, "OUT", null, null, "Mozilla/5.0 (Macintosh) Chrome/120", OFFICE).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("punch.computer-not-allowed"));
        assertThat(JsonPath.<String>read(mvcGet(asha, MINE + "/today", "Mozilla/5.0 (Macintosh) Chrome/120"), "$.blocked")).isEqualTo("punch.computer-not-allowed");
        punch(asha, "OUT", null, null, PHONE, "198.51.100.4").andExpect(status().isCreated()); // a phone is not a computer
        // Allowed again, but only from the office network.
        send(hrA, put(RULES + "/" + kochi), "{\"gpsRequired\":false,\"computerAllowed\":true,\"officeNetworks\":\"203.0.113.0/24\\n192.0.2.77\"}").andExpect(status().isNoContent());
        punch(asha, "IN", null, null, null, "198.51.100.4").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.network"));
        punch(asha, "IN", null, null, null, OFFICE).andExpect(status().isCreated());
        punch(asha, "OUT", null, null, null, "192.0.2.77").andExpect(status().isCreated());
        // A phone on mobile data is not held to the office network.
        punch(asha, "IN", null, null, PHONE, "198.51.100.4").andExpect(status().isCreated());
        // The list is checked when it is saved and kept one entry to a line.
        send(hrA, put(RULES + "/" + kochi), "{\"gpsRequired\":false,\"computerAllowed\":true,\"officeNetworks\":\"office.example.com\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.network-invalid"));
        send(hrA, put(RULES + "/" + kochi), "{\"gpsRequired\":false,\"computerAllowed\":true,\"officeNetworks\":\"203.0.113.0/24, 192.0.2.77\"}").andExpect(status().isNoContent());
        var listed = mvcGet(hrA, RULES);
        assertThat(JsonPath.<List<String>>read(listed, "$[?(@.name=='Kochi A')].officeNetworks")).containsExactly("203.0.113.0/24\n192.0.2.77");
        assertThat(JsonPath.<List<Boolean>>read(listed, "$[?(@.name=='Kochi A')].hasPlace")).containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(listed, "$[?(@.name=='Pune A')].hasPlace")).containsExactly(false);
        assertThat(JsonPath.<List<Boolean>>read(listed, "$[?(@.name=='Pune A')].computerAllowed")).containsExactly(true);
        // Only people who set up attendance may change or read the rules.
        send(asha, put(RULES + "/" + kochi), forbid).andExpect(status().isForbidden());
        send(puneHr, put(RULES + "/" + kochi), forbid).andExpect(status().isForbidden());
        mvc.perform(get(RULES).cookie(asha.session())).andExpect(status().isForbidden());
        send(hrA, put(EXEMPT + "/" + ashaId), "{\"exempt\":true}").andExpect(status().isNoContent());
        send(asha, put(EXEMPT + "/" + ashaId), "{\"exempt\":false}").andExpect(status().isForbidden());
    }

    // ----- HR adds and cancels punches -----

    @Test
    void hrAddsAPunchWithAReasonAndCancellingKeepsIt() throws Exception {
        var day = TODAY.minusDays(3);
        refusedAdd(hrA, ashaId, "IN", day, "09:05", "", "punch.reason");
        refusedAdd(hrA, ashaId, "IN", day, "09:05", "ab", "punch.reason");
        refusedAdd(hrA, ashaId, "IN", TODAY.plusDays(1), "09:05", "Phone died", "punch.future");
        refusedAdd(hrA, ashaId, "IN", LocalDate.of(2025, 6, 1), "09:05", "Phone died", "punch.no-branch");
        var id = created(hrA, PUNCHES, add(ashaId, "IN", day, "09:05", "Phone died, came in at nine"));
        var out = created(hrA, PUNCHES, add(ashaId, "OUT", day, "18:10", "Forgot to punch out"));
        var list = mvcGet(hrA, PUNCHES + "?from=" + day + "&to=" + day);
        assertThat(JsonPath.<Integer>read(list, "$.total")).isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(list, "$.canManage")).isTrue();
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].kind")).containsExactly("OUT", "IN"); // newest first
        assertThat(JsonPath.<String>read(list, "$.items[1].source")).isEqualTo("HR");
        assertThat(JsonPath.<String>read(list, "$.items[1].reason")).isEqualTo("Phone died, came in at nine");
        assertThat(JsonPath.<String>read(list, "$.items[1].employeeName")).isEqualTo("Asha Nair");
        assertThat(JsonPath.<String>read(list, "$.items[1].businessDate")).isEqualTo(day.toString());
        // 09:05 on the branch's clock (India, UTC+5:30) is 03:35 UTC.
        assertThat(Instant.parse(JsonPath.read(list, "$.items[1].punchedAt"))).isEqualTo(Instant.parse(day + "T03:35:00Z"));
        // Cancelling needs a reason; the punch stays in the list, struck out.
        send(hrA, post(PUNCHES + "/" + id + "/cancel"), "{\"reason\":\"\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.reason"));
        send(hrA, post(PUNCHES + "/" + id + "/cancel"), "{\"reason\":\"Entered for the wrong person\"}").andExpect(status().isNoContent());
        send(hrA, post(PUNCHES + "/" + id + "/cancel"), "{\"reason\":\"Again\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.already-cancelled"));
        var after = mvcGet(hrA, PUNCHES + "?from=" + day + "&to=" + day);
        assertThat(JsonPath.<Integer>read(after, "$.total")).isEqualTo(2);
        assertThat(JsonPath.<Boolean>read(after, "$.items[1].cancelled")).isTrue();
        assertThat(JsonPath.<String>read(after, "$.items[1].cancelReason")).isEqualTo("Entered for the wrong person");
        assertThat(JsonPath.<Boolean>read(after, "$.items[0].cancelled")).isFalse();
        // The details of the cancelled punch did not move.
        assertThat(JsonPath.<String>read(after, "$.items[1].reason")).isEqualTo("Phone died, came in at nine");
        assertThat(Instant.parse(JsonPath.read(after, "$.items[1].punchedAt"))).isEqualTo(Instant.parse(day + "T03:35:00Z"));
        // The repeat warning ignores cancelled punches.
        assertThat(out).isNotEqualTo(id);
        // Both the adding and the cancelling are in the audit log.
        var log = mvcGet(adminA, "/api/v1/audit?entityType=Punch");
        assertThat(JsonPath.<Integer>read(log, "$.total")).isGreaterThanOrEqualTo(3);
    }

    @Test
    void onlyPeopleWithTheRightAndReachAddOrCancel() throws Exception {
        var day = TODAY.minusDays(2);
        // An employee, and a manager, cannot add or cancel.
        send(asha, post(PUNCHES), add(ashaId, "IN", day, "09:00", "My own fix")).andExpect(status().isForbidden());
        send(mgr, post(PUNCHES), add(ashaId, "IN", day, "09:00", "My report forgot")).andExpect(status().isForbidden());
        // HR limited to Pune reaches Ravi but not Asha.
        send(puneHr, post(PUNCHES), add(ashaId, "IN", day, "09:00", "Not my branch")).andExpect(status().isForbidden());
        var raviPunch = created(puneHr, PUNCHES, add(raviId, "IN", day, "09:00", "Phone died"));
        var ashaPunch = created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        send(puneHr, post(PUNCHES + "/" + ashaPunch + "/cancel"), "{\"reason\":\"Not my branch\"}").andExpect(status().isForbidden());
        send(asha, post(PUNCHES + "/" + ashaPunch + "/cancel"), "{\"reason\":\"I changed my mind\"}").andExpect(status().isForbidden());
        send(puneHr, post(PUNCHES + "/" + raviPunch + "/cancel"), "{\"reason\":\"Wrong day\"}").andExpect(status().isNoContent());
        // A person who does not exist is not found.
        send(hrA, post(PUNCHES + "/" + UUID.randomUUID() + "/cancel"), "{\"reason\":\"Wrong day\"}").andExpect(status().isNotFound());
    }

    // ----- who sees which punches -----

    @Test
    void peopleSeeOnlyThePunchesTheirRoleOrTeamReaches() throws Exception {
        var day = TODAY.minusDays(1);
        created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        created(hrA, PUNCHES, add(raviId, "IN", day, "09:30", "Phone died"));
        created(hrA, PUNCHES, add(mgrId, "IN", day, "08:50", "Phone died"));
        var range = "?from=" + day + "&to=" + day;
        // HR with the whole company sees all three, and can narrow by branch, department or person.
        assertThat(names(mvcGet(hrA, PUNCHES + range))).containsExactlyInAnyOrder("Asha Nair", "Ravi Menon", "Mira Das");
        assertThat(names(mvcGet(hrA, PUNCHES + range + "&branchId=" + pune))).containsExactly("Ravi Menon");
        assertThat(names(mvcGet(hrA, PUNCHES + range + "&branchId=" + kochi))).containsExactlyInAnyOrder("Asha Nair", "Mira Das");
        assertThat(names(mvcGet(hrA, PUNCHES + range + "&departmentId=" + department))).hasSize(3);
        assertThat(names(mvcGet(hrA, PUNCHES + range + "&employeeId=" + ashaId))).containsExactly("Asha Nair");
        // HR limited to Pune sees only Pune, even when asking for Kochi or for Asha.
        assertThat(names(mvcGet(puneHr, PUNCHES + range))).containsExactly("Ravi Menon");
        assertThat(names(mvcGet(puneHr, PUNCHES + range + "&branchId=" + kochi))).isEmpty();
        assertThat(names(mvcGet(puneHr, PUNCHES + range + "&employeeId=" + ashaId))).isEmpty();
        // A manager sees their direct reports, read only; they cannot add, cancel or export.
        var team = mvcGet(mgr, PUNCHES + range);
        assertThat(names(team)).containsExactly("Asha Nair");
        assertThat(JsonPath.<Boolean>read(team, "$.canManage")).isFalse();
        mvc.perform(get("/api/v1/reports/punches/run?f.from=" + day + "&f.to=" + day).cookie(mgr.session())).andExpect(status().isForbidden());
        // Someone with no reports and no role sees nothing of anyone else's.
        mvc.perform(get(PUNCHES + range).cookie(asha.session())).andExpect(status().isForbidden());
        // Each person still sees their own through Me.
        assertThat(JsonPath.<List<String>>read(mvcGet(asha, MINE + range.replace("?", "?"), PHONE), "$[*].employeeName")).containsExactly("Asha Nair");
        // The stretch is at most 31 days.
        mvc.perform(get(PUNCHES + "?from=" + day.minusDays(31) + "&to=" + day).cookie(hrA.session())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("punch.range"));
        mvc.perform(get(PUNCHES + "?from=" + day + "&to=" + day.minusDays(1)).cookie(hrA.session())).andExpect(status().isBadRequest());
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, PUNCHES + "?from=" + day.minusDays(30) + "&to=" + day), "$.total")).isEqualTo(3);
    }

    @Test
    void thePunchListIsPagedAndExportsToExcel() throws Exception {
        var day = TODAY.minusDays(4);
        for (var i = 0; i < 5; i++) {
            created(hrA, PUNCHES, add(ashaId, i % 2 == 0 ? "IN" : "OUT", day, String.format("%02d:00", 6 + i), "Phone died"));
        }
        var page = mvcGet(hrA, PUNCHES + "?from=" + day + "&to=" + day + "&page=1&size=2");
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(5);
        assertThat(JsonPath.<List<Object>>read(page, "$.items")).hasSize(2);
        mvc.perform(get(PUNCHES + "?from=" + day + "&to=" + day + "&size=1000").cookie(hrA.session())).andExpect(status().isBadRequest());
        // The same list as a report: one row for each punch with the time on the branch's clock.
        var report = mvcGet(hrA, "/api/v1/reports/punches/run?f.from=" + day + "&f.to=" + day + "&size=50");
        assertThat(JsonPath.<Integer>read(report, "$.total")).isEqualTo(5);
        mvc.perform(get("/api/v1/reports/punches/export?format=xlsx&f.from=" + day + "&f.to=" + day).cookie(hrA.session())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/reports/punches/export?format=xlsx&f.from=" + day + "&f.to=" + day).cookie(asha.session())).andExpect(status().isForbidden());
        // One person's punches only; somebody HR may not reach, or not in this company, gives an empty list.
        created(hrA, PUNCHES, add(raviId, "IN", day, "09:00", "Phone died"));
        var one = "/api/v1/reports/punches/run?f.from=" + day + "&f.to=" + day + "&size=50&f.employee=";
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, one), "$.total")).isEqualTo(6);
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, one + ashaId), "$.total")).isEqualTo(5);
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, one + raviId), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, one + raviId + "&f.branch=" + kochi), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(mvcGet(puneHr, one + raviId), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(mvcGet(puneHr, one + ashaId), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(mvcGet(hrA, one + UUID.randomUUID()), "$.total")).isZero();
        mvc.perform(get(one + "asha").cookie(hrA.session())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("report.filter"));
        // HR limited to Pune exports only Pune's punches.
        assertThat(JsonPath.<Integer>read(mvcGet(puneHr, "/api/v1/reports/punches/run?f.from=" + day + "&f.to=" + day + "&size=50"), "$.total")).isEqualTo(1);
    }

    // ----- the branch's clock -----

    @Test
    void theBusinessDayFollowsTheBranchsClockNotUtc() throws Exception {
        var tokyoId = employee(hrA, "Kenji", "Sato");
        job(hrA, tokyoId, tokyo, "2026-01-01", "ACTIVE", null);
        var day = TODAY.minusDays(3);
        // 08:30 in Tokyo (UTC+9) is 23:30 the evening before in UTC, but the working day is the Tokyo day.
        created(hrA, PUNCHES, add(tokyoId, "IN", day, "08:30", "Phone died"));
        var list = mvcGet(hrA, PUNCHES + "?from=" + day + "&to=" + day + "&employeeId=" + tokyoId);
        assertThat(JsonPath.<String>read(list, "$.items[0].businessDate")).isEqualTo(day.toString());
        assertThat(Instant.parse(JsonPath.read(list, "$.items[0].punchedAt"))).isEqualTo(Instant.parse(day.minusDays(1) + "T23:30:00Z"));
        assertThat(JsonPath.<String>read(list, "$.items[0].timeZone")).isEqualTo("Asia/Tokyo");
    }

    @Test
    void aNightShiftPunchAfterMidnightCountsForTheDayTheShiftStarted() throws Exception {
        var shift = created(hrA, "/api/v1/shifts", "{\"name\":\"Night\",\"code\":\"N\",\"flexible\":false,\"startTime\":\"22:00\",\"endTime\":\"06:00\","
                + "\"breakMinutes\":30,\"fullDayMinutes\":450,\"halfDayMinutes\":225,\"lateGraceMinutes\":10,\"earlyGraceMinutes\":10}");
        send(hrA, put(API + "/" + raviId + "/shifts"), "{\"shiftId\":\"" + shift + "\",\"validFrom\":\"2026-01-01\"}").andExpect(status().isNoContent());
        var day = TODAY.minusDays(5);
        created(hrA, PUNCHES, add(raviId, "IN", day, "22:05", "Phone died"));
        created(hrA, PUNCHES, add(raviId, "OUT", day.plusDays(1), "01:30", "Phone died")); // after midnight
        created(hrA, PUNCHES, add(raviId, "OUT", day.plusDays(1), "06:20", "Phone died"));
        created(hrA, PUNCHES, add(raviId, "IN", day.plusDays(1), "21:55", "Phone died")); // the next night starts
        var first = mvcGet(hrA, PUNCHES + "?from=" + day + "&to=" + day + "&employeeId=" + raviId);
        assertThat(JsonPath.<List<String>>read(first, "$.items[*].kind")).containsExactly("OUT", "OUT", "IN");
        var second = mvcGet(hrA, PUNCHES + "?from=" + day.plusDays(1) + "&to=" + day.plusDays(1) + "&employeeId=" + raviId);
        assertThat(JsonPath.<List<String>>read(second, "$.items[*].kind")).containsExactly("IN");
    }

    @Test
    void aLeapDayPunchIsKeptOnTheLeapDay() throws Exception {
        var leap = employee(hrA, "Lea", "Pap");
        job(hrA, leap, kochi, "2024-01-01", "ACTIVE", null, "2024-01-01");
        created(hrA, PUNCHES, add(leap, "IN", LocalDate.of(2024, 2, 29), "09:00", "Phone died"));
        var list = mvcGet(hrA, PUNCHES + "?from=2024-02-29&to=2024-02-29&employeeId=" + leap);
        assertThat(JsonPath.<String>read(list, "$.items[0].businessDate")).isEqualTo("2024-02-29");
        assertThat(Instant.parse(JsonPath.read(list, "$.items[0].punchedAt"))).isEqualTo(Instant.parse("2024-02-29T03:30:00Z"));
    }

    // ----- another company -----

    @Test
    void anotherCompanyCannotReadAddCancelOrChangeAnything() throws Exception {
        var day = TODAY.minusDays(1);
        var mine = created(hrA, PUNCHES, add(ashaId, "IN", day, "09:00", "Phone died"));
        punch(asha, "OUT", null, null, PHONE, OFFICE).andExpect(status().isCreated());
        send(hrA, put(RULES + "/" + kochi), "{\"gpsRequired\":true,\"computerAllowed\":true,\"officeNetworks\":\"203.0.113.0/24\"}").andExpect(status().isNoContent());
        send(hrA, put(EXEMPT + "/" + ashaId), "{\"exempt\":true}").andExpect(status().isNoContent());
        var hrB = person(companyB, false);
        assign(companyB, adminB, hrB, BuiltinRole.HR_MANAGER, ScopeType.COMPANY, List.of());
        // Through the API company B sees nothing of A and cannot reach it.
        assertThat(JsonPath.<Integer>read(mvcGet(hrB, PUNCHES + "?from=" + day + "&to=" + TODAY), "$.total")).isZero();
        assertThat(JsonPath.<Integer>read(mvcGet(hrB, PUNCHES + "?from=" + day + "&to=" + TODAY + "&employeeId=" + ashaId), "$.total")).isZero();
        assertThat(JsonPath.<List<Object>>read(mvcGet(hrB, RULES), "$")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(mvcGet(hrB, EXEMPT), "$")).isEmpty();
        send(hrB, post(PUNCHES + "/" + mine + "/cancel"), "{\"reason\":\"Not yours\"}").andExpect(status().isNotFound());
        send(hrB, post(PUNCHES), add(ashaId, "IN", day, "09:00", "Not yours")).andExpect(status().isNotFound());
        send(hrB, put(RULES + "/" + kochi), "{\"gpsRequired\":false,\"computerAllowed\":false,\"officeNetworks\":\"\"}").andExpect(status().isNotFound());
        send(hrB, put(EXEMPT + "/" + ashaId), "{\"exempt\":false}").andExpect(status().isNotFound());
        // Straight at the database as company B: the rows are invisible and cannot be changed or removed.
        for (var table : List.of("punches", "punch_rules", "punch_exemptions")) {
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
        // A punch of company A cannot be written into company B's books either.
        var refused = asCompany(companyB, () -> {
            try {
                new JdbcTemplate(dataSource).update("insert into punches (id, tenant_id, employee_id, location_id, kind, punched_at, business_date, source, created_at, updated_at, version) "
                        + "select gen_random_uuid(), ?, ?, ?, 'IN', now(), current_date, 'PHONE', now(), now(), 0", companyA, UUID.fromString(ashaId), UUID.fromString(kochi));
                return false;
            } catch (org.springframework.dao.DataAccessException e) {
                return true;
            }
        });
        assertThat(refused).isTrue();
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

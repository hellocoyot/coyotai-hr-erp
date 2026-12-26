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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What the leave tests share: a company with a manager, an HR manager and Asha, a clock that the test moves, and short
 * ways to ask, approve and look. The clock stands at noon in Kochi on Monday 2 November 2026; Sunday is the weekly off.
 */
@org.springframework.context.annotation.Import(LeaveApiSupport.Clocks.class)
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=leave-requests")
abstract class LeaveApiSupport extends IntegrationTest {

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
    static final String LEAVE = "/api/v1/me/leave";
    static final String APPROVALS = "/api/v1/approvals/";
    static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final byte[] PDF = "%PDF-1.7 certificate".getBytes();

    @Autowired TestClock clock;
    @Autowired MockMvc mvc;
    @Autowired CompanyService companies;
    @Autowired UserRepository users;
    @Autowired EmployeeRepository employees;
    @Autowired PasswordEncoder encoder;
    @Autowired TransactionTemplate transaction;
    @Autowired AttendanceBatch batch;
    @Autowired javax.sql.DataSource dataSource;
    @Autowired ai.coyot.hr.access.application.RoleService roleService;
    @Autowired ai.coyot.hr.platform.application.PlatformCompanyService platform;
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired ai.coyot.hr.leave.infrastructure.LeaveRequestRepository requestRows;
    @Autowired ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository dayRows;
    @Autowired ai.coyot.hr.leave.infrastructure.LeaveCancellationRepository cancellationRows;
    @Autowired ai.coyot.hr.leave.infrastructure.LeaveBalanceLineRepository lineRows;
    @Autowired ai.coyot.hr.leave.infrastructure.LeaveOpeningRepository openingRows;
    @Autowired ai.coyot.hr.leave.infrastructure.LeavePayoutRepository payoutRows;

    UUID company;
    Person admin;
    Person asha;
    Person mgr;
    Person hr;
    String entity;
    String kochi;
    String department;
    String nurse;
    String permanent;
    String ashaId;
    String mgrId;
    String policy;
    String casual;

    @BeforeEach
    void setUp() throws Exception {
        clock.now = MONDAY.atTime(12, 0).atZone(INDIA).toInstant();
        company = companies.createCompany("Leave " + UUID.randomUUID(), null);
        admin = person(true);
        asha = person(false);
        mgr = person(false);
        hr = person(false);
        TenantContext.runAs(new TenantContext.Scope(admin.id(), company, Set.of(ai.coyot.hr.tenancy.application.Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(hr.id()).orElseThrow(),
                    List.of(new ai.coyot.hr.access.application.RoleService.Assignment(ai.coyot.hr.access.domain.BuiltinRole.HR_MANAGER, null,
                            ai.coyot.hr.access.domain.ScopeType.COMPANY, List.of())));
            return null;
        });
        entity = entity("Leave Pvt");
        department = created(ORG + "/departments", "{\"name\":\"Care\"}");
        nurse = created(ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        permanent = JsonPath.<List<String>>read(read(admin, ORG + "/lists/employment_types"),
                "$.items[?(@.name=='Permanent')].id").get(0);
        kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, 480, 240);
        mgrId = employee("Mira");
        ashaId = employee("Asha");
        job(mgrId, kochi, "2026-01-01", "ACTIVE", null);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        link(mgrId, mgr);
        link(ashaId, asha);
        policy = created("/api/v1/leave-policies", "{\"name\":\"Office\",\"legalEntityId\":\"" + entity
                + "\",\"start\":\"EMPTY\",\"validFrom\":\"2026-01-01\"}");
        casual = type("Casual leave");
        rule(casual, "MONTHLY", "12", "");
    }

    // ----- helpers of this test -----

    static String leaveOf(String employeeId) {
        return "/api/v1/employees/" + employeeId + "/leave";
    }

    static String opening(String date, String days) {
        return "{\"date\":\"" + date + "\",\"days\":" + days + "}";
    }

    static String wish(String yearStart, String days) {
        return "{\"yearStart\":\"" + yearStart + "\",\"days\":" + days + "}";
    }

    /** What HR sees of the year end of one kind of leave of Asha; null when there is nothing to see. */
    Map<String, Object> yearEnd(String name) throws Exception {
        return JsonPath.<List<Map<String, Map<String, Object>>>>read(read(hr, leaveOf(ashaId)), "$.kinds[?(@.kind.name=='" + name + "')]").getFirst().get("yearEnd");
    }

    /** The lines the year end wrote for Asha in a leave year, added up by kind; those that came to nothing are left out. */
    Map<String, Double> closing(String name, int year) throws Exception {
        var typeId = UUID.fromString(type(name));
        var out = new java.util.TreeMap<String, Double>();
        inCompany(company, () -> lineRows.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(UUID.fromString(ashaId), typeId,
                LocalDate.of(year, 1, 1))).stream().filter(l -> l.getKind().ofYearEnd())
                .forEach(l -> out.merge(l.getKind().name(), l.getDays().doubleValue(), Double::sum));
        out.values().removeIf(d -> d == 0);
        return out;
    }

    static String adjustment(String type, String days, String reason) {
        return "{\"leaveTypeId\":\"" + type + "\",\"days\":" + days + ",\"reason\":\"" + reason + "\"}";
    }

    static String caseDays(String type, String days, String from) {
        return "{\"leaveTypeId\":\"" + type + "\",\"days\":" + days + ",\"from\":\"" + from + "\",\"reason\":\"First child\"}";
    }

    static String entry(String ask, boolean breakLimits) {
        return "{\"leave\":" + ask + ",\"breakLimits\":" + breakLimits + "}";
    }

    String entered(String ask, boolean breakLimits) throws Exception {
        return JsonPath.read(send(hr, post(leaveOf(ashaId) + "/requests"), entry(ask, breakLimits)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id");
    }

    String hrPreview(String employeeId, String body) throws Exception {
        return send(hr, post(leaveOf(employeeId) + "/preview"), body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    int total(Person who, String path) throws Exception {
        return JsonPath.read(read(who, path), "$.total");
    }

    int told(Person who, String type) {
        return asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from notifications where user_id = ? and type = ?", Integer.class, who.id(), type)));
    }

    void give(Person who, ai.coyot.hr.access.domain.BuiltinRole role, ai.coyot.hr.access.domain.ScopeType scope, List<UUID> where) {
        TenantContext.runAs(new TenantContext.Scope(admin.id(), company, Set.of(ai.coyot.hr.tenancy.application.Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(),
                    List.of(new ai.coyot.hr.access.application.RoleService.Assignment(role, null, scope, where)));
            return null;
        });
    }

    String number(String employeeId) {
        return asCompany(() -> employees.findById(UUID.fromString(employeeId)).orElseThrow().getEmployeeNumber());
    }

    static byte[] sheet(String[]... rows) throws java.io.IOException {
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(); var out = new java.io.ByteArrayOutputStream()) {
            var sheet = book.createSheet();
            var head = List.of("Employee number", "Leave type", "As at date", "Days left");
            for (var i = 0; i <= rows.length; i++) {
                var row = sheet.createRow(i);
                for (var c = 0; c < 4; c++) {
                    row.createCell(c).setCellValue(i == 0 ? head.get(c) : rows[i - 1][c]);
                }
            }
            book.write(out);
            return out.toByteArray();
        }
    }

    String checked(byte[] file) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/imports/leave-openings/check")
                .file(new MockMultipartFile("file", "openings.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file))
                .cookie(hr.session()).with(csrf())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    void at(LocalDate date, int hour) {
        // The hourly job has run every day until then.
        for (var day = clock.now.atZone(INDIA).toLocalDate(); !day.isAfter(date); day = day.plusDays(1)) {
            clock.now = day.atTime(hour, 0).atZone(INDIA).toInstant();
            asCompany(batch::calculateClosedDays);
        }
    }

    String type(String name) throws Exception {
        return JsonPath.<List<String>>read(read(admin, "/api/v1/leave-types"), "$[?(@.name=='" + name + "')].id").getFirst();
    }

    /** Puts a kind of leave in the policy from 1 January; {@code more} overrides fields (the last one wins). */
    void rule(String type, String credit, String days, String more) throws Exception {
        rule(type, credit, days, more, "2026-01-01");
    }

    void rule(String type, String credit, String days, String more, String from) throws Exception {
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/leave-policies/" + policy), "$.policy.version");
        send(admin, put("/api/v1/leave-policies/" + policy + "/rules/" + type), "{\"included\":true,\"validFrom\":\"" + from + "\",\"version\":" + version
                + ",\"rule\":{\"credit\":\"" + credit + "\",\"days\":" + days + ",\"usable\":\"FIRST_DAY\",\"minDays\":0.5,\"halfDays\":true"
                + ",\"noticeDays\":0,\"lateDays\":0,\"offsCount\":false,\"belowZeroDays\":0,\"carryDays\":0,\"encashRest\":false,\"encashOnExit\":false"
                + more + "}}").andExpect(status().isNoContent());
    }

    static String ask(String type, String from, String to) {
        return "{\"leaveTypeId\":\"" + type + "\",\"from\":\"" + from + "\",\"to\":\"" + to
                + "\",\"fromPart\":\"FULL\",\"toPart\":\"FULL\",\"reason\":\"Family\"}";
    }

    static String half(String type, String day, String part) {
        return ask(type, day, day).replace("FULL", part);
    }

    static String cancel(String from, String to) {
        return "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"reason\":\"Plans changed\"}";
    }

    String asked(String body) throws Exception {
        return askedBy(asha, body);
    }

    String askedBy(Person who, String body) throws Exception {
        return JsonPath.read(send(who, post(LEAVE + "/requests"), body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
    }

    String takes(String body) throws Exception {
        var id = asked(body);
        approveAll((String) request(id).get("approvalRequestId"));
        return id;
    }

    String taken(String from, String to) throws Exception {
        return takes(ask(casual, from, to));
    }

    void approveAll(String approval) throws Exception {
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        approve(hr, approval).andExpect(status().is2xxSuccessful());
    }

    ResultActions approve(Person who, String approval) throws Exception {
        return send(who, post(APPROVALS + approval + "/approve"), "{}");
    }

    boolean cancelled(String id, String from, String to) throws Exception {
        return JsonPath.read(send(asha, post(LEAVE + "/requests/" + id + "/cancel"), cancel(from, to)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.done");
    }

    String preview(String body) throws Exception {
        return send(asha, post(LEAVE + "/preview"), body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    void fine(String body, double days) throws Exception {
        var text = preview(body);
        assertThat(JsonPath.<Map<String, Object>>read(text, "$").get("problem")).as(text).isNull();
        assertThat(JsonPath.<Double>read(text, "$.days")).isEqualTo(days);
    }

    void problem(String body, String code, String... items) throws Exception {
        var text = preview(body);
        assertThat(JsonPath.<Map<String, Object>>read(text, "$").get("problem")).as(text).isEqualTo(code);
        if (items.length > 0) {
            assertThat(JsonPath.<List<String>>read(text, "$.problemItems")).containsExactly(items);
        }
    }

    Map<String, Object> kind(String name) throws Exception {
        return JsonPath.<List<Map<String, Object>>>read(read(asha, LEAVE + "/kinds"), "$[?(@.name=='" + name + "')].balance").getFirst();
    }

    List<Map<String, Object>> lines(String name) throws Exception {
        return JsonPath.read(read(asha, LEAVE + "/kinds/" + type(name) + "/lines"), "$");
    }

    Map<String, Object> request(String id) throws Exception {
        return JsonPath.<List<Map<String, Object>>>read(read(asha, LEAVE + "/requests"), "$[?(@.id=='" + id + "')]").getFirst();
    }

    List<String> inbox(Person who) throws Exception {
        return JsonPath.read(read(who, "/api/v1/approvals/inbox"), "$.items[*].id");
    }

    String statusOf(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.status");
    }

    String totals(String from, String to) throws Exception {
        return read(admin, "/api/v1/attendance/totals?from=" + from + "&to=" + to);
    }

    void punches(String date, String in, String out) throws Exception {
        hrPunch(ashaId, "IN", LocalDate.parse(date), in);
        hrPunch(ashaId, "OUT", LocalDate.parse(date), out);
    }

    String calendar;
    String calendarYear;

    void holiday(String date) throws Exception {
        if (!date.substring(0, 4).equals(calendarYear)) {
            calendarYear = date.substring(0, 4);
            calendar = created("/api/v1/holiday-calendars", "{\"name\":\"Kochi\",\"year\":" + calendarYear + ",\"optionalLimit\":0}");
            send(admin, put("/api/v1/holiday-calendars/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        }
        created("/api/v1/holiday-calendars/" + calendar + "/holidays", "{\"date\":\"" + date + "\",\"name\":\"Founders day\",\"optional\":false}");
    }

    ResultActions upload(String id, byte[] bytes) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(LEAVE + "/requests/" + id + "/document")
                .file(new MockMultipartFile("file", "certificate.pdf", "application/pdf", bytes)).cookie(asha.session()).with(csrf()));
    }

    void refused(Person who, MockHttpServletRequestBuilder request, String body, String code) throws Exception {
        send(who, request, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    /** Runs the credit job for this company, as the scheduler does, and returns how many lines it added. */
    int creditJob() throws Exception {
        var balances = context.getBean("leaveBalances");
        var run = balances.getClass().getDeclaredMethod("creditEveryone");
        run.setAccessible(true);
        return asCompany(() -> {
            try {
                return (Integer) run.invoke(balances);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    <T> T inCompany(UUID which, java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, which), () -> transaction.execute(tx -> work.get()));
    }

    void everyHour(LocalDateTime from, LocalDateTime to, ZoneId zone) {
        for (var at = from; !at.isAfter(to); at = at.plusHours(1)) {
            clock.now = at.atZone(zone).toInstant();
            asCompany(batch::calculateClosedDays);
        }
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

    ResultActions lock(String month) throws Exception {
        return send(admin, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entity + "\",\"month\":\"" + month + "\"}");
    }

    String entity(String name) throws Exception {
        return created(ORG + "/legal-entities", "{\"name\":\"" + name + "\",\"countryCode\":\"IN\",\"currency\":\"INR\","
                + "\"fiscalYearStartMonth\":4,\"registrations\":{\"PAN\":\"AAAAA0000A\",\"TAN\":\"\"}}");
    }

    String branch(String name, ZoneId zone, String legalEntity) throws Exception {
        return created(ORG + "/branches", "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + legalEntity + "\",\"timeZone\":\""
                + zone + "\",\"weeklyOffs\":[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}],\"weeklyOffsFrom\":\"2026-01-01\"}");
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

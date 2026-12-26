package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
 * Step 2.6, part 1: balances, asking for leave, the decision, cancelling, and leave in attendance and the month lock.
 * The clock stands at noon in Kochi on Monday 2 November 2026 until a test moves it; Sunday is the weekly off.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=leave-requests")
class LeaveRequestsApiTest extends IntegrationTest {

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

    // ----- balances -----

    @Test
    void creditsComeOnceAndCorrectThemselvesWhenTheRuleChanges() throws Exception {
        var kind = kind("Casual leave");
        assertThat(kind.get("available")).isEqualTo(11.0);
        assertThat(kind.get("credited")).isEqualTo(11.0);
        assertThat(kind.get("toCome")).isEqualTo(1.0);
        assertThat(creditJob()).as("the job adds what the screen did not").isEqualTo(11); // only Mira's
        assertThat(creditJob()).isZero();
        assertThat(lines("Casual leave")).hasSize(11);
        // Two months without the job, one day after the credit of December.
        at(MONDAY.plusMonths(1).withDayOfMonth(1), 12);
        assertThat(creditJob()).isEqualTo(2);
        assertThat(kind("Casual leave").get("available")).isEqualTo(12.0);
        // From 1 October 2 days a month: the difference is added as new lines, nothing is rewritten.
        rule(casual, "MONTHLY", "24", "", "2026-10-01");
        assertThat(kind("Casual leave").get("available")).isEqualTo(15.0);
        assertThat(lines("Casual leave")).hasSize(15);
        assertThatThrownBy(() -> asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).update("update leave_balance_lines set days = 9"))))
                .hasStackTraceContaining("permission denied");
        assertThatThrownBy(() -> asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).update("delete from leave_balance_lines"))))
                .hasStackTraceContaining("permission denied");
    }

    @Test
    void theNewLeaveYearStartsWithItsOwnCredits() throws Exception {
        kind("Casual leave");
        at(LocalDate.of(2027, 1, 1), 1);
        var kind = kind("Casual leave");
        assertThat(kind.get("yearStart")).isEqualTo("2027-01-01");
        assertThat(kind.get("available")).isEqualTo(1.0);
        // December's credit was missed (nobody looked and no job ran): it is added to the old year now, which then lapses.
        assertThat(inCompany(company, () -> lineRows.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(UUID.fromString(ashaId),
                UUID.fromString(casual), LocalDate.of(2026, 1, 1)))).hasSize(13);
    }

    // ----- the end of a leave year -----

    private static final String CARRY_30 = ",\"carryDays\":30,\"encashRest\":true,\"encashOnExit\":true";

    /** 33 days at the end of October and 1.5 a month: 36 at the end of the year. */
    private String earned() throws Exception {
        var earned = type("Earned leave");
        rule(earned, "MONTHLY", "18", CARRY_30);
        send(hr, put(leaveOf(ashaId) + "/openings/" + earned), opening("2026-10-31", "33")).andExpect(status().isNoContent());
        return earned;
    }

    @Test
    void of36EarnedDays30AreCarriedAnd6PaidOut() throws Exception {
        earned();
        at(LocalDate.of(2026, 11, 30), 12);
        assertThat(yearEnd("Earned leave")).as("31 days before the end there is nothing to see yet").isNull();
        at(LocalDate.of(2026, 12, 1), 12);
        assertThat(yearEnd("Earned leave")).containsEntry("closed", false).containsEntry("yearEnd", "2026-12-31")
                .containsEntry("left", 36.0).containsEntry("carried", 30.0).containsEntry("encashed", 6.0).containsEntry("lapsed", 0.0);
        assertThat(closing("Earned leave", 2026)).isEmpty();
        // The job closes the year on 1 January, and running it again changes nothing.
        at(LocalDate.of(2027, 1, 1), 1);
        creditJob();
        assertThat(creditJob()).isZero();
        assertThat(closing("Earned leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -30.0, "ENCASHED", -6.0));
        assertThat(closing("Earned leave", 2027)).isEqualTo(Map.of("CARRIED", 30.0));
        assertThat(kind("Earned leave")).containsEntry("available", 31.5).containsEntry("credited", 31.5).containsEntry("toCome", 16.5);
        assertThat(yearEnd("Earned leave")).containsEntry("closed", true).containsEntry("left", 36.0).containsEntry("encashed", 6.0);
        // Casual leave lapses.
        assertThat(closing("Casual leave", 2026)).isEqualTo(Map.of("LAPSED", -12.0));
        assertThat(kind("Casual leave")).containsEntry("available", 1.0);
        // The next year end starts from what was carried: 30 + 18.
        at(LocalDate.of(2028, 1, 1), 1);
        assertThat(kind("Earned leave")).containsEntry("available", 31.5);
        assertThat(closing("Earned leave", 2027)).isEqualTo(Map.of("CARRIED", 30.0, "CARRIED_OVER", -30.0, "ENCASHED", -18.0));
    }

    @Test
    void lateLeaveInTheOldYearWorksTheYearEndOutAgainWhileTheMonthIsOpen() throws Exception {
        var earned = earned();
        at(LocalDate.of(2027, 1, 4), 12);
        assertThat(kind("Earned leave")).containsEntry("available", 31.5);
        var id = entered(ask(earned, "2026-12-28", "2026-12-30"), true);
        assertThat(closing("Earned leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -30.0, "ENCASHED", -3.0));
        var more = entered(ask(earned, "2026-12-21", "2026-12-24"), true);
        assertThat(closing("Earned leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -29.0));
        assertThat(kind("Earned leave")).containsEntry("available", 30.5);
        send(hr, post("/api/v1/leave-requests/" + more + "/cancel"), cancel("2026-12-21", "2026-12-24")).andExpect(status().isNoContent());
        assertThat(closing("Earned leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -30.0, "ENCASHED", -3.0));
        assertThat(kind("Earned leave")).containsEntry("available", 31.5);
        // Late leave that still waits holds its days in the old year, until it is refused.
        rule(earned, "MONTHLY", "18", CARRY_30 + ",\"lateDays\":20");
        var waiting = asked(ask(earned, "2026-12-21", "2026-12-24"));
        assertThat(kind("Earned leave")).containsEntry("available", 30.5);
        send(mgr, post(APPROVALS + request(waiting).get("approvalRequestId") + "/reject"), "{\"note\":\"Too late\"}").andExpect(status().is2xxSuccessful());
        assertThat(kind("Earned leave")).containsEntry("available", 31.5);
        // Once December is locked neither the leave nor the wish changes any more.
        lock("2026-12-01").andExpect(status().is2xxSuccessful());
        refused(hr, post("/api/v1/leave-requests/" + id + "/cancel"), cancel("2026-12-28", "2026-12-30"), "month.locked");
        assertThat(yearEnd("Earned leave")).containsEntry("canWish", false);
        refused(hr, put(leaveOf(ashaId) + "/payouts/" + earned), wish("2026-01-01", "5"), "month.locked");
        assertThat(closing("Earned leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -30.0, "ENCASHED", -3.0));
    }

    @Test
    void aMinusGoesAlongAndTheNextCreditsFillIt() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"belowZeroDays\":3");
        taken("2026-11-16", "2026-12-01"); // 14 working days
        at(LocalDate.of(2027, 1, 1), 12);
        assertThat(kind("Casual leave")).containsEntry("available", -1.0);
        assertThat(closing("Casual leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", 2.0));
        assertThat(closing("Casual leave", 2027)).isEqualTo(Map.of("CARRIED", -2.0));
        at(LocalDate.of(2027, 3, 1), 12);
        assertThat(kind("Casual leave")).containsEntry("available", 1.0);
    }

    @Test
    void carriedDaysAreUsedFirstAndExpire() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"carryDays\":5,\"carryMonths\":3");
        kind("Casual leave"); // a year without any balance in the app is not made up afterwards
        at(LocalDate.of(2027, 1, 4), 12);
        creditJob();
        assertThat(closing("Casual leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -5.0, "LAPSED", -7.0));
        assertThat(kind("Casual leave")).containsEntry("available", 6.0).containsEntry("expiring", 5.0)
                .containsEntry("expiringOn", "2027-03-31").containsEntry("toCome", 11.0);
        taken("2027-01-05", "2027-01-06");
        assertThat(kind("Casual leave")).containsEntry("available", 4.0).containsEntry("expiring", 3.0);
        // In April the 3 days are gone, so 4 credits are all there is; leave in March may still use them.
        problem(ask(casual, "2027-04-05", "2027-04-09"), "leave.balance", "2027-04-09");
        fine(ask(casual, "2027-03-22", "2027-03-27"), 6.0);
        at(LocalDate.of(2027, 4, 1), 12);
        assertThat(kind("Casual leave")).containsEntry("available", 4.0);
        assertThat(kind("Casual leave").get("expiring")).isNull();
        assertThat(closing("Casual leave", 2027)).isEqualTo(Map.of("CARRIED", 5.0, "EXPIRED", -3.0));
        // Leave of February entered now uses carried days after all.
        entered(ask(casual, "2027-02-08", "2027-02-09"), true);
        assertThat(closing("Casual leave", 2027)).isEqualTo(Map.of("CARRIED", 5.0, "EXPIRED", -1.0));
        assertThat(kind("Casual leave")).containsEntry("available", 4.0);
    }

    @Test
    void leaveOfTheNextYearCountsOnTheDaysThatWillBeCarried() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"carryDays\":5");
        at(LocalDate.of(2026, 12, 14), 12);
        // 12 left in December; on 9 January there are 5 carried and 1 new.
        problem(ask(casual, "2027-01-04", "2027-01-11"), "leave.balance", "2027-01-11");
        asked(ask(casual, "2027-01-04", "2027-01-09"));
        // 7 days now leave 5 to carry; 8 would leave only 4.
        fine(ask(casual, "2026-12-15", "2026-12-22"), 7.0);
        problem(ask(casual, "2026-12-15", "2026-12-23"), "leave.balance-later", "2027-01-09");
        // One leave over the end of the year: the days of December are not carried.
        var over = preview(ask(casual, "2026-12-30", "2027-01-02"));
        assertThat(JsonPath.<List<Double>>read(over, "$.years[*].days")).containsExactly(2.0, 2.0);
    }

    @Test
    void hrEntersTheWishToHaveDaysPaidOut() throws Exception {
        var earned = earned();
        var wishes = leaveOf(ashaId) + "/payouts/" + earned;
        refused(hr, put(wishes), wish("2026-01-01", "10"), "leave.no-payout"); // too early
        at(LocalDate.of(2026, 12, 10), 12);
        assertThat(yearEnd("Earned leave")).containsEntry("canWish", true);
        refused(hr, put(wishes), wish("2026-01-01", "-1"), "leave.balance-days");
        refused(hr, put(wishes), wish("2026-01-01", "1.25"), "leave.balance-days");
        refused(hr, put(wishes), wish("2025-01-01", "10"), "leave.no-payout");
        refused(hr, put(leaveOf(ashaId) + "/payouts/" + casual), wish("2026-01-01", "2"), "leave.no-payout"); // never paid out
        send(asha, put(wishes), wish("2026-01-01", "10")).andExpect(status().isForbidden());
        send(mgr, put(wishes), wish("2026-01-01", "10")).andExpect(status().isForbidden());
        send(hr, put(wishes), wish("2026-01-01", "10")).andExpect(status().isNoContent());
        assertThat(yearEnd("Earned leave")).containsEntry("wish", 10.0).containsEntry("encashed", 10.0).containsEntry("carried", 26.0);
        at(LocalDate.of(2027, 1, 2), 12);
        assertThat(kind("Earned leave")).containsEntry("available", 27.5);
        // Taken back while December is still open.
        send(hr, put(wishes), wish("2026-01-01", "null")).andExpect(status().isNoContent());
        assertThat(kind("Earned leave")).containsEntry("available", 31.5);
        assertThat(closing("Earned leave", 2026)).isEqualTo(Map.of("CARRIED_OVER", -30.0, "ENCASHED", -6.0));
        int noted = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where entity_type = 'Leave pay-out wish' and actor_user_id = ?", Integer.class, hr.id())));
        assertThat(noted).isEqualTo(2);
        // Nobody but a Company admin does it for themself.
        var hrId = employee("Hema");
        job(hrId, kochi, "2026-01-01", "ACTIVE", null);
        link(hrId, hr);
        send(hr, put(leaveOf(hrId) + "/payouts/" + earned), wish("2026-01-01", "1")).andExpect(status().isForbidden());
    }

    @Test
    void hrSeesTheYearEndOfEveryoneTheyReachAndAManagerDoesNot() throws Exception {
        earned();
        assertThat(JsonPath.<List<String>>read(read(hr, "/api/v1/leave-year-ends"), "$.items[*].previewFrom")).containsExactly("2026-12-01", "2026-12-01");
        at(LocalDate.of(2026, 12, 10), 12);
        var page = read(hr, "/api/v1/leave-year-ends");
        assertThat(JsonPath.<Integer>read(page, "$.total")).isEqualTo(2);
        assertThat(JsonPath.<List<String>>read(page, "$.items[*].employeeName")).containsExactly("Asha Test", "Mira Test");
        assertThat(JsonPath.<List<Double>>read(page, "$.items[0].kinds[?(@.leaveType=='Earned leave')].yearEnd.encashed")).containsExactly(6.0);
        assertThat(JsonPath.<List<Double>>read(page, "$.items[1].kinds[?(@.leaveType=='Casual leave')].yearEnd.lapsed")).containsExactly(12.0);
        assertThat(JsonPath.<List<Object>>read(read(hr, "/api/v1/leave-year-ends?page=1&size=1"), "$.items")).hasSize(1);
        send(mgr, get("/api/v1/leave-year-ends"), "").andExpect(status().isForbidden());
        send(asha, get("/api/v1/leave-year-ends"), "").andExpect(status().isForbidden());
        // The manager sees the balance of a direct report, but not what is paid out.
        assertThat(JsonPath.<List<Map<String, Object>>>read(read(mgr, leaveOf(ashaId)), "$.kinds")).isNotEmpty().allMatch(k -> k.get("yearEnd") == null);
    }

    @Test
    void anOpeningBalanceOfTheLastDayReplacesWhatWasCarried() throws Exception {
        var earned = earned();
        at(LocalDate.of(2027, 1, 4), 12);
        assertThat(kind("Earned leave")).containsEntry("available", 31.5);
        send(hr, put(leaveOf(ashaId) + "/openings/" + earned), opening("2026-12-31", "20")).andExpect(status().isNoContent());
        assertThat(kind("Earned leave")).containsEntry("available", 21.5);
        assertThat(closing("Earned leave", 2026)).isEmpty();
        assertThat(closing("Earned leave", 2027)).isEmpty();
        assertThat(creditJob()).as("only Mira's").isPositive();
        assertThat(creditJob()).isZero();
    }

    @Test
    void whoHasLeftIsNotClosed() throws Exception {
        earned();
        at(LocalDate.of(2026, 12, 14), 12);
        kind("Earned leave");
        job(ashaId, kochi, "2026-12-20", "EXITED", null);
        at(LocalDate.of(2027, 1, 2), 12);
        creditJob();
        assertThat(closing("Earned leave", 2026)).isEmpty();
        assertThat(closing("Earned leave", 2027)).isEmpty();
    }

    // ----- asking and deciding -----

    @Test
    void aRequestHoldsItsDaysGoesToTheManagerThenHrAndIsTaken() throws Exception {
        // Thursday to Monday, with a Sunday between that does not count.
        var id = asked(ask(casual, "2026-11-05", "2026-11-09"));
        var mine = request(id);
        assertThat(mine.get("days")).isEqualTo(4.0);
        assertThat(mine.get("status")).isEqualTo("WAITING");
        assertThat(kind("Casual leave")).containsEntry("available", 7.0).containsEntry("waiting", 4.0).containsEntry("taken", 0.0);

        assertThat(inbox(hr)).isEmpty();
        var approval = (String) mine.get("approvalRequestId");
        var payload = JsonPath.<Map<String, String>>read(read(mgr, APPROVALS + approval), "$.payload");
        assertThat(payload).containsEntry("Leave", "Casual leave").containsEntry("Days", "4")
                .containsEntry("Balance after this leave", "7 days").containsEntry("Also away", "Nobody else in the team")
                .containsEntry("Dates", "Thu 5 Nov 2026 to Mon 9 Nov 2026");
        assertThat(JsonPath.<Map<String, String>>read(read(asha, APPROVALS + approval), "$.payload"))
                .doesNotContainKey("Also away").containsKey("Balance after this leave");
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        assertThat(request(id).get("status")).isEqualTo("WAITING");
        approve(hr, approval).andExpect(status().is2xxSuccessful());
        assertThat(request(id).get("status")).isEqualTo("APPROVED");
        assertThat(kind("Casual leave")).containsEntry("available", 7.0).containsEntry("waiting", 0.0).containsEntry("taken", 4.0);
        assertThat(lines("Casual leave").getFirst()).containsEntry("kind", "TAKEN").containsEntry("days", -4.0);
    }

    /** Owner's rule: one approval counts for both steps when the same person may decide both. */
    @Test
    void whoIsBothReportingManagerAndHrManagerApprovesOnce() throws Exception {
        give(mgr, ai.coyot.hr.access.domain.BuiltinRole.HR_MANAGER, ai.coyot.hr.access.domain.ScopeType.COMPANY, List.of());
        var id = asked(ask(casual, "2026-11-05", "2026-11-05"));
        var approval = (String) request(id).get("approvalRequestId");
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        assertThat(request(id)).containsEntry("status", "APPROVED");
        assertThat(inbox(mgr)).isEmpty();
        assertThat(inbox(hr)).isEmpty();
        assertThat(JsonPath.<List<String>>read(read(asha, APPROVALS + approval), "$.steps[*].status")).containsExactly("APPROVED", "APPROVED");
        assertThat(kind("Casual leave")).containsEntry("taken", 1.0);
    }

    @Test
    void theApproverSeesWhoElseIsAwayButNotWhichLeave() throws Exception {
        var ravi = person(false);
        var raviId = employee("Ravi");
        job(raviId, kochi, "2026-01-01", "ACTIVE", mgrId);
        link(raviId, ravi);
        var his = askedBy(ravi, ask(casual, "2026-11-06", "2026-11-07"));
        approveAll(JsonPath.<List<String>>read(read(ravi, LEAVE + "/requests"), "$[?(@.id=='" + his + "')].approvalRequestId").getFirst());
        var id = asked(ask(casual, "2026-11-05", "2026-11-06"));
        var also = JsonPath.<Map<String, String>>read(read(mgr, APPROVALS + request(id).get("approvalRequestId")), "$.payload").get("Also away");
        assertThat(also).isEqualTo("Ravi Test (6 Nov)").doesNotContain("Casual");
    }

    @Test
    void aRejectedOrWithdrawnRequestGivesItsDaysBack() throws Exception {
        var one = asked(ask(casual, "2026-11-05", "2026-11-05"));
        send(mgr, post(APPROVALS + request(one).get("approvalRequestId") + "/reject"), "{\"note\":\"We are short of people\"}")
                .andExpect(status().is2xxSuccessful());
        assertThat(request(one).get("status")).isEqualTo("REJECTED");
        var two = asked(ask(casual, "2026-11-05", "2026-11-05"));
        send(asha, post(LEAVE + "/requests/" + two + "/withdraw"), "").andExpect(status().isNoContent());
        assertThat(request(two).get("status")).isEqualTo("WITHDRAWN");
        refused(asha, post(LEAVE + "/requests/" + two + "/withdraw"), "", "leave.decided");
        assertThat(kind("Casual leave")).containsEntry("available", 11.0);
        assertThat(lines("Casual leave")).hasSize(11);
    }

    @Test
    void aRequestThatWasSentBackIsChangedAndSentAgain() throws Exception {
        var id = asked(ask(casual, "2026-11-05", "2026-11-07"));
        refused(asha, put(LEAVE + "/requests/" + id), ask(casual, "2026-11-05", "2026-11-05"), "leave.not-sent-back");
        var approval = (String) request(id).get("approvalRequestId");
        send(mgr, post(APPROVALS + approval + "/send-back"), "{\"note\":\"Only one day please\"}").andExpect(status().is2xxSuccessful());
        assertThat(request(id).get("status")).isEqualTo("SENT_BACK");
        // Its own old days are not in the way.
        send(asha, put(LEAVE + "/requests/" + id), ask(casual, "2026-11-06", "2026-11-06")).andExpect(status().isNoContent());
        assertThat(request(id)).containsEntry("status", "WAITING").containsEntry("days", 1.0).containsEntry("from", "2026-11-06");
        assertThat(JsonPath.<Map<String, String>>read(read(mgr, APPROVALS + approval), "$.payload")).containsEntry("Days", "1");
        approveAll(approval);
        assertThat(kind("Casual leave")).containsEntry("taken", 1.0);
    }

    @Test
    void theLimitsOfThePolicy() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"minDays\":1,\"maxDays\":3,\"halfDays\":false,\"noticeDays\":2");
        problem(ask(casual, "2026-11-03", "2026-11-03"), "leave.notice", "2");
        problem(ask(casual, "2026-10-30", "2026-10-30"), "leave.notice", "2");
        problem(ask(casual, "2026-11-04", "2026-11-07"), "leave.max-days", "3");
        problem(half(casual, "2026-11-05", "FIRST"), "leave.half-days");
        problem(ask(casual, "2026-11-08", "2026-11-08"), "leave.no-days"); // a Sunday
        problem(ask(casual, "2026-11-06", "2026-11-05"), "leave.dates");
        fine(ask(casual, "2026-11-04", "2026-11-06"), 3.0);
        // Sick leave up to 2 days late; a certificate above 1 day.
        var sick = type("Sick leave");
        rule(sick, "YEARLY", "6", ",\"lateDays\":2,\"documentAfterDays\":1,\"minDays\":0.5");
        problem(ask(sick, "2026-10-30", "2026-10-30"), "leave.too-late", "2");
        fine(ask(sick, "2026-10-29", "2026-10-31"), 3.0);
        assertThat(JsonPath.<Boolean>read(preview(ask(sick, "2026-10-29", "2026-10-31")), "$.documentNeeded")).isTrue();
        assertThat(JsonPath.<Boolean>read(preview(half(sick, "2026-11-05", "SECOND")), "$.documentNeeded")).isFalse();
        // The preview and the real request agree.
        refused(asha, post(LEAVE + "/requests"), ask(casual, "2026-11-03", "2026-11-03"), "leave.notice");
        refused(asha, post(LEAVE + "/requests"), ask(casual, "2026-11-05", "2026-11-05").replace("Family", " x "), "leave.reason");
    }

    @Test
    void theBalanceIsCountedOnTheDaysOfTheLeave() throws Exception {
        // 11 days now and one more on 1 December: 12 days are possible only when the last lies in December.
        problem(ask(casual, "2026-11-16", "2026-11-28"), "leave.balance", "2026-11-28");
        fine(ask(casual, "2026-11-19", "2026-12-02"), 12.0);
        // Leave booked for December keeps its days: 11 + 1 - 3.
        asked(ask(casual, "2026-12-07", "2026-12-09"));
        problem(ask(casual, "2026-11-16", "2026-11-26"), "leave.balance", "2026-12-09");
        fine(ask(casual, "2026-11-16", "2026-11-25"), 9.0);
        // Two days below zero are allowed.
        rule(casual, "MONTHLY", "12", ",\"belowZeroDays\":1");
        fine(ask(casual, "2026-11-16", "2026-11-26"), 10.0);
    }

    @Test
    void leaveOverTheEndOfTheYearUsesBothYears() throws Exception {
        at(LocalDate.of(2026, 12, 28), 12);
        var text = preview(ask(casual, "2026-12-30", "2027-01-02"));
        assertThat(JsonPath.<Double>read(text, "$.days")).isEqualTo(4.0);
        // 2027 has one day by then, and two are asked for.
        assertThat(JsonPath.<String>read(text, "$.problem")).isEqualTo("leave.balance");
        assertThat(JsonPath.<List<Double>>read(text, "$.years[*].days")).containsExactly(2.0, 2.0);
        assertThat(JsonPath.<List<Double>>read(text, "$.years[*].after")).containsExactly(10.0, -1.0);
        var id = asked(ask(casual, "2026-12-30", "2027-01-01"));
        approveAll((String) request(id).get("approvalRequestId"));
        at(LocalDate.of(2027, 1, 4), 12);
        assertThat(kind("Casual leave")).containsEntry("available", 0.0).containsEntry("taken", 1.0);
    }

    @Test
    void twoRequestsAtTheSameMomentCannotBothUseTheLastDays() throws Exception {
        var results = new java.util.concurrent.ConcurrentLinkedQueue<Integer>();
        var together = new java.util.concurrent.CyclicBarrier(2);
        var threads = List.of(ask(casual, "2026-11-10", "2026-11-17"), ask(casual, "2026-11-18", "2026-11-25")).stream()
                .map(body -> Thread.ofPlatform().start(() -> {
                    try {
                        together.await();
                        results.add(send(asha, post(LEAVE + "/requests"), body).andReturn().getResponse().getStatus());
                    } catch (Exception e) {
                        results.add(-1);
                    }
                })).toList();
        for (var thread : threads) {
            thread.join();
        }
        assertThat(results).containsExactlyInAnyOrder(201, 400); // 7 + 7 days with 11 to use
    }

    @Test
    void leaveNeverOverlapsButTwoHalvesOfADayMayDiffer() throws Exception {
        asked(half(casual, "2026-11-05", "FIRST"));
        problem(ask(casual, "2026-11-04", "2026-11-06"), "leave.overlap", "2026-11-05");
        var unpaid = type("Loss of pay");
        problem(half(unpaid, "2026-11-05", "FIRST"), "leave.overlap", "2026-11-05");
        fine(half(unpaid, "2026-11-05", "SECOND"), 0.5);
        // From Friday noon to Monday noon.
        fine("{\"leaveTypeId\":\"" + casual + "\",\"from\":\"2026-11-06\",\"to\":\"2026-11-09\",\"fromPart\":\"SECOND\",\"toPart\":\"FIRST\",\"reason\":\"Family\"}", 2.0);
        problem("{\"leaveTypeId\":\"" + casual + "\",\"from\":\"2026-11-06\",\"to\":\"2026-11-09\",\"fromPart\":\"FIRST\",\"toPart\":\"FULL\",\"reason\":\"Family\"}", "leave.dates");
    }

    @Test
    void aSundayBetweenTwoLeavesCountsWhenDaysOffCountAndTheTwoAreOneLeave() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"offsCount\":true,\"maxDays\":4");
        var first = asked(ask(casual, "2026-11-06", "2026-11-07"));
        // Friday and Saturday, then Monday and Tuesday: the Sunday between makes it five days in one go.
        problem(ask(casual, "2026-11-09", "2026-11-10"), "leave.max-days", "4");
        var second = asked(ask(casual, "2026-11-09", "2026-11-09"));
        assertThat(request(second)).containsEntry("days", 2.0);
        assertThat(kind("Casual leave")).containsEntry("available", 7.0);
        approveAll((String) request(second).get("approvalRequestId"));
        assertThat(kind("Casual leave")).containsEntry("taken", 2.0);
        // Without the first leave the Sunday is an ordinary day off again.
        send(asha, post(LEAVE + "/requests/" + first + "/withdraw"), "").andExpect(status().isNoContent());
        assertThat(request(second)).containsEntry("days", 1.0);
        assertThat(kind("Casual leave")).containsEntry("available", 10.0).containsEntry("taken", 1.0);
    }

    @Test
    void lossOfPayNeedsNoBalanceAndMayBeAskedForAfterwards() throws Exception {
        var unpaid = type("Loss of pay");
        fine(ask(unpaid, "2026-10-01", "2026-10-31"), 27.0);
        var id = asked(ask(unpaid, "2026-10-29", "2026-10-29"));
        approveAll((String) request(id).get("approvalRequestId"));
        assertThat(statusOf(LocalDate.of(2026, 10, 29))).isEqualTo("UNPAID_LEAVE");
        assertThat(JsonPath.<List<Double>>read(totals("2026-10-01", "2026-10-31"), "$[?(@.employeeId=='" + ashaId + "')].unpaidLeaveDays")).containsExactly(1.0);
        assertThat(lines("Casual leave")).hasSize(11);
    }

    @Test
    void whoIsNotReadyForALeaveYet() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"usable\":\"AFTER_MONTHS\",\"usableMonths\":11");
        problem(ask(casual, "2026-11-05", "2026-11-05"), "leave.not-yet", "2026-12-01");
        fine(ask(casual, "2026-12-01", "2026-12-01"), 1.0);
        var maternity = type("Maternity leave");
        rule(maternity, "PER_CASE", "182", ",\"gender\":\"FEMALE\"");
        problem(ask(maternity, "2026-12-01", "2026-12-20"), "leave.by-hr");
        problem(ask(type("Compensatory off"), "2026-12-01", "2026-12-01"), "leave.type");
        problem(ask(type("Earned leave"), "2026-12-01", "2026-12-01"), "leave.type");
        problem(ask(casual, "2025-12-30", "2025-12-30"), "leave.not-employed");
        assertThat(JsonPath.<List<String>>read(read(asha, LEAVE + "/kinds"), "$[*].name")).containsExactly("Casual leave", "Loss of pay");
    }

    // ----- cancelling -----

    @Test
    void beforeTheFirstDayCancellingIsDoneAtOnceAndTheApproversAreTold() throws Exception {
        var id = taken("2026-11-05", "2026-11-07");
        assertThat(request(id)).containsEntry("canCancel", true).containsEntry("cancelsAtOnce", true);
        assertThat(cancelled(id, "2026-11-06", "2026-11-06")).isTrue();
        assertThat(request(id)).containsEntry("status", "APPROVED").containsEntry("days", 2.0);
        assertThat(kind("Casual leave")).containsEntry("available", 9.0).containsEntry("taken", 2.0);
        assertThat(cancelled(id, "2026-11-05", "2026-11-07")).isTrue();
        assertThat(request(id)).containsEntry("status", "CANCELLED").containsEntry("canCancel", false);
        assertThat(kind("Casual leave")).containsEntry("available", 11.0);
        for (var approver : List.of(mgr, hr)) {
            assertThat(read(approver, "/api/v1/notifications")).contains("cancelled leave: Fri 6 Nov 2026");
        }
        refused(asha, post(LEAVE + "/requests/" + id + "/cancel"), cancel("2026-11-05", "2026-11-05"), "leave.not-approved");
    }

    @Test
    void onceBegunTheManagerDecidesAboutCancelling() throws Exception {
        var id = taken("2026-11-05", "2026-11-07");
        at(LocalDate.of(2026, 11, 6), 12);
        assertThat(cancelled(id, "2026-11-06", "2026-11-07")).isFalse();
        assertThat(request(id)).containsEntry("days", 3.0).containsEntry("canCancel", false);
        refused(asha, post(LEAVE + "/requests/" + id + "/cancel"), cancel("2026-11-07", "2026-11-07"), "leave.cancel-open");
        send(asha, post(LEAVE + "/requests/" + id + "/cancellation/withdraw"), "").andExpect(status().isNoContent());
        assertThat(cancelled(id, "2026-11-06", "2026-11-07")).isFalse();
        assertThat(statusOf(LocalDate.of(2026, 11, 6))).isEqualTo("ON_LEAVE");
        var wish = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[?(@.type=='leave.cancellation')].id");
        approve(mgr, wish.getFirst()).andExpect(status().is2xxSuccessful());
        assertThat(request(id)).containsEntry("days", 1.0).containsEntry("status", "APPROVED");
        assertThat(kind("Casual leave")).containsEntry("available", 10.0);
        assertThat(statusOf(LocalDate.of(2026, 11, 6))).isNotEqualTo("ON_LEAVE");
        assertThat(statusOf(LocalDate.of(2026, 11, 5))).isEqualTo("ON_LEAVE");
    }

    // ----- attendance and the month lock -----

    @Test
    void aDayOfLeaveStaysLeaveAndItsHoursEarnNothing() throws Exception {
        taken("2026-11-05", "2026-11-09");
        at(LocalDate.of(2026, 11, 11), 12);
        hrPunch(ashaId, "IN", LocalDate.of(2026, 11, 5), "08:00");
        hrPunch(ashaId, "OUT", LocalDate.of(2026, 11, 5), "21:00");
        var day = day(ashaId, LocalDate.of(2026, 11, 5));
        assertThat(JsonPath.<String>read(day, "$.status")).isEqualTo("ON_LEAVE");
        assertThat(JsonPath.<Integer>read(day, "$.workedMinutes")).isPositive();
        assertThat(JsonPath.<Integer>read(day, "$.overtimeMinutes")).isZero();
        assertThat(JsonPath.<Double>read(day, "$.paidLeaveDays")).isEqualTo(1.0);
        assertThat(inbox(mgr)).isEmpty();
        assertThat(statusOf(LocalDate.of(2026, 11, 8))).isEqualTo("WEEKLY_OFF");
        assertThat(JsonPath.<List<Double>>read(totals("2026-11-01", "2026-11-11"), "$[?(@.employeeId=='" + ashaId + "')].paidLeaveDays")).containsExactly(4.0);
    }

    @Test
    void halfADayOfLeaveAndTheOtherHalf() throws Exception {
        // 09:00 to 18:00 splits at 13:30.
        takes(half(casual, "2026-11-05", "FIRST"));
        takes(half(casual, "2026-11-06", "SECOND"));
        takes(half(casual, "2026-11-07", "FIRST"));
        at(LocalDate.of(2026, 11, 9), 12);
        punches("2026-11-05", "13:35", "18:05"); // 5 minutes late is within the grace
        punches("2026-11-06", "09:00", "13:30");
        for (var date : List.of("2026-11-05", "2026-11-06")) {
            var day = day(ashaId, LocalDate.parse(date));
            assertThat(JsonPath.<String>read(day, "$.status")).as(date).isEqualTo("PRESENT");
            assertThat(JsonPath.<Integer>read(day, "$.lateMinutes")).isZero();
            assertThat(JsonPath.<Integer>read(day, "$.earlyMinutes")).isZero();
            assertThat(JsonPath.<Integer>read(day, "$.overtimeMinutes")).isZero();
        }
        assertThat(statusOf(LocalDate.of(2026, 11, 7))).isEqualTo("HALF_DAY"); // did not come for the other half
        var totals = totals("2026-11-05", "2026-11-07");
        var row = "$[?(@.employeeId=='" + ashaId + "')].";
        assertThat(JsonPath.<List<Double>>read(totals, row + "paidLeaveDays")).containsExactly(1.5);
        assertThat(JsonPath.<List<Object>>read(totals, row + "present")).containsExactly(0);
        assertThat(JsonPath.<List<Object>>read(totals, row + "halfDays")).containsExactly(2);
        assertThat(JsonPath.<List<Object>>read(totals, row + "absent")).containsExactly(0.5);
    }

    @Test
    void overtimeBesideEitherHalfOfLeaveGoesThroughTheSameApproval() throws Exception {
        takes(half(casual, "2026-11-05", "FIRST"));
        takes(half(casual, "2026-11-06", "SECOND"));
        takes(half(casual, "2026-11-07", "SECOND"));
        at(LocalDate.of(2026, 11, 9), 12);
        punches("2026-11-05", "13:30", "20:00");
        punches("2026-11-06", "09:00", "20:00");
        punches("2026-11-07", "09:00", "18:00"); // worked through the leave: no overtime
        for (var date : List.of("2026-11-05", "2026-11-06")) {
            var day = day(ashaId, LocalDate.parse(date));
            assertThat(JsonPath.<Integer>read(day, "$.overtimeMinutes")).as(date).isEqualTo(120);
            assertThat(JsonPath.<String>read(day, "$.overtimeStatus")).as(date).isEqualTo("PENDING");
        }
        assertThat(JsonPath.<Integer>read(day(ashaId, LocalDate.of(2026, 11, 7)), "$.overtimeMinutes")).isZero();
        var waiting = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[?(@.type=='attendance.overtime')].id");
        assertThat(waiting).hasSize(2);
        for (var id : waiting) {
            approve(mgr, id).andExpect(status().is2xxSuccessful());
        }
        assertThat(JsonPath.<String>read(day(ashaId, LocalDate.of(2026, 11, 6)), "$.overtimeStatus")).isEqualTo("APPROVED");
    }

    @Test
    void aMonthIsNotLockedWhileLeaveWaitsAndStaysAsItWasAfterwards() throws Exception {
        var id = asked(ask(casual, "2026-11-28", "2026-12-01"));
        at(LocalDate.of(2026, 12, 4), 12);
        lock("2026-11-01").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("lock.waiting"));
        // With the module off nobody can answer the request, so it holds nothing up.
        ModuleControl.off(platform, company, "leave");
        mvc.perform(get(LEAVE + "/kinds").cookie(asha.session())).andExpect(status().isForbidden());
        ModuleControl.allOn(platform, company);
        approveAll((String) request(id).get("approvalRequestId"));
        assertThat(cancelled(id, "2026-12-01", "2026-12-01")).isFalse(); // waits, but only for December
        lock("2026-11-01").andExpect(status().isNoContent());
        send(asha, post(LEAVE + "/requests/" + id + "/cancellation/withdraw"), "").andExpect(status().isNoContent());
        refused(asha, post(LEAVE + "/requests/" + id + "/cancel"), cancel("2026-11-28", "2026-11-28"), "month.locked");
        problem(ask(type("Loss of pay"), "2026-11-20", "2026-11-20"), "month.locked");
        assertThat(statusOf(LocalDate.of(2026, 11, 28))).isEqualTo("ON_LEAVE");
    }

    // ----- when the calendar or the job changes -----

    @Test
    void aNewHolidayGivesItsDayBack() throws Exception {
        var id = taken("2026-11-05", "2026-11-07");
        var waiting = asked(ask(casual, "2026-11-10", "2026-11-12"));
        holiday("2026-11-06");
        holiday("2026-11-11");
        assertThat(request(id)).containsEntry("days", 2.0);
        assertThat(request(waiting)).containsEntry("days", 2.0);
        assertThat(kind("Casual leave")).containsEntry("available", 7.0).containsEntry("taken", 2.0);
        assertThat(JsonPath.<Map<String, String>>read(read(mgr, APPROVALS + request(waiting).get("approvalRequestId")), "$.payload")).containsEntry("Days", "2");
    }

    @Test
    void leaveAfterTheLastWorkingDayFallsAway() throws Exception {
        var over = taken("2026-11-05", "2026-11-07");
        var after = taken("2026-11-10", "2026-11-11");
        var waiting = asked(ask(casual, "2026-11-12", "2026-11-12"));
        job(ashaId, kochi, "2026-11-07", "EXITED", null);
        assertThat(request(over)).containsEntry("status", "APPROVED").containsEntry("days", 2.0);
        assertThat(request(after)).containsEntry("status", "CANCELLED").containsEntry("days", 0.0);
        assertThat(request(waiting)).containsEntry("status", "WITHDRAWN");
    }

    // ----- the certificate -----

    @Test
    void theCertificateMayComeLaterAndOnlyThePersonOpensIt() throws Exception {
        var sick = type("Sick leave");
        rule(sick, "YEARLY", "6", ",\"lateDays\":3,\"documentAfterDays\":1");
        var id = asked(ask(sick, "2026-11-02", "2026-11-03"));
        var approval = (String) request(id).get("approvalRequestId");
        assertThat(JsonPath.<Map<String, String>>read(read(mgr, APPROVALS + approval), "$.payload")).containsEntry("Document", "Missing");
        approveAll(approval);
        assertThat(request(id)).containsEntry("documentNeeded", true).containsEntry("documentGiven", false).containsEntry("canGiveDocument", true);
        upload(id, "not a document".getBytes()).andExpect(status().isBadRequest());
        upload(id, PDF).andExpect(status().isNoContent());
        assertThat(request(id)).containsEntry("documentGiven", true).containsEntry("canGiveDocument", false);
        upload(id, PDF).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("leave.document-closed"));
        var path = LEAVE + "/requests/" + id + "/document";
        assertThat(mvc.perform(get(path).cookie(asha.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).isEqualTo(PDF);
        mvc.perform(get(path).cookie(mgr.session())).andExpect(status().isNotFound());
        Integer opened = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where action = 'ACCESS' and entity_type = 'Leave request'", Integer.class)));
        assertThat(opened).isEqualTo(1);
    }

    // ----- what HR does -----

    @Test
    void hrEntersLeaveThatIsApprovedAtOnceAndMayGoPastLimitsOnPurpose() throws Exception {
        rule(casual, "MONTHLY", "12", ",\"noticeDays\":7,\"maxDays\":2");
        // Three days that began today: too long, and without notice.
        var body = ask(casual, "2026-11-02", "2026-11-04");
        var plan = hrPreview(ashaId, body);
        assertThat(JsonPath.<Map<String, Object>>read(plan, "$").get("problem")).isNull();
        assertThat(JsonPath.<List<String>>read(plan, "$.broken[*].code")).containsExactly("leave.max-days", "leave.notice");
        problem(body, "leave.max-days", "2");
        assertThat(JsonPath.<List<String>>read(preview(body), "$.broken")).as("nobody may go past them for themself").isEmpty();
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(body, false), "leave.max-days");
        var id = entered(body, true);
        assertThat(request(id)).containsEntry("status", "APPROVED").containsEntry("enteredByHr", true).containsEntry("days", 3.0);
        assertThat(kind("Casual leave")).containsEntry("taken", 3.0).containsEntry("available", 8.0);
        assertThat(statusOf(LocalDate.of(2026, 11, 2))).isEqualTo("ON_LEAVE");
        assertThat(inbox(mgr)).isEmpty();
        assertThat(told(asha, "leave.entered")).isEqualTo(1);
        assertThat(told(mgr, "leave.entered")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(read(hr, "/api/v1/leave-requests"), "$.items[0].limitsBroken[*]"))
                .containsExactly("leave.max-days", "leave.notice");
        // What HR may not go past: days that are not there, other leave, whole days only, a locked month.
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(body, true), "leave.overlap");
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(ask(casual, "2026-11-16", "2026-11-28"), true), "leave.balance");
        rule(casual, "MONTHLY", "12", ",\"halfDays\":false,\"minDays\":1");
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(half(casual, "2026-11-10", "FIRST"), true), "leave.half-days");
        at(LocalDate.of(2026, 12, 4), 12);
        lock("2026-11-01").andExpect(status().is2xxSuccessful());
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(ask(casual, "2026-11-12", "2026-11-12"), true), "month.locked");
        refused(hr, post("/api/v1/leave-requests/" + id + "/cancel"), cancel("2026-11-02", "2026-11-04"), "month.locked");
    }

    @Test
    void hrCancelsLeaveThatHrEntered() throws Exception {
        var id = entered(ask(casual, "2026-11-02", "2026-11-04"), false);
        assertThat(JsonPath.<List<Boolean>>read(read(hr, "/api/v1/leave-requests"), "$.items[*].canCancelForThem")).containsExactly(true);
        send(mgr, post("/api/v1/leave-requests/" + id + "/cancel"), cancel("2026-11-03", "2026-11-04")).andExpect(status().isForbidden());
        send(hr, post("/api/v1/leave-requests/" + id + "/cancel"), cancel("2026-11-03", "2026-11-04")).andExpect(status().isNoContent());
        assertThat(request(id)).containsEntry("status", "APPROVED").containsEntry("days", 1.0);
        assertThat(kind("Casual leave")).containsEntry("taken", 1.0).containsEntry("available", 10.0);
        assertThat(told(asha, "leave.entry-cancelled")).isEqualTo(1);
        // The person cancels leave that HR entered for later: nobody approved it, so the manager and HR are told.
        var later = entered(ask(casual, "2026-11-25", "2026-11-25"), false);
        assertThat(cancelled(later, "2026-11-25", "2026-11-25")).isTrue();
        assertThat(told(mgr, "leave.cancelled")).isEqualTo(1);
        assertThat(told(hr, "leave.cancelled")).isEqualTo(1);
    }

    @Test
    void hrCancelsApprovedLeaveThatThePersonAskedForUntilTheMonthIsLocked() throws Exception {
        var path = "/api/v1/leave-requests/";
        var waiting = asked(ask(casual, "2026-11-20", "2026-11-20"));
        refused(hr, post(path + waiting + "/cancel"), cancel("2026-11-20", "2026-11-20"), "leave.not-approved");
        approveAll((String) request(waiting).get("approvalRequestId"));
        var id = taken("2026-11-05", "2026-11-07");
        at(LocalDate.of(2026, 11, 9), 12);
        assertThat(statusOf(LocalDate.of(2026, 11, 6))).isEqualTo("ON_LEAVE");
        assertThat(JsonPath.<List<Boolean>>read(read(mgr, "/api/v1/leave-requests"), "$.items[*].canCancelForThem")).containsExactly(false, false);
        send(mgr, post(path + id + "/cancel"), cancel("2026-11-06", "2026-11-06")).andExpect(status().isForbidden());
        refused(hr, post(path + id + "/cancel"), "{\"from\":\"2026-11-06\",\"to\":\"2026-11-06\",\"reason\":\" \"}", "leave.reason");
        // Also after the leave began, at once, with the balance and the attendance put right.
        send(hr, post(path + id + "/cancel"), cancel("2026-11-06", "2026-11-06")).andExpect(status().isNoContent());
        assertThat(request(id)).containsEntry("status", "APPROVED").containsEntry("days", 2.0);
        assertThat(kind("Casual leave")).containsEntry("available", 8.0).containsEntry("taken", 3.0);
        assertThat(lines("Casual leave")).filteredOn(l -> "RETURNED".equals(l.get("kind"))).hasSize(1)
                .allMatch(l -> l.get("days").equals(1.0));
        assertThat(statusOf(LocalDate.of(2026, 11, 6))).isNotEqualTo("ON_LEAVE");
        assertThat(told(asha, "leave.entry-cancelled")).isEqualTo(1);
        assertThat(told(mgr, "leave.entry-cancelled")).isEqualTo(1);
        // Kept beside the leave and in the audit log: who, which days, why.
        var kept = JsonPath.<List<Map<String, Object>>>read(read(asha, LEAVE + "/requests"), "$[?(@.id=='" + id + "')].cancellations[*]");
        assertThat(kept).hasSize(1);
        assertThat(kept.getFirst()).containsEntry("byHr", true).containsEntry("status", "APPROVED").containsEntry("from", "2026-11-06");
        Integer logged = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where entity_type = 'Leave cancellation' and action = 'CREATE' and actor_user_id = ?", Integer.class, hr.id())));
        assertThat(logged).isEqualTo(1);
        // A locked month never changes.
        at(LocalDate.of(2026, 12, 4), 12);
        lock("2026-11-01").andExpect(status().is2xxSuccessful());
        refused(hr, post(path + id + "/cancel"), cancel("2026-11-05", "2026-11-07"), "month.locked");
        assertThat(request(id)).containsEntry("days", 2.0);
    }

    @Test
    void aWishToCancelStopsWaitingOnceHrCancelledItsDays() throws Exception {
        var path = "/api/v1/leave-requests/";
        var id = taken("2026-11-05", "2026-11-07");
        at(LocalDate.of(2026, 11, 6), 12);
        assertThat(cancelled(id, "2026-11-06", "2026-11-07")).isFalse();
        // One of its two days is left, so the manager still decides about that one.
        send(hr, post(path + id + "/cancel"), cancel("2026-11-06", "2026-11-06")).andExpect(status().isNoContent());
        assertThat(inbox(mgr)).hasSize(1);
        send(hr, post(path + id + "/cancel"), cancel("2026-11-07", "2026-11-07")).andExpect(status().isNoContent());
        assertThat(inbox(mgr)).isEmpty();
        assertThat(request(id)).containsEntry("status", "APPROVED").containsEntry("days", 1.0).containsEntry("canCancel", true);
        assertThat(kind("Casual leave")).containsEntry("available", 10.0);
    }

    @Test
    void anOpeningBalanceHoldsTheCreditsUpToItsDay() throws Exception {
        kind("Casual leave");
        // 11 were credited; at the end of 31 October 4.5 were left. November's day is credited after that.
        send(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-10-31", "4.5")).andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).containsEntry("available", 5.5).containsEntry("toCome", 1.0);
        var count = lines("Casual leave").size();
        send(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-10-31", "4.5")).andExpect(status().isNoContent());
        assertThat(lines("Casual leave")).as("saving it again changes nothing").hasSize(count);
        assertThat(creditJob()).as("only Mira's").isEqualTo(11);
        // A correction, also of the date.
        send(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-09-30", "6")).andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).containsEntry("available", 8.0);
        var tab = read(hr, leaveOf(ashaId));
        assertThat(JsonPath.<String>read(tab, "$.kinds[0].openingDate")).isEqualTo("2026-09-30");
        assertThat(JsonPath.<Double>read(tab, "$.kinds[0].openingDays")).isEqualTo(6.0);
        // Leave up to that day is part of what was left.
        rule(casual, "MONTHLY", "12", ",\"lateDays\":90");
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(ask(casual, "2026-09-30", "2026-09-30"), true), "leave.before-opening");
        problem(ask(casual, "2026-09-30", "2026-09-30"), "leave.before-opening", "2026-09-30");
        entered(ask(casual, "2026-10-05", "2026-10-05"), false);
        refused(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-10-31", "4"), "leave.opening-used");
        refused(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-11-03", "4"), "leave.opening-date");
        refused(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2025-12-30", "4"), "leave.opening-date");
        refused(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-09-30", "4.55"), "leave.balance-days");
        // Without it the credits come back.
        send(hr, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(leaveOf(ashaId) + "/openings/" + casual), "")
                .andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).containsEntry("available", 10.0);
    }

    @Test
    void theLastDayOfTheOldYearOpensTheNewOne() throws Exception {
        send(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2025-12-31", "3")).andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).as("all credits of 2026 come on top").containsEntry("available", 14.0);
    }

    @Test
    void hrCorrectsABalanceWithAReason() throws Exception {
        refused(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(casual, "2", ""), "leave.reason");
        refused(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(casual, "0", "Mistake"), "leave.balance-days");
        send(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(casual, "-2.5", "Counted twice")).andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).containsEntry("available", 8.5);
        assertThat(lines("Casual leave").getFirst()).containsEntry("kind", "ADJUSTMENT").containsEntry("note", "Counted twice");
        assertThat(told(asha, "leave.balance-changed")).isEqualTo(1);
        var path = leaveOf(ashaId) + "/kinds/" + casual + "/lines";
        assertThat(JsonPath.<List<String>>read(read(hr, path), "$[?(@.kind=='ADJUSTMENT')].note")).containsExactly("Counted twice");
        assertThat(JsonPath.<List<String>>read(read(mgr, path), "$[?(@.kind=='ADJUSTMENT')].note")).as("not for the manager").containsOnlyNulls();
        // An opening balance says what is left that evening, whatever was corrected before.
        send(hr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-11-02", "5")).andExpect(status().isNoContent());
        assertThat(kind("Casual leave")).containsEntry("available", 5.0);
        var log = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForList(
                "select summary || coalesce(changes::text, '') from audit_events where entity_type = 'Leave balance'", String.class)));
        assertThat(log).hasSize(1).allMatch(t -> t.contains("by -2.5 days") && !t.contains("Counted twice"));
        var lop = type("Loss of pay");
        refused(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(lop, "2", "Mistake"), "leave.no-balance");
    }

    @Test
    void maternityDaysAreGivenForOneCaseAndMayRunOverTheYear() throws Exception {
        var maternity = type("Maternity leave");
        rule(maternity, "PER_CASE", "84", ",\"offsCount\":true");
        var kinds = LEAVE + "/kinds";
        assertThat(JsonPath.<List<Object>>read(read(asha, kinds), "$[?(@.name=='Maternity leave')]")).isEmpty();
        assertThat(JsonPath.<List<Double>>read(read(hr, leaveOf(ashaId)), "$.kinds[?(@.byCase==true)].caseDays")).containsExactly(84.0);
        problem(ask(maternity, "2026-12-01", "2027-02-22"), "leave.by-hr");
        refused(hr, post(leaveOf(ashaId) + "/cases"), caseDays(casual, "84", "2026-12-01"), "leave.not-by-case");
        refused(hr, post(leaveOf(ashaId) + "/cases"), caseDays(maternity, "-1", "2026-12-01"), "leave.balance-days");
        send(hr, post(leaveOf(ashaId) + "/cases"), caseDays(maternity, "84", "2026-12-01")).andExpect(status().isNoContent());
        assertThat(kind("Maternity leave")).containsEntry("available", 0.0).containsEntry("toCome", 84.0)
                .containsEntry("yearStart", null);
        problem(ask(maternity, "2026-11-30", "2026-12-05"), "leave.balance");
        problem(ask(maternity, "2026-12-01", "2027-02-23"), "leave.balance");
        fine(ask(maternity, "2026-12-01", "2027-02-22"), 84);
        var id = takes(ask(maternity, "2026-12-01", "2027-02-22"));
        assertThat(lines("Maternity leave")).extracting(l -> l.get("kind") + " " + l.get("days")).containsExactly("TAKEN -84.0", "CASE 84.0");
        // In the new year the days are still one case.
        at(LocalDate.of(2027, 1, 4), 12);
        assertThat(kind("Maternity leave")).containsEntry("available", 0.0).containsEntry("taken", 84.0);
        assertThat(request(id)).containsEntry("status", "APPROVED");
    }

    @Test
    void whoSeesTheLeaveOfOthers() throws Exception {
        var ravi = person(false);
        var raviId = employee("Ravi");
        job(raviId, kochi, "2026-01-01", "ACTIVE", null);
        link(raviId, ravi);
        askedBy(ravi, ask(casual, "2026-11-10", "2026-11-10"));
        asked(ask(casual, "2026-11-05", "2026-11-05"));
        var list = "/api/v1/leave-requests";
        assertThat(JsonPath.<List<String>>read(read(hr, list), "$.items[*].request.from")).containsExactly("2026-11-10", "2026-11-05");
        assertThat(JsonPath.<List<String>>read(read(mgr, list), "$.items[*].employeeName")).containsExactly("Asha Test");
        assertThat(JsonPath.<Boolean>read(read(mgr, list), "$.canManage")).isFalse();
        mvc.perform(get(list).cookie(ravi.session())).andExpect(status().isForbidden());
        mvc.perform(get(leaveOf(raviId)).cookie(mgr.session())).andExpect(status().isForbidden());
        assertThat(JsonPath.<Boolean>read(read(mgr, leaveOf(ashaId)), "$.canManage")).isFalse();
        for (var path : List.of("/adjustments", "/cases", "/requests", "/preview")) {
            send(mgr, post(leaveOf(ashaId) + path), "{\"breakLimits\":true}").andExpect(status().isForbidden());
        }
        send(mgr, put(leaveOf(ashaId) + "/openings/" + casual), opening("2026-10-31", "4")).andExpect(status().isForbidden());
        // Filters.
        assertThat(total(hr, list + "?employeeId=" + ashaId)).isEqualTo(1);
        assertThat(total(hr, list + "?from=2026-11-06")).isEqualTo(1);
        assertThat(total(hr, list + "?to=2026-11-06")).isEqualTo(1);
        assertThat(total(hr, list + "?status=APPROVED")).isZero();
        assertThat(total(hr, list + "?status=OPEN&typeId=" + casual + "&branchId=" + kochi + "&departmentId=" + department)).isEqualTo(2);
        assertThat(total(hr, list + "?documentMissing=true")).isZero();
        // HR limited to another branch reaches nobody here.
        var pune = branch("Pune", INDIA, entity);
        var far = person(false);
        give(far, ai.coyot.hr.access.domain.BuiltinRole.HR_EXECUTIVE, ai.coyot.hr.access.domain.ScopeType.BRANCHES, List.of(UUID.fromString(pune)));
        assertThat(total(far, list)).isZero();
        send(far, post(leaveOf(ashaId) + "/adjustments"), adjustment(casual, "2", "Mistake")).andExpect(status().isForbidden());
        // The file has the same rows, without the reasons.
        var file = mvc.perform(get("/api/v1/reports/leave-requests/export?format=xlsx").cookie(hr.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(file))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(2);
        }
    }

    @Test
    void hrDoesNotManageTheirOwnLeaveButACompanyAdminMay() throws Exception {
        var ownId = employee("Hema");
        job(ownId, kochi, "2026-01-01", "ACTIVE", null);
        link(ownId, hr);
        send(hr, post(leaveOf(ownId) + "/adjustments"), adjustment(casual, "2", "For me")).andExpect(status().isForbidden());
        send(hr, post(leaveOf(ownId) + "/requests"), entry(ask(casual, "2026-11-02", "2026-11-02"), true)).andExpect(status().isForbidden());
        send(hr, put(leaveOf(ownId) + "/openings/" + casual), opening("2026-10-31", "40")).andExpect(status().isForbidden());
        assertThat(JsonPath.<Boolean>read(read(hr, leaveOf(ownId)), "$.canManage")).isFalse();
        // Nor cancel it as HR; a Company admin does that.
        var given = JsonPath.<String>read(send(admin, post(leaveOf(ownId) + "/requests"), entry(ask(casual, "2026-11-02", "2026-11-02"), true))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(), "$.id");
        var cancelPath = "/api/v1/leave-requests/" + given + "/cancel";
        assertThat(JsonPath.<List<Boolean>>read(read(hr, "/api/v1/leave-requests"), "$.items[*].canCancelForThem")).containsExactly(false);
        send(hr, post(cancelPath), cancel("2026-11-02", "2026-11-02")).andExpect(status().isForbidden());
        send(admin, post(cancelPath), cancel("2026-11-02", "2026-11-02")).andExpect(status().isNoContent());
        var bossId = employee("Boss");
        job(bossId, kochi, "2026-01-01", "ACTIVE", null);
        link(bossId, admin);
        send(admin, post(leaveOf(bossId) + "/adjustments"), adjustment(casual, "2", "Agreed")).andExpect(status().isNoContent());
        Integer noted = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where summary like 'Changed own record (as Company admin)%'", Integer.class)));
        assertThat(noted).isEqualTo(1);
    }

    @Test
    void hrOpensACertificateAndTheManagerDoesNot() throws Exception {
        var sick = type("Sick leave");
        rule(sick, "YEARLY", "6", ",\"lateDays\":3,\"documentAfterDays\":1");
        var id = asked(ask(sick, "2026-11-02", "2026-11-03"));
        var list = "/api/v1/leave-requests";
        assertThat(total(hr, list + "?documentMissing=true")).isEqualTo(1);
        upload(id, PDF).andExpect(status().isNoContent());
        assertThat(total(hr, list + "?documentMissing=true")).isZero();
        var path = list + "/" + id + "/document";
        assertThat(mvc.perform(get(path).cookie(hr.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).isEqualTo(PDF);
        mvc.perform(get(path).cookie(mgr.session())).andExpect(status().isForbidden());
        assertThat(JsonPath.<List<Boolean>>read(read(mgr, list), "$.items[*].canOpenDocument")).containsExactly(false);
        assertThat(JsonPath.<List<Boolean>>read(read(mgr, list), "$.items[*].request.documentGiven")).containsExactly(true);
        Integer opened = asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where action = 'ACCESS' and entity_type = 'Leave request'", Integer.class)));
        assertThat(opened).isEqualTo(1);
    }

    @Test
    void openingBalancesOfManyPeopleFromExcel() throws Exception {
        var ashaNumber = number(ashaId);
        var mira = number(mgrId);
        var wrong = checked(sheet(new String[] {ashaNumber, "Casual leave", "2026-10-31", "4.5"}, new String[] {ashaNumber, "casual leave", "2026-10-31", "4"},
                new String[] {"NOBODY", "Casual leave", "2026-10-31", "4"}, new String[] {mira, "Tea leave", "2026-10-31", "4"},
                new String[] {mira, "Casual leave", "2027-10-31", "4"}, new String[] {mira, "Loss of pay", "2026-10-31", "4"},
                new String[] {mira, "Casual leave", "2026-10-31", "many"}));
        assertThat(JsonPath.<Boolean>read(wrong, "$.canApply")).isFalse();
        assertThat(JsonPath.<List<String>>read(wrong, "$.issues[*].code")).containsExactlyInAnyOrder("duplicate-in-file", "employee-not-found", "not-found",
                "leave-opening-date", "leave-no-opening", "leave-days");
        var good = checked(sheet(new String[] {ashaNumber, "Casual leave", "2026-10-31", "4.5"}, new String[] {mira, "Casual leave", "2026-10-31", "-1"}));
        assertThat(kind("Casual leave")).as("the check saves nothing").containsEntry("available", 11.0);
        send(hr, post("/api/v1/imports/batches/" + JsonPath.<String>read(good, "$.id") + "/apply"), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(2));
        assertThat(kind("Casual leave")).containsEntry("available", 5.5);
        assertThat(JsonPath.<List<Double>>read(read(hr, leaveOf(mgrId)), "$.kinds[*].kind.balance.available")).containsExactly(0.0);
        var again = checked(sheet(new String[][] {{ashaNumber, "Casual leave", "2026-10-31", "9"}}));
        assertThat(JsonPath.<List<String>>read(again, "$.issues[*].code")).containsExactly("leave-opening-exists");
    }

    // ----- who approves: department head, HR of the branch, different steps -----

    private static final String CHAINS = "/api/v1/approvals/chains/leave.request";
    private static final String MANAGER = "{\"kind\":\"REPORTING_MANAGER\"}";
    private static final String HEAD = "{\"kind\":\"DEPARTMENT_HEAD\"}";
    private static final String HR = "{\"kind\":\"ROLE\",\"builtin\":\"HR_MANAGER\"}";
    private static final ai.coyot.hr.access.domain.BuiltinRole HR_ROLE = ai.coyot.hr.access.domain.BuiltinRole.HR_MANAGER;
    private static final ai.coyot.hr.access.domain.ScopeType BRANCHES = ai.coyot.hr.access.domain.ScopeType.BRANCHES;

    private void standard(String... steps) throws Exception {
        send(admin, put(CHAINS), "{\"steps\":[" + String.join(",", steps) + "]}").andExpect(status().isNoContent());
    }

    private static String group(String branches, String departments, String kinds, String... steps) {
        return "{\"branchIds\":[" + branches + "],\"departmentIds\":[" + departments + "],\"kindIds\":[" + kinds + "],\"steps\":["
                + String.join(",", steps) + "]}";
    }

    private static String q(String id) {
        return "\"" + id + "\"";
    }

    private void head(String departmentId, String name, String employeeId) throws Exception {
        var version = JsonPath.<List<Integer>>read(read(admin, ORG + "/departments"), "$.items[?(@.id=='" + departmentId + "')].version").getFirst();
        send(admin, put(ORG + "/departments/" + departmentId), "{\"name\":\"" + name + "\",\"headId\":"
                + (employeeId == null ? "null" : q(employeeId)) + ",\"version\":" + version + "}").andExpect(status().isOk());
    }

    private Person staff(String name, String branch, String manager) throws Exception {
        var who = person(false);
        var id = employee(name);
        job(id, branch, "2026-01-01", "ACTIVE", manager);
        link(id, who);
        return who;
    }

    private String approval(String requestId) throws Exception {
        return (String) request(requestId).get("approvalRequestId");
    }

    private List<String> kindsOfSteps(Person who, String approval) throws Exception {
        return JsonPath.read(read(who, APPROVALS + approval), "$.steps[*].kind");
    }

    private String note(String approval) throws Exception {
        return JsonPath.read(read(admin, APPROVALS + approval), "$.request.waitingOn.resolveNote");
    }

    @Test
    void leaveGoesToTheManagerThenTheDepartmentHeadThenOnlyTheHrOfTheBranch() throws Exception {
        var calicut = branch("Calicut", INDIA, entity);
        var hema = person(false);
        var hemaId = employee("Hema");
        job(hemaId, calicut, "2026-01-01", "ACTIVE", null);
        link(hemaId, hema);
        head(department, "Care", hemaId);
        assertThat(JsonPath.<List<String>>read(read(admin, ORG + "/departments"), "$.items[*].headName")).containsExactly("Hema Test");
        var hrCalicut = person(false);
        give(hr, HR_ROLE, BRANCHES, List.of(UUID.fromString(kochi)));
        give(hrCalicut, HR_ROLE, BRANCHES, List.of(UUID.fromString(calicut)));
        standard(MANAGER, HEAD, HR);

        var approval = approval(asked(ask(casual, "2026-11-05", "2026-11-05")));
        assertThat(inbox(mgr)).containsExactly(approval);
        assertThat(inbox(hema)).isEmpty();
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        assertThat(inbox(hema)).containsExactly(approval);
        assertThat(inbox(hr)).isEmpty();
        approve(hema, approval).andExpect(status().is2xxSuccessful());
        assertThat(inbox(hr)).containsExactly(approval);
        assertThat(told(hr, "approval.requested")).isEqualTo(1);
        // The HR manager of the other branch is not asked, not told, cannot open it and cannot decide it.
        assertThat(inbox(hrCalicut)).isEmpty();
        assertThat(told(hrCalicut, "approval.requested")).isZero();
        mvc.perform(get(APPROVALS + approval).cookie(hrCalicut.session())).andExpect(status().isNotFound());
        approve(hrCalicut, approval).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("approval.not-allowed"));
        // Someone who moves to the other branch while it waits is decided there.
        job(ashaId, calicut, "2026-11-02", "ACTIVE", mgrId);
        assertThat(inbox(hr)).isEmpty();
        assertThat(inbox(hrCalicut)).containsExactly(approval);
        approve(hrCalicut, approval).andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(read(asha, APPROVALS + approval), "$.request.status")).isEqualTo("APPROVED");
    }

    @Test
    void hrOfTheWholeCompanyCoversEveryoneAndLimitsByDepartmentAndLegalCompanyCountToo() throws Exception {
        var whole = person(false);
        give(whole, HR_ROLE, ai.coyot.hr.access.domain.ScopeType.COMPANY, List.of());
        give(hr, HR_ROLE, ai.coyot.hr.access.domain.ScopeType.DEPARTMENTS, List.of(UUID.fromString(department)));
        var ofEntity = person(false);
        give(ofEntity, HR_ROLE, ai.coyot.hr.access.domain.ScopeType.LEGAL_ENTITIES, List.of(UUID.fromString(entity)));
        var elsewhere = person(false);
        give(elsewhere, HR_ROLE, ai.coyot.hr.access.domain.ScopeType.DEPARTMENTS,
                List.of(UUID.fromString(created(ORG + "/departments", "{\"name\":\"Accounts\"}"))));
        standard(HR);
        var approval = approval(asked(ask(casual, "2026-11-05", "2026-11-05")));
        for (var who : List.of(whole, hr, ofEntity)) {
            assertThat(inbox(who)).containsExactly(approval);
        }
        assertThat(inbox(elsewhere)).isEmpty();
        approve(whole, approval).andExpect(status().is2xxSuccessful());
        assertThat(inbox(hr)).isEmpty();
    }

    @Test
    void withNobodyForTheBranchOrNoHeadTheCompanyAdminsDecideAndTheHistorySaysWhy() throws Exception {
        give(hr, HR_ROLE, BRANCHES, List.of(UUID.fromString(branch("Calicut", INDIA, entity))));
        standard(HR);
        var first = approval(asked(ask(casual, "2026-11-05", "2026-11-05")));
        assertThat(inbox(hr)).isEmpty();
        assertThat(inbox(admin)).contains(first);
        assertThat(note(first)).isEqualTo("role.elsewhere:b:HR_MANAGER");
        standard(HEAD);
        var second = approval(asked(ask(casual, "2026-11-06", "2026-11-06")));
        assertThat(note(second)).isEqualTo("head.missing");
        // The head's own request goes to the Company admins.
        head(department, "Care", ashaId);
        var third = approval(asked(ask(casual, "2026-11-09", "2026-11-09")));
        assertThat(note(third)).isEqualTo("head.self");
        assertThat(inbox(asha)).isEmpty();
        // A head who has no sign-in cannot decide.
        var none = employee("Nila");
        job(none, kochi, "2026-01-01", "ACTIVE", null);
        head(department, "Care", none);
        assertThat(note(approval(asked(ask(casual, "2026-11-10", "2026-11-10"))))).isEqualTo("head.missing");
    }

    @Test
    void aHeadWhoIsAlsoTheManagerApprovesOnce() throws Exception {
        head(department, "Care", mgrId);
        standard(MANAGER, HEAD);
        var approval = approval(asked(ask(casual, "2026-11-05", "2026-11-05")));
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        assertThat(JsonPath.<String>read(read(asha, APPROVALS + approval), "$.request.status")).isEqualTo("APPROVED");
    }

    @Test
    void theHeadOfADepartmentWorksInThisCompany() throws Exception {
        var version = "\"version\":0}";
        refused(admin, put(ORG + "/departments/" + department), "{\"name\":\"Care\",\"headId\":" + q(UUID.randomUUID().toString()) + "," + version, "department.head");
        var left = employee("Lata");
        job(left, kochi, "2026-01-01", "ACTIVE", null);
        job(left, kochi, "2026-06-01", "EXITED", null);
        refused(admin, put(ORG + "/departments/" + department), "{\"name\":\"Care\",\"headId\":" + q(left) + "," + version, "department.head");
        // An employee of another company is not found, so not accepted.
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var mine = company;
        company = other;
        var otherAdmin = person(true);
        company = mine;
        var made = JsonPath.<String>read(send(otherAdmin, post(ORG + "/departments"), "{\"name\":\"X\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        refused(otherAdmin, put(ORG + "/departments/" + made), "{\"name\":\"X\",\"headId\":" + q(mgrId) + "," + version, "department.head");
        // Taking the head away again.
        head(department, "Care", mgrId);
        head(department, "Care", null);
        assertThat(JsonPath.<List<String>>read(read(admin, ORG + "/departments"), "$.items[*].headId")).containsOnlyNulls();
    }

    @Test
    void aGroupAndAKindOfLeaveCanHaveTheirOwnStepsAndTheFirstThatFitsIsUsed() throws Exception {
        var sick = type("Sick leave");
        rule(sick, "MONTHLY", "12", "");
        var care = department;
        department = created(ORG + "/departments", "{\"name\":\"Accounts\"}");
        var ravi = staff("Ravi", kochi, mgrId);
        department = care;
        standard(MANAGER);
        var nursing = created(CHAINS + "/groups", group("", q(care), "", MANAGER, HEAD, HR));
        var sickOnly = created(CHAINS + "/groups", group("", "", q(sick), MANAGER, "{\"kind\":\"COMPANY_ADMINS\"}"));

        var three = List.of("REPORTING_MANAGER", "DEPARTMENT_HEAD", "ROLE");
        var two = List.of("REPORTING_MANAGER", "COMPANY_ADMINS");
        assertThat(kindsOfSteps(asha, approval(asked(ask(casual, "2026-11-05", "2026-11-05"))))).isEqualTo(three);
        assertThat(kindsOfSteps(asha, approval(asked(ask(sick, "2026-11-06", "2026-11-06"))))).as("the first row fits").isEqualTo(three);
        askedBy(ravi, ask(casual, "2026-11-05", "2026-11-05"));
        askedBy(ravi, ask(sick, "2026-11-06", "2026-11-06"));
        var ravis = JsonPath.<List<String>>read(read(ravi, LEAVE + "/requests"), "$[?(@.from=='2026-11-05')].approvalRequestId").getFirst();
        assertThat(kindsOfSteps(ravi, ravis)).as("the standard").containsExactly("REPORTING_MANAGER");
        ravis = JsonPath.<List<String>>read(read(ravi, LEAVE + "/requests"), "$[?(@.from=='2026-11-06')].approvalRequestId").getFirst();
        assertThat(kindsOfSteps(ravi, ravis)).isEqualTo(two);

        // With the sick leave row on top, a nurse's sick leave follows it too.
        send(admin, put(CHAINS + "/group-order"), "{\"ids\":[" + q(sickOnly) + "," + q(nursing) + "]}").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(read(admin, "/api/v1/approvals/chains"), "$[?(@.type=='leave.request')].groups[*].id"))
                .containsExactly(sickOnly, nursing);
        var approval = approval(asked(ask(sick, "2026-11-09", "2026-11-09")));
        assertThat(kindsOfSteps(asha, approval)).isEqualTo(two);

        // Sent back and changed to casual leave: the steps are chosen again.
        send(mgr, post(APPROVALS + approval + "/send-back"), "{\"note\":\"Not sick\"}").andExpect(status().is2xxSuccessful());
        var id = JsonPath.<List<String>>read(read(asha, LEAVE + "/requests"), "$[?(@.approvalRequestId=='" + approval + "')].id").getFirst();
        send(asha, put(LEAVE + "/requests/" + id), ask(casual, "2026-11-09", "2026-11-09")).andExpect(status().is2xxSuccessful());
        assertThat(kindsOfSteps(asha, approval)).isEqualTo(three);

        // Removed, the request under way keeps its steps and the next one follows the standard.
        send(admin, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(CHAINS + "/groups/" + nursing), "")
                .andExpect(status().isNoContent());
        assertThat(kindsOfSteps(asha, approval)).isEqualTo(three);
        assertThat(kindsOfSteps(asha, approval(asked(ask(casual, "2026-11-10", "2026-11-10"))))).containsExactly("REPORTING_MANAGER");
    }

    @Test
    void cancellingLeaveCanAlsoHaveStepsForAKindAndABranch() throws Exception {
        var groups = "/api/v1/approvals/chains/leave.cancellation/groups";
        created(groups, group(q(branch("Calicut", INDIA, entity)), "", q(casual), HR));
        var fits = created(groups, group(q(kochi), "", q(casual), MANAGER, HR));
        var id = taken("2026-11-02", "2026-11-03"); // has begun, so cancelling asks
        assertThat(cancelled(id, "2026-11-03", "2026-11-03")).isFalse();
        var approval = inbox(mgr).getFirst();
        assertThat(kindsOfSteps(mgr, approval)).containsExactly("REPORTING_MANAGER", "ROLE");
        send(admin, put(groups + "/" + fits), group("", q(department), "", HR)).andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(read(admin, "/api/v1/approvals/chains"),
                "$[?(@.type=='leave.cancellation')].groups[1].departmentIds[*]")).containsExactly(department);
    }

    @Test
    void differentStepsAreCheckedAndBelongToOneCompany() throws Exception {
        refused(admin, post(CHAINS + "/groups"), group("", "", "", MANAGER), "chain.who");
        refused(admin, post(CHAINS + "/groups"), group("", q(kochi), "", MANAGER), "chain.who-unknown");
        refused(admin, post(CHAINS + "/groups"), group("", "", q("nope"), MANAGER), "chain.who-unknown");
        refused(admin, post(CHAINS + "/groups"), group(q(kochi), "", ""), "chain.empty");
        refused(admin, post("/api/v1/approvals/chains/general.request/groups"), group("", "", q(casual), MANAGER), "chain.who-unknown");
        send(asha, post(CHAINS + "/groups"), group(q(kochi), "", "", MANAGER)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/approvals/chains/places").cookie(asha.session())).andExpect(status().isForbidden());
        assertThat(JsonPath.<List<String>>read(read(admin, "/api/v1/approvals/chains/places"), "$.branches[*].name")).containsExactly("Kochi");
        var id = created(CHAINS + "/groups", group(q(kochi), "", "", MANAGER));
        refused(admin, put(CHAINS + "/group-order"), "{\"ids\":[]}", "chain.changed");
        // Putting the standard steps back leaves the different ones alone.
        standard(HR);
        send(admin, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(CHAINS), "").andExpect(status().isNoContent());
        assertThat(JsonPath.<List<String>>read(read(admin, "/api/v1/approvals/chains"), "$[?(@.type=='leave.request')].groups[*].id")).containsExactly(id);

        var mine = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var otherAdmin = person(true);
        company = mine;
        assertThat(JsonPath.<List<String>>read(read(otherAdmin, "/api/v1/approvals/chains"), "$[*].groups[*].id")).isEmpty();
        refused(otherAdmin, put(CHAINS + "/groups/" + id), group("", "", q(UUID.randomUUID().toString()), MANAGER), "chain.who-unknown");
        refused(otherAdmin, post(CHAINS + "/groups"), group(q(kochi), "", "", MANAGER), "chain.who-unknown");
        refused(otherAdmin, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(CHAINS + "/groups/" + id), "", "chain.changed");
        assertThat(kindsOfSteps(asha, approval(asked(ask(casual, "2026-11-05", "2026-11-05"))))).containsExactly("REPORTING_MANAGER");
    }

    // ----- other people and other companies -----

    @Test
    void nobodyReachesAnotherPersonsLeave() throws Exception {
        var id = taken("2026-11-05", "2026-11-05");
        send(mgr, put(LEAVE + "/requests/" + id), ask(casual, "2026-11-05", "2026-11-05")).andExpect(status().isNotFound());
        send(mgr, post(LEAVE + "/requests/" + id + "/withdraw"), "").andExpect(status().isNotFound());
        send(mgr, post(LEAVE + "/requests/" + id + "/cancel"), cancel("2026-11-05", "2026-11-05")).andExpect(status().isNotFound());
        send(mgr, post(LEAVE + "/requests/" + id + "/cancellation/withdraw"), "").andExpect(status().isNotFound());
        assertThat(JsonPath.<List<Object>>read(read(mgr, LEAVE + "/requests"), "$")).isEmpty();
        // Someone who signs in but has no employee record.
        refused(hr, post(LEAVE + "/requests"), ask(casual, "2026-11-05", "2026-11-05"), "leave.no-record");
        mvc.perform(get(LEAVE + "/requests")).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherCompanyCannotReadChangeOrDeleteAnything() throws Exception {
        var id = UUID.fromString(taken("2026-11-05", "2026-11-05"));
        at(LocalDate.of(2026, 11, 5), 12);
        cancelled(id.toString(), "2026-11-05", "2026-11-05");
        send(hr, put(leaveOf(mgrId) + "/openings/" + casual), opening("2026-10-31", "4")).andExpect(status().isNoContent());
        rule(casual, "MONTHLY", "12", CARRY_30);
        at(LocalDate.of(2026, 12, 10), 12);
        send(hr, put(leaveOf(ashaId) + "/payouts/" + casual), wish("2026-01-01", "2")).andExpect(status().isNoContent());
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var jdbc = new JdbcTemplate(dataSource);
        inCompany(other, () -> {
            assertThat(requestRows.findById(id)).isEmpty();
            assertThat(dayRows.findByRequestIdOrderByLeaveDateAsc(id)).isEmpty();
            assertThat(cancellationRows.findByRequestIdInOrderByCreatedAtAsc(List.of(id))).isEmpty();
            assertThat(lineRows.findByRequestId(id)).isEmpty();
            assertThat(openingRows.findByEmployeeIdAndLeaveTypeId(UUID.fromString(mgrId), UUID.fromString(casual))).isEmpty();
            assertThat(payoutRows.findByEmployeeIdAndLeaveTypeIdAndYearStart(UUID.fromString(ashaId), UUID.fromString(casual), LocalDate.of(2026, 1, 1))).isEmpty();
            return null;
        });
        for (var table : List.of("leave_requests", "leave_request_days", "leave_cancellations", "leave_balance_lines", "leave_openings", "leave_payouts")) {
            assertThat(inCompany(other, () -> jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?", Integer.class, company))).as(table).isZero();
            assertThat(inCompany(company, () -> jdbc.queryForObject("select count(*) from " + table, Integer.class))).as(table).isPositive();
            if (!table.equals("leave_balance_lines")) { // nobody changes or deletes those
                assertThat(inCompany(other, () -> jdbc.update("update " + table + " set updated_by = null where tenant_id = ?", company))).as(table).isZero();
                assertThat(inCompany(other, () -> jdbc.update("delete from " + table + " where tenant_id = ?", company))).as(table).isZero();
            }
        }
        assertThatThrownBy(() -> inCompany(other, () -> jdbc.update("""
                insert into leave_balance_lines (id, tenant_id, employee_id, leave_type_id, year_start, line_date, kind, days, created_at, updated_at, version)
                values (uuidv7(), ?, ?, ?, '2026-01-01', '2026-01-01', 'CREDIT', 5, now(), now(), 0)""", company, UUID.fromString(ashaId),
                UUID.fromString(casual)))).hasStackTraceContaining("row-level security");
    }

    // ----- helpers of this test -----

    private static String leaveOf(String employeeId) {
        return "/api/v1/employees/" + employeeId + "/leave";
    }

    private static String opening(String date, String days) {
        return "{\"date\":\"" + date + "\",\"days\":" + days + "}";
    }

    private static String wish(String yearStart, String days) {
        return "{\"yearStart\":\"" + yearStart + "\",\"days\":" + days + "}";
    }

    /** What HR sees of the year end of one kind of leave of Asha; null when there is nothing to see. */
    private Map<String, Object> yearEnd(String name) throws Exception {
        return JsonPath.<List<Map<String, Map<String, Object>>>>read(read(hr, leaveOf(ashaId)), "$.kinds[?(@.kind.name=='" + name + "')]").getFirst().get("yearEnd");
    }

    /** The lines the year end wrote for Asha in a leave year, added up by kind; those that came to nothing are left out. */
    private Map<String, Double> closing(String name, int year) throws Exception {
        var typeId = UUID.fromString(type(name));
        var out = new java.util.TreeMap<String, Double>();
        inCompany(company, () -> lineRows.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(UUID.fromString(ashaId), typeId,
                LocalDate.of(year, 1, 1))).stream().filter(l -> l.getKind().ofYearEnd())
                .forEach(l -> out.merge(l.getKind().name(), l.getDays().doubleValue(), Double::sum));
        out.values().removeIf(d -> d == 0);
        return out;
    }

    private static String adjustment(String type, String days, String reason) {
        return "{\"leaveTypeId\":\"" + type + "\",\"days\":" + days + ",\"reason\":\"" + reason + "\"}";
    }

    private static String caseDays(String type, String days, String from) {
        return "{\"leaveTypeId\":\"" + type + "\",\"days\":" + days + ",\"from\":\"" + from + "\",\"reason\":\"First child\"}";
    }

    private static String entry(String ask, boolean breakLimits) {
        return "{\"leave\":" + ask + ",\"breakLimits\":" + breakLimits + "}";
    }

    private String entered(String ask, boolean breakLimits) throws Exception {
        return JsonPath.read(send(hr, post(leaveOf(ashaId) + "/requests"), entry(ask, breakLimits)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(), "$.id");
    }

    private String hrPreview(String employeeId, String body) throws Exception {
        return send(hr, post(leaveOf(employeeId) + "/preview"), body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private int total(Person who, String path) throws Exception {
        return JsonPath.read(read(who, path), "$.total");
    }

    private int told(Person who, String type) {
        return asCompany(() -> transaction.execute(tx -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from notifications where user_id = ? and type = ?", Integer.class, who.id(), type)));
    }

    private void give(Person who, ai.coyot.hr.access.domain.BuiltinRole role, ai.coyot.hr.access.domain.ScopeType scope, List<UUID> where) {
        TenantContext.runAs(new TenantContext.Scope(admin.id(), company, Set.of(ai.coyot.hr.tenancy.application.Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(),
                    List.of(new ai.coyot.hr.access.application.RoleService.Assignment(role, null, scope, where)));
            return null;
        });
    }

    private String number(String employeeId) {
        return asCompany(() -> employees.findById(UUID.fromString(employeeId)).orElseThrow().getEmployeeNumber());
    }

    private static byte[] sheet(String[]... rows) throws java.io.IOException {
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

    private String checked(byte[] file) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/imports/leave-openings/check")
                .file(new MockMultipartFile("file", "openings.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file))
                .cookie(hr.session()).with(csrf())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void at(LocalDate date, int hour) {
        // The hourly job has run every day until then.
        for (var day = clock.now.atZone(INDIA).toLocalDate(); !day.isAfter(date); day = day.plusDays(1)) {
            clock.now = day.atTime(hour, 0).atZone(INDIA).toInstant();
            asCompany(batch::calculateClosedDays);
        }
    }

    private String type(String name) throws Exception {
        return JsonPath.<List<String>>read(read(admin, "/api/v1/leave-types"), "$[?(@.name=='" + name + "')].id").getFirst();
    }

    /** Puts a kind of leave in the policy from 1 January; {@code more} overrides fields (the last one wins). */
    private void rule(String type, String credit, String days, String more) throws Exception {
        rule(type, credit, days, more, "2026-01-01");
    }

    private void rule(String type, String credit, String days, String more, String from) throws Exception {
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/leave-policies/" + policy), "$.policy.version");
        send(admin, put("/api/v1/leave-policies/" + policy + "/rules/" + type), "{\"included\":true,\"validFrom\":\"" + from + "\",\"version\":" + version
                + ",\"rule\":{\"credit\":\"" + credit + "\",\"days\":" + days + ",\"usable\":\"FIRST_DAY\",\"minDays\":0.5,\"halfDays\":true"
                + ",\"noticeDays\":0,\"lateDays\":0,\"offsCount\":false,\"belowZeroDays\":0,\"carryDays\":0,\"encashRest\":false,\"encashOnExit\":false"
                + more + "}}").andExpect(status().isNoContent());
    }

    private static String ask(String type, String from, String to) {
        return "{\"leaveTypeId\":\"" + type + "\",\"from\":\"" + from + "\",\"to\":\"" + to
                + "\",\"fromPart\":\"FULL\",\"toPart\":\"FULL\",\"reason\":\"Family\"}";
    }

    private static String half(String type, String day, String part) {
        return ask(type, day, day).replace("FULL", part);
    }

    private static String cancel(String from, String to) {
        return "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"reason\":\"Plans changed\"}";
    }

    private String asked(String body) throws Exception {
        return askedBy(asha, body);
    }

    private String askedBy(Person who, String body) throws Exception {
        return JsonPath.read(send(who, post(LEAVE + "/requests"), body).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.id");
    }

    private String takes(String body) throws Exception {
        var id = asked(body);
        approveAll((String) request(id).get("approvalRequestId"));
        return id;
    }

    private String taken(String from, String to) throws Exception {
        return takes(ask(casual, from, to));
    }

    private void approveAll(String approval) throws Exception {
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        approve(hr, approval).andExpect(status().is2xxSuccessful());
    }

    private ResultActions approve(Person who, String approval) throws Exception {
        return send(who, post(APPROVALS + approval + "/approve"), "{}");
    }

    private boolean cancelled(String id, String from, String to) throws Exception {
        return JsonPath.read(send(asha, post(LEAVE + "/requests/" + id + "/cancel"), cancel(from, to)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.done");
    }

    private String preview(String body) throws Exception {
        return send(asha, post(LEAVE + "/preview"), body).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void fine(String body, double days) throws Exception {
        var text = preview(body);
        assertThat(JsonPath.<Map<String, Object>>read(text, "$").get("problem")).as(text).isNull();
        assertThat(JsonPath.<Double>read(text, "$.days")).isEqualTo(days);
    }

    private void problem(String body, String code, String... items) throws Exception {
        var text = preview(body);
        assertThat(JsonPath.<Map<String, Object>>read(text, "$").get("problem")).as(text).isEqualTo(code);
        if (items.length > 0) {
            assertThat(JsonPath.<List<String>>read(text, "$.problemItems")).containsExactly(items);
        }
    }

    private Map<String, Object> kind(String name) throws Exception {
        return JsonPath.<List<Map<String, Object>>>read(read(asha, LEAVE + "/kinds"), "$[?(@.name=='" + name + "')].balance").getFirst();
    }

    private List<Map<String, Object>> lines(String name) throws Exception {
        return JsonPath.read(read(asha, LEAVE + "/kinds/" + type(name) + "/lines"), "$");
    }

    private Map<String, Object> request(String id) throws Exception {
        return JsonPath.<List<Map<String, Object>>>read(read(asha, LEAVE + "/requests"), "$[?(@.id=='" + id + "')]").getFirst();
    }

    private List<String> inbox(Person who) throws Exception {
        return JsonPath.read(read(who, "/api/v1/approvals/inbox"), "$.items[*].id");
    }

    private String statusOf(LocalDate date) throws Exception {
        return JsonPath.read(day(ashaId, date), "$.status");
    }

    private String totals(String from, String to) throws Exception {
        return read(admin, "/api/v1/attendance/totals?from=" + from + "&to=" + to);
    }

    private void punches(String date, String in, String out) throws Exception {
        hrPunch(ashaId, "IN", LocalDate.parse(date), in);
        hrPunch(ashaId, "OUT", LocalDate.parse(date), out);
    }

    private String calendar;

    private void holiday(String date) throws Exception {
        if (calendar == null) {
            calendar = created("/api/v1/holiday-calendars", "{\"name\":\"Kochi\",\"year\":2026,\"optionalLimit\":0}");
            send(admin, put("/api/v1/holiday-calendars/" + calendar + "/branches"), "{\"branchIds\":[\"" + kochi + "\"]}").andExpect(status().isNoContent());
        }
        created("/api/v1/holiday-calendars/" + calendar + "/holidays", "{\"date\":\"" + date + "\",\"name\":\"Founders day\",\"optional\":false}");
    }

    private ResultActions upload(String id, byte[] bytes) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart(LEAVE + "/requests/" + id + "/document")
                .file(new MockMultipartFile("file", "certificate.pdf", "application/pdf", bytes)).cookie(asha.session()).with(csrf()));
    }

    private void refused(Person who, MockHttpServletRequestBuilder request, String body, String code) throws Exception {
        send(who, request, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    /** Runs the credit job for this company, as the scheduler does, and returns how many lines it added. */
    private int creditJob() throws Exception {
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

    private <T> T inCompany(UUID which, java.util.function.Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, which), () -> transaction.execute(tx -> work.get()));
    }

    private void everyHour(LocalDateTime from, LocalDateTime to, ZoneId zone) {
        for (var at = from; !at.isAfter(to); at = at.plusHours(1)) {
            clock.now = at.atZone(zone).toInstant();
            asCompany(batch::calculateClosedDays);
        }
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

    private ResultActions lock(String month) throws Exception {
        return send(admin, post("/api/v1/attendance/months/lock"), "{\"legalEntityId\":\"" + entity + "\",\"month\":\"" + month + "\"}");
    }

    private String entity(String name) throws Exception {
        return created(ORG + "/legal-entities", "{\"name\":\"" + name + "\",\"countryCode\":\"IN\",\"currency\":\"INR\","
                + "\"fiscalYearStartMonth\":4,\"registrations\":{\"PAN\":\"AAAAA0000A\",\"TAN\":\"\"}}");
    }

    private String branch(String name, ZoneId zone, String legalEntity) throws Exception {
        return created(ORG + "/branches", "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + legalEntity + "\",\"timeZone\":\""
                + zone + "\",\"weeklyOffs\":[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}],\"weeklyOffsFrom\":\"2026-01-01\"}");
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

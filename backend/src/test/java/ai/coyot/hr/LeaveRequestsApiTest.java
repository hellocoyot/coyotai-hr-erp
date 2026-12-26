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
        // December's credit was missed (nobody looked and no job ran): it is added to the old year now.
        assertThat(inCompany(company, () -> lineRows.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(UUID.fromString(ashaId),
                UUID.fromString(casual), LocalDate.of(2026, 1, 1)))).hasSize(12);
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

    /** The engine never leaves a step out: one person in both steps decides twice, once for each. */
    @Test
    void whoIsBothReportingManagerAndHrManagerDecidesTwice() throws Exception {
        TenantContext.runAs(new TenantContext.Scope(admin.id(), company, Set.of(ai.coyot.hr.tenancy.application.Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(mgr.id()).orElseThrow(),
                    List.of(new ai.coyot.hr.access.application.RoleService.Assignment(ai.coyot.hr.access.domain.BuiltinRole.HR_MANAGER, null,
                            ai.coyot.hr.access.domain.ScopeType.COMPANY, List.of())));
            return null;
        });
        var id = asked(ask(casual, "2026-11-05", "2026-11-05"));
        var approval = (String) request(id).get("approvalRequestId");
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        assertThat(request(id)).containsEntry("status", "WAITING");
        assertThat(inbox(mgr)).containsExactly(approval);
        assertThat(inbox(hr)).as("any other HR manager may take the second step").containsExactly(approval);
        approve(mgr, approval).andExpect(status().is2xxSuccessful());
        assertThat(request(id)).containsEntry("status", "APPROVED");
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
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var jdbc = new JdbcTemplate(dataSource);
        inCompany(other, () -> {
            assertThat(requestRows.findById(id)).isEmpty();
            assertThat(dayRows.findByRequestIdOrderByLeaveDateAsc(id)).isEmpty();
            assertThat(cancellationRows.findByRequestIdInOrderByCreatedAtAsc(List.of(id))).isEmpty();
            assertThat(lineRows.findByRequestId(id)).isEmpty();
            return null;
        });
        for (var table : List.of("leave_requests", "leave_request_days", "leave_cancellations", "leave_balance_lines")) {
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

package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Compensatory off from the punch through the approval into the balance, its use and its expiry. The shift is 9 to 18
 * with 8 hours for a full and 4 for a half day; Sunday 3 January 2027 is the first day off that is worked (from
 * 25 December 2026 on, such work needs an approval).
 */
class CompOffApiTest extends LeaveApiSupport {

    private static final String NAME = "Compensatory off";
    private static final LocalDate SUNDAY = LocalDate.of(2027, 1, 3);

    @Autowired ai.coyot.hr.leave.infrastructure.LeaveExpiryReminderRepository reminderRows;

    private String off;

    @BeforeEach
    void compOff() throws Exception {
        at(LocalDate.of(2026, 12, 28), 12);
        off = type(NAME);
        rule(off, "WORKED", "null", ",\"compOffValidDays\":60");
    }

    @Test
    void approvedWorkIsEarnedUsedAndExpires() throws Exception {
        assertThat(shown()).as("nothing to show yet").isFalse();
        work(SUNDAY, "09:00", "18:00");
        assertThat(shown()).as("the work still waits for the manager").isFalse();
        approveWork();
        assertThat(kind(NAME)).containsEntry("available", 1.0).containsEntry("credited", 1.0).containsEntry("expiring", 1.0)
                .containsEntry("expiringOn", "2027-03-04").containsEntry("yearStart", null);
        assertThat(lines(NAME)).hasSize(1).first().satisfies(l -> assertThat(l).containsEntry("kind", "EARNED").containsEntry("date", "2027-01-03")
                .containsEntry("days", 1.0).containsEntry("usableUntil", "2027-03-04"));
        creditJob();
        assertThat(creditJob()).as("the job adds nothing twice").isZero();
        // The last valid day is fine; the day after is not.
        fine(ask(off, "2027-03-04", "2027-03-04"), 1.0);
        problem(ask(off, "2027-03-05", "2027-03-05"), "leave.comp-off", "2027-03-05");
        problem(ask(off, "2027-01-07", "2027-01-08"), "leave.comp-off", "2027-01-08");
        var id = asked(half(off, "2027-01-07", "FIRST"));
        assertThat(kind(NAME)).containsEntry("available", 0.5).containsEntry("waiting", 0.5);
        assertThat(JsonPath.<String>read(read(mgr, "/api/v1/approvals/" + request(id).get("approvalRequestId")), "$.payload['Balance after this leave']"))
                .isEqualTo("0.5 days");
        approveAll((String) request(id).get("approvalRequestId"));
        at(LocalDate.of(2027, 1, 7), 23);
        assertThat(JsonPath.<Double>read(day(ashaId, LocalDate.of(2027, 1, 7)), "$.paidLeaveDays")).isEqualTo(0.5);
        at(LocalDate.of(2027, 3, 4), 12);
        assertThat(kind(NAME)).containsEntry("available", 0.5);
        at(LocalDate.of(2027, 3, 5), 12);
        assertThat(kind(NAME)).containsEntry("available", 0.0);
        assertThat(lines(NAME)).extracting(l -> l.get("kind") + " " + l.get("date") + " " + l.get("days"))
                .contains("EXPIRED 2027-03-05 -0.5").hasSize(3);
        assertThat(earned().getFirst()).containsEntry("used", 0.5).containsEntry("left", 0.5).containsEntry("expired", true);
    }

    /** Half a day of leave, the other half worked, and overtime that was asked for after it. */
    @Test
    void halfADayOfLeaveAndPlannedOvertimeEachCountOnce() throws Exception {
        var date = LocalDate.of(2027, 1, 7);
        takes(half(casual, date.toString(), "FIRST"));
        var made = send(mgr, post("/api/v1/attendance/extra-work"), "{\"employeeId\":\"" + ashaId + "\",\"kind\":\"OVERTIME\",\"date\":\"" + date
                + "\",\"startTime\":\"18:00\",\"endTime\":\"20:00\",\"reason\":\"Year end\"}").andExpect(status().isCreated()).andReturn();
        var id = JsonPath.<String>read(made.getResponse().getContentAsString(), "$.id");
        send(asha, post("/api/v1/attendance/extra-work/" + id + "/answer"), "{\"accept\":true}").andExpect(status().isNoContent());
        at(date.plusDays(1), 12);
        punches(date.toString(), "13:30", "20:00");
        var day = day(ashaId, date);
        assertThat(JsonPath.<String>read(day, "$.status")).as(day).isEqualTo("PRESENT");
        assertThat(JsonPath.<Double>read(day, "$.paidLeaveDays")).isEqualTo(0.5);
        assertThat(JsonPath.<Integer>read(day, "$.lateMinutes")).isZero();
        assertThat(JsonPath.<Integer>read(day, "$.workedMinutes")).isEqualTo(240);
        assertThat(JsonPath.<Integer>read(day, "$.extraWork[0].overtimeMinutes")).isEqualTo(120);
    }

    @Test
    void theHoursOfTheShiftDecide() throws Exception {
        work(SUNDAY, "09:00", "12:59"); // 3:59
        work(SUNDAY.plusWeeks(1), "09:00", "13:00"); // 4:00
        work(SUNDAY.plusWeeks(2), "09:00", "17:49"); // 7:49 after the break, and more than the grace early
        work(SUNDAY.plusWeeks(3), "09:00", "18:00"); // 8:00
        while (!inbox(mgr).isEmpty()) {
            approveWork();
        }
        assertThat(earned()).extracting(e -> e.get("worked") + " " + e.get("days"))
                .containsExactly("2027-01-24 1.0", "2027-01-17 0.5", "2027-01-10 0.5");
    }

    @Test
    void aHolidayOnAWeeklyOffEarnsOnceAndAPolicyWithoutCompOffNothing() throws Exception {
        holiday("2027-01-03");
        holiday("2027-01-05");
        work(SUNDAY, "09:00", "18:00");
        approveWork();
        work(LocalDate.of(2027, 1, 5), "09:00", "18:00");
        approveWork();
        assertThat(kind(NAME)).containsEntry("available", 2.0);
        // From 15 November the policy gives none any more: earlier days stay and can still be used.
        send(admin, put("/api/v1/leave-policies/" + policy + "/rules/" + off), "{\"included\":false,\"validFrom\":\"2027-01-10\",\"version\":"
                + JsonPath.<Integer>read(read(admin, "/api/v1/leave-policies/" + policy), "$.policy.version") + "}").andExpect(status().isNoContent());
        work(SUNDAY.plusWeeks(1), "09:00", "18:00");
        approveWork();
        assertThat(kind(NAME)).containsEntry("available", 2.0);
        fine(ask(off, "2027-01-13", "2027-01-14"), 2.0);
    }

    @Test
    void aChangeOfTheExpiryLeavesEarlierDaysAlone() throws Exception {
        work(SUNDAY, "09:00", "18:00");
        approveWork();
        rule(off, "WORKED", "null", ",\"compOffValidDays\":30", "2027-01-10");
        work(SUNDAY.plusWeeks(1), "09:00", "18:00");
        approveWork();
        assertThat(earned()).extracting(e -> e.get("until")).containsExactly("2027-02-09", "2027-03-04");
        // The one that expires first is used first.
        takes(ask(off, "2027-01-13", "2027-01-13"));
        assertThat(earned()).extracting(e -> e.get("left")).containsExactly(0.0, 1.0);
    }

    @Test
    void whereNoApprovalIsNeededTheDayIsEarnedOnceItIsOver() throws Exception {
        send(admin, put("/api/v1/attendance/rules"), read(admin, "/api/v1/attendance/rules").replace("\"dayOffNeedsApproval\":true", "\"dayOffNeedsApproval\":false"))
                .andExpect(status().is2xxSuccessful());
        agreed(SUNDAY);
        at(SUNDAY, 20);
        punches("2027-01-03", "09:00", "18:00");
        assertThat(shown()).as("the day is not over").isFalse();
        at(SUNDAY.plusDays(1), 2);
        assertThat(kind(NAME)).containsEntry("available", 1.0);
    }

    @Test
    void workThatIsCancelledAfterItsDayWasUsedLeavesAMinusThatTheNextDayFills() throws Exception {
        work(SUNDAY, "09:00", "18:00");
        approveWork();
        var id = takes(ask(off, "2027-01-05", "2027-01-05"));
        at(LocalDate.of(2027, 1, 6), 12);
        cancelPunches(SUNDAY);
        assertThat(kind(NAME)).containsEntry("available", -1.0);
        assertThat(request(id)).containsEntry("status", "APPROVED");
        assertThat(told(hr, "leave.comp-off-taken-back")).isEqualTo(1);
        creditJob();
        assertThat(told(hr, "leave.comp-off-taken-back")).as("told once").isEqualTo(1);
        problem(ask(off, "2027-01-07", "2027-01-07"), "leave.comp-off");
        work(SUNDAY.plusWeeks(1), "09:00", "18:00");
        approveWork();
        assertThat(kind(NAME)).containsEntry("available", 0.0);
        problem(ask(off, "2027-01-13", "2027-01-13"), "leave.comp-off", "2027-01-13");
    }

    @Test
    void workThatIsCancelledBeforeItsDayWasUsedIsJustTakenBack() throws Exception {
        work(SUNDAY, "09:00", "18:00");
        approveWork();
        cancelPunches(SUNDAY);
        assertThat(kind(NAME)).containsEntry("available", 0.0);
        assertThat(told(hr, "leave.comp-off-taken-back")).isZero();
    }

    @Test
    void aWaitingRequestKeepsItsDayAndARefusedOneLosesItAfterTheLastDay() throws Exception {
        rule(off, "WORKED", "null", ",\"compOffValidDays\":10,\"lateDays\":30");
        work(SUNDAY, "09:00", "18:00"); // until 13 January
        approveWork();
        var id = asked(ask(off, "2027-01-13", "2027-01-13"));
        at(LocalDate.of(2027, 1, 15), 12);
        creditJob();
        assertThat(lines(NAME)).extracting(l -> l.get("kind")).containsExactly("EARNED");
        send(mgr, post(APPROVALS + request(id).get("approvalRequestId") + "/reject"), "{\"note\":\"Too busy\"}").andExpect(status().is2xxSuccessful());
        assertThat(lines(NAME)).extracting(l -> l.get("kind") + " " + l.get("date")).containsExactlyInAnyOrder("EARNED 2027-01-03", "EXPIRED 2027-01-14");
        // Approved leave cancelled after the last day: it comes back and is lost, and HR may give it again.
        send(hr, post(leaveOf(ashaId) + "/comp-off"), given("2027-01-03", "1", null)).andExpect(status().isBadRequest());
        send(hr, post(leaveOf(ashaId) + "/comp-off"), given("2027-01-03", "1", "2027-02-25")).andExpect(status().isNoContent());
        assertThat(kind(NAME)).containsEntry("available", 1.0).containsEntry("expiringOn", "2027-02-25");
        creditJob();
        assertThat(kind(NAME)).containsEntry("available", 1.0);
    }

    @Test
    void aReminderComesOnceSevenDaysBefore() throws Exception {
        rule(off, "WORKED", "null", ",\"compOffValidDays\":20"); // until 23 January
        work(SUNDAY, "09:00", "18:00");
        approveWork();
        at(LocalDate.of(2027, 1, 15), 12);
        creditJob();
        assertThat(told(asha, "leave.comp-off-expiring")).isZero();
        at(LocalDate.of(2027, 1, 16), 12);
        creditJob();
        creditJob();
        at(LocalDate.of(2027, 1, 17), 12);
        creditJob();
        assertThat(told(asha, "leave.comp-off-expiring")).isEqualTo(1);
    }

    @Test
    void hrGivesAndTakesDaysByHand() throws Exception {
        var path = leaveOf(ashaId) + "/comp-off";
        refused(hr, post(path), given("2026-12-13", "2", null), "leave.comp-off-days");
        refused(hr, post(path), given("2026-12-29", "1", null), "leave.comp-off-worked"); // tomorrow
        refused(hr, post(path), given("2026-09-27", "1", null), "leave.comp-off-over");
        refused(hr, post(path), given("2026-12-13", "1", "2028-02-26"), "leave.comp-off-until");
        send(mgr, post(path), given("2026-12-13", "1", null)).andExpect(status().isForbidden());
        send(asha, post(path), given("2026-12-13", "1", null)).andExpect(status().isForbidden());
        send(hr, post(path), given("2026-12-13", "1", null)).andExpect(status().isNoContent());
        refused(hr, post(path), given("2026-12-13", "0.5", null), "leave.comp-off-twice");
        assertThat(kind(NAME)).containsEntry("available", 1.0).containsEntry("expiringOn", "2027-02-11");
        assertThat(told(asha, "leave.balance-changed")).isEqualTo(1);
        // The same work found in attendance afterwards does not count again.
        work(LocalDate.of(2026, 12, 13), "09:00", "18:00");
        while (!inbox(mgr).isEmpty()) {
            approveWork();
        }
        assertThat(kind(NAME)).containsEntry("available", 1.0);
        refused(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(off, "-2", "Entered twice"), "leave.comp-off-left");
        refused(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(off, "1", "Sunday"), "leave.comp-off-by-day");
        send(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(off, "-0.5", "Half a day only")).andExpect(status().isNoContent());
        assertThat(kind(NAME)).containsEntry("available", 0.5);
        refused(hr, post(path), given("2026-12-20", "1", null).replace(off, casual), "leave.no-comp-off");
        // While the manager still has to decide, HR does not give the same day.
        work(SUNDAY, "09:00", "18:00");
        refused(hr, post(path), given("2027-01-03", "1", null), "leave.comp-off-waits");
        assertThat(kind(NAME)).as("the end of the leave year does nothing to it").containsEntry("available", 0.5);
        // Nobody but a Company admin does it for themself.
        var hrId = employee("Hema");
        job(hrId, kochi, "2026-02-26", "ACTIVE", null);
        link(hrId, hr);
        send(hr, post(leaveOf(hrId) + "/comp-off"), given("2026-12-13", "1", null)).andExpect(status().isForbidden());
    }

    @Test
    void lockedWorkStaysEarnedAndCanStillBeUsed() throws Exception {
        work(SUNDAY, "09:00", "18:00");
        approveWork();
        at(LocalDate.of(2027, 2, 4), 12);
        lock("2027-01-01").andExpect(status().is2xxSuccessful());
        creditJob();
        assertThat(kind(NAME)).containsEntry("available", 1.0);
        takes(ask(off, "2027-02-08", "2027-02-08"));
        assertThat(kind(NAME)).containsEntry("available", 0.0);
    }

    @Test
    void hrEntersCompOffForSomeoneButNotMoreThanThereIs() throws Exception {
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(ask(off, "2026-12-31", "2026-12-31"), true), "leave.comp-off");
        send(hr, post(leaveOf(ashaId) + "/comp-off"), given("2026-12-13", "1", null)).andExpect(status().isNoContent());
        refused(hr, post(leaveOf(ashaId) + "/requests"), entry(ask(off, "2026-12-31", "2027-01-01"), true), "leave.comp-off");
        entered(ask(off, "2026-12-31", "2026-12-31"), false);
        assertThat(kind(NAME)).containsEntry("available", 0.0);
    }

    @Test
    void anotherCompanySeesNoReminders() throws Exception {
        rule(off, "WORKED", "null", ",\"compOffValidDays\":20");
        send(hr, post(leaveOf(ashaId) + "/comp-off"), given("2026-12-13", "1", null)).andExpect(status().isNoContent()); // until 2 January
        creditJob();
        assertThat(told(asha, "leave.comp-off-expiring")).isEqualTo(1);
        var other = companies.createCompany("Other " + UUID.randomUUID(), null);
        var jdbc = new JdbcTemplate(dataSource);
        assertThat(inCompany(other, () -> reminderRows.findAll())).isEmpty();
        assertThat(inCompany(other, () -> jdbc.queryForObject("select count(*) from leave_expiry_reminders where tenant_id = ?", Integer.class, company))).isZero();
        assertThat(inCompany(other, () -> jdbc.update("update leave_expiry_reminders set updated_by = null where tenant_id = ?", company))).isZero();
        assertThat(inCompany(other, () -> jdbc.update("delete from leave_expiry_reminders where tenant_id = ?", company))).isZero();
        assertThat(inCompany(company, () -> reminderRows.findAll())).hasSize(1);
    }

    @Test
    void workNobodyAskedForEarnsNothing() throws Exception {
        at(SUNDAY, 23);
        punches("2027-01-03", "09:00", "18:00");
        at(SUNDAY.plusDays(1), 6);
        assertThat(inbox(mgr)).isEmpty();
        assertThat(shown()).isFalse();
        assertThat(JsonPath.<Integer>read(day(ashaId, SUNDAY), "$.workedMinutes")).as("the hours stay").isEqualTo(480);
    }

    @Test
    void approvedLeaveCancelsTheExtraWorkPlannedOnItAndLeaveBlocksNewRequests() throws Exception {
        send(hr, post(leaveOf(ashaId) + "/comp-off"), given("2026-12-13", "1", null)).andExpect(status().isNoContent());
        var path = "/api/v1/attendance/extra-work";
        var overtime = "{\"employeeId\":\"" + ashaId + "\",\"kind\":\"OVERTIME\",\"date\":\"2027-01-06\",\"startTime\":\"18:00\",\"endTime\":\"20:00\",\"reason\":\"Year end\"}";
        var id = JsonPath.<String>read(send(mgr, post(path), overtime).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        send(asha, post(path + "/" + id + "/answer"), "{\"accept\":true}").andExpect(status().isNoContent());
        takes(ask(off, "2027-01-06", "2027-01-06"));
        assertThat(JsonPath.<String>read(read(asha, path + "/" + id), "$.work.status")).isEqualTo("CANCELLED");
        assertThat(told(mgr, "attendance.extra-cancelled")).isEqualTo(1);
        assertThat(told(asha, "attendance.extra-cancelled")).isEqualTo(1);
        send(mgr, post(path), overtime).andExpect(status().isBadRequest());
        // Comp off is in the policy, so asking for work on a Sunday warns about nothing.
        var check = JsonPath.<List<String>>read(send(mgr, post(path + "/check"), overtime.replace("OVERTIME", "DAY_OFF").replace("2027-01-06", "2027-01-10"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.warnings");
        assertThat(check).isEmpty();
    }

    // ----- helpers -----

    private String given(String worked, String days, String until) {
        return "{\"leaveTypeId\":\"" + off + "\",\"worked\":\"" + worked + "\",\"days\":" + days
                + (until == null ? "" : ",\"until\":\"" + until + "\"") + ",\"reason\":\"Stock taking\"}";
    }

    /** The manager asks Asha to work a normal shift on a day off, and she accepts. Before 30 December nobody had to ask. */
    private void agreed(LocalDate date) throws Exception {
        if (date.isBefore(LocalDate.of(2026, 12, 30))) {
            return;
        }
        at(date, 7);
        var id = JsonPath.<String>read(send(mgr, post("/api/v1/attendance/extra-work"), "{\"employeeId\":\"" + ashaId + "\",\"kind\":\"DAY_OFF\",\"date\":\""
                + date + "\",\"startTime\":\"09:00\",\"endTime\":\"18:00\",\"reason\":\"Stock taking\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(asha, post("/api/v1/attendance/extra-work/" + id + "/answer"), "{\"accept\":true}").andExpect(status().isNoContent());
    }

    /** Asha works on a day; when it has come, it is over afterwards. */
    private void work(LocalDate date, String in, String out) throws Exception {
        agreed(date);
        if (clock.now.atZone(INDIA).toLocalDate().isBefore(date.plusDays(1))) {
            at(date, 23);
        }
        punches(date.toString(), in, out);
        if (clock.now.atZone(INDIA).toLocalDate().equals(date)) {
            at(date.plusDays(1), 6);
        }
    }

    private void approveWork() throws Exception {
        approve(mgr, inbox(mgr).getFirst()).andExpect(status().is2xxSuccessful());
    }

    private void cancelPunches(LocalDate date) throws Exception {
        var found = JsonPath.<List<String>>read(read(admin, PUNCHES + "?from=" + date + "&to=" + date), "$.items[*].id");
        for (var id : found) {
            send(admin, post(PUNCHES + "/" + id + "/cancel"), "{\"reason\":\"Wrong person\"}").andExpect(status().is2xxSuccessful());
        }
    }

    private boolean shown() throws Exception {
        return !JsonPath.<List<Object>>read(read(asha, LEAVE + "/kinds"), "$[?(@.name=='" + NAME + "')]").isEmpty();
    }

    private List<Map<String, Object>> earned() throws Exception {
        return JsonPath.<List<List<Map<String, Object>>>>read(read(asha, LEAVE + "/kinds"), "$[?(@.name=='" + NAME + "')].earned").getFirst();
    }
}

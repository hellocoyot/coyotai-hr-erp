package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.attendance.application.ExtraWork;
import ai.coyot.hr.attendance.application.NoShift;
import ai.coyot.hr.attendance.infrastructure.ExtraWorkEventRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Overtime, extra shifts and work on days off that are asked for first: the known answers of docs/specs/2.6c-planned-extra-work.md. */
class PlannedWorkTest extends WorkingHoursSupport {

    /** Monday 4 January 2027. */
    static final LocalDate DAY = LATER.plusDays(7);
    static final LocalDate SUNDAY = DAY.minusDays(1);

    @Autowired ExtraWork extraWork;
    @Autowired NoShift noShift;
    @Autowired ExtraWorkEventRepository eventRows;
    @Autowired javax.sql.DataSource dataSource;

    // ----- planned overtime -----

    @Test
    void theKnownAnswersOfPlannedOvertime() throws Exception {
        office();
        // In, out, the day, its worked minutes, late minutes, overtime in full, overtime when late time is made up first.
        var rows = List.of(
                new Object[] {"09:00", "20:00", "PRESENT", 480, 0, 120, 120},
                new Object[] {"10:00", "20:00", "PRESENT", 420, 60, 120, 60},
                new Object[] {"12:00", "20:00", "HALF_DAY", 300, 180, 120, 0},
                new Object[] {"09:00", "19:15", "PRESENT", 480, 0, 75, 75},
                new Object[] {"09:00", "21:00", "PRESENT", 480, 0, 120, 120},
                new Object[] {"09:00", "18:00", "PRESENT", 480, 0, 0, 0},
                new Object[] {"18:30", "20:00", "ABSENT", 0, 0, 90, 0});
        for (var i = 0; i < rows.size(); i++) {
            accepted(overtime(DAY.plusDays(i), "18:00", "20:00"));
        }
        at(DAY.plusDays(9), "12:00");
        for (var i = 0; i < rows.size(); i++) {
            hrPunch(ashaId, "IN", DAY.plusDays(i), (String) rows.get(i)[0]);
            hrPunch(ashaId, "OUT", DAY.plusDays(i), (String) rows.get(i)[1]);
        }
        var nothingAsked = DAY.plusDays(7);
        hrPunch(ashaId, "IN", nothingAsked, "09:00");
        hrPunch(ashaId, "OUT", nothingAsked, "20:00");
        for (var i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            own(DAY.plusDays(i), (String) r[2], (int) r[3], 0);
            assertThat(JsonPath.<Integer>read(day(ashaId, DAY.plusDays(i)), "$.lateMinutes")).as("late, row " + i).isEqualTo(r[4]);
            extraIs(DAY.plusDays(i), 0, (int) r[5] == 0 ? "NOT_WORKED" : "WORKED", "NONE", i == 4 ? 180 : (int) r[5], (int) r[5],
                    (int) r[5] == 0 ? "NONE" : "PENDING");
        }
        own(nothingAsked, "PRESENT", 600, 0);
        assertThat(JsonPath.<List<?>>read(day(ashaId, nothingAsked), "$.extraWork")).isEmpty();
        assertThat(JsonPath.<Integer>read(totals(DAY, nothingAsked), "$[0].overtimePendingMinutes")).isEqualTo(645);

        // The other choice of the company, from the third day on: the two days before keep the first one.
        rules(",\"overtimeLateFirst\":true", DAY.plusDays(2));
        extraIs(DAY.plusDays(1), 0, "WORKED", "NONE", 120, 120, "PENDING");
        extraIs(DAY.plusDays(2), 0, "WORKED", "NONE", 120, 0, "NONE");
        rules(",\"overtimeLateFirst\":true", DAY); // nothing else changes, only the day it counts from
        for (var i = 0; i < rows.size(); i++) {
            var r = rows.get(i);
            extraIs(DAY.plusDays(i), 0, (int) r[5] == 0 ? "NOT_WORKED" : "WORKED", "NONE", i == 4 ? 180 : (int) r[5], (int) r[6],
                    (int) r[6] == 0 ? "NONE" : "PENDING");
        }
    }

    @Test
    void overtimeAfterANightBelongsToTheDayTheNightBegan() throws Exception {
        nights();
        accepted(overtime(DAY, "06:00", "08:00"));
        accepted(overtime(DAY.plusDays(2), "06:00", "11:00"));
        punch(asha, "IN", DAY.atTime(22, 0), INDIA);
        punch(asha, "OUT", DAY.plusDays(1).atTime(8, 0), INDIA);
        everyHour(DAY.plusDays(1).atTime(18, 10), DAY.plusDays(1).atTime(19, 10), INDIA);
        own(DAY, "PRESENT", 480, 0);
        extraIs(DAY, 0, "WORKED", "NONE", 120, 120, "PENDING");
        assertThat(JsonPath.<String>read(day(ashaId, DAY), "$.extraWork[0].startsAt")).startsWith("2027-01-05T06:00");
        // Until eleven: longer than a night's punch-out is accepted without a plan.
        punch(asha, "IN", DAY.plusDays(2).atTime(22, 0), INDIA);
        punch(asha, "OUT", DAY.plusDays(3).atTime(11, 0), INDIA);
        // And once without a plan.
        punch(asha, "IN", DAY.plusDays(3).atTime(22, 0), INDIA);
        punch(asha, "OUT", DAY.plusDays(4).atTime(8, 0), INDIA);
        everyHour(DAY.plusDays(4).atTime(18, 10), DAY.plusDays(4).atTime(19, 10), INDIA);
        own(DAY.plusDays(2), "PRESENT", 480, 0);
        extraIs(DAY.plusDays(2), 0, "WORKED", "NONE", 300, 300, "PENDING");
        own(DAY.plusDays(3), "PRESENT", 600, 0);
    }

    @Test
    void overtimeBeforeTheShiftAndAroundMidnight() throws Exception {
        hospital("evening");
        at(SUNDAY, "12:00");
        accepted(overtime(DAY, "12:00", "14:00"));
        accepted(overtime(DAY, "22:00", "01:00"));
        overtimeAsk(mgr, DAY, "01:00", "02:00").andExpect(jsonPath("$.code").value("extra.too-much-overtime"));
        accepted(overtime(DAY.plusDays(1), "00:30", "02:00")); // the night after Tuesday's evening
        punch(asha, "IN", DAY.atTime(11, 30), INDIA);
        punch(asha, "OUT", DAY.plusDays(1).atTime(1, 20), INDIA);
        punch(asha, "IN", DAY.plusDays(1).atTime(14, 0), INDIA);
        punch(asha, "OUT", DAY.plusDays(2).atTime(2, 0), INDIA);
        everyHour(DAY.plusDays(2).atTime(12, 10), DAY.plusDays(2).atTime(13, 10), INDIA);
        extraIs(DAY, 0, "WORKED", "NONE", 150, 120, "PENDING"); // half an hour early is recorded only
        assertThat(JsonPath.<Integer>read(day(ashaId, DAY), "$.extraWork[1].overtimeMinutes")).isEqualTo(180);
        assertThat(JsonPath.<String>read(day(ashaId, DAY), "$.status")).isEqualTo("PRESENT");
        // Beside the gap from 22:00 to 00:30, which nobody asked for.
        assertThat(JsonPath.<Integer>read(day(ashaId, DAY.plusDays(1)), "$.extraWork[0].overtimeMinutes")).isEqualTo(90);
        assertThat(JsonPath.<Integer>read(day(ashaId, DAY.plusDays(1)), "$.workedMinutes")
                + JsonPath.<Integer>read(day(ashaId, DAY.plusDays(1)), "$.extraWork[0].workedMinutes")).as("every real minute once").isEqualTo(720);
    }

    // ----- asking, answering, changing -----

    @Test
    void nothingCountsUntilItIsAcceptedAndConfirmed() throws Exception {
        office();
        var id = overtime(DAY, "18:00", "20:00");
        assertThat(told(asha)).contains("attendance.extra-asked");
        assertThat(JsonPath.<List<String>>read(read(asha, "/api/v1/me/attendance/extra-work"), "$[*].status")).containsExactly("WAITING");
        assertThat(JsonPath.<Boolean>read(detail(asha, id), "$.canAnswer")).isTrue();
        assertThat(JsonPath.<Boolean>read(detail(mgr, id), "$.canAnswer")).isFalse();
        answer(mgr, id, true, null).andExpect(jsonPath("$.code").value("extra.answers-themself"));
        answer(asha, id, false, null).andExpect(jsonPath("$.code").value("extra.decline-reason"));
        accepted(id);
        assertThat(told(mgr)).contains("attendance.extra-answered");
        answer(asha, id, false, "Changed my mind").andExpect(jsonPath("$.code").value("extra.answered"));
        punch(asha, "IN", DAY.atTime(9, 0), INDIA);
        punch(asha, "OUT", DAY.atTime(20, 0), INDIA);
        everyHour(DAY.plusDays(1).atTime(6, 10), DAY.plusDays(1).atTime(7, 10), INDIA);
        assertThat(standing(id)).isEqualTo("TO_CONFIRM");
        assertThat(JsonPath.<Integer>read(totals(DAY, DAY), "$[0].overtimeApprovedMinutes")).isZero();
        lock("2027-01-01").andExpect(status().isBadRequest());
        approve(mgr, JsonPath.read(read(mgr, "/api/v1/approvals/inbox"), "$.items[0].id"), "{}").andExpect(status().is2xxSuccessful());
        assertThat(standing(id)).isEqualTo("CONFIRMED");
        assertThat(JsonPath.<Integer>read(totals(DAY, DAY), "$[0].overtimeApprovedMinutes")).isEqualTo(120);
        assertThat(JsonPath.<List<String>>read(detail(asha, id), "$.history[*].action")).containsExactly("ASKED", "ACCEPTED", "CONFIRMED");
        // Another punch-out than the one that was confirmed: the manager decides again.
        hrPunch(ashaId, "OUT", DAY, "21:00");
        assertThat(standing(id)).as("the same planned hours").isEqualTo("CONFIRMED");
        var out = JsonPath.<List<String>>read(read(admin, PUNCHES + "?from=" + DAY + "&to=" + DAY), "$.items[*].id");
        for (var p : out) {
            send(admin, post(PUNCHES + "/" + p + "/cancel"), "{\"reason\":\"Wrong person\"}").andExpect(status().is2xxSuccessful());
        }
        hrPunch(ashaId, "IN", DAY, "09:00");
        hrPunch(ashaId, "OUT", DAY, "19:00");
        assertThat(standing(id)).isEqualTo("TO_CONFIRM");
        assertThat(JsonPath.<Integer>read(detail(mgr, id), "$.work.overtimeMinutes")).isEqualTo(60);
    }

    @Test
    void declinedCancelledAndUnansweredWorkEarnsNothing() throws Exception {
        office();
        var declined = overtime(DAY, "18:00", "20:00");
        answer(asha, declined, false, "Family visit").andExpect(status().isNoContent());
        var cancelled = accepted(overtime(DAY.plusDays(1), "18:00", "20:00"));
        send(mgr, post(EXTRAS + "/" + cancelled + "/cancel"), "{}").andExpect(status().isNoContent());
        assertThat(told(asha)).contains("attendance.extra-cancelled");
        var unanswered = overtime(DAY.plusDays(2), "18:00", "20:00");
        at(DAY.plusDays(2), "19:59");
        assertThat(asCompany(extraWork::closeUnanswered)).isZero();
        at(DAY.plusDays(2), "20:00");
        answer(asha, unanswered, true, null).andExpect(jsonPath("$.code").value("extra.too-late"));
        assertThat(asCompany(extraWork::closeUnanswered)).isEqualTo(1);
        assertThat(asCompany(extraWork::closeUnanswered)).isZero();
        assertThat(told(mgr)).contains("attendance.extra-no-answer");
        assertThat(List.of(standing(declined), standing(cancelled), standing(unanswered))).containsExactly("DECLINED", "CANCELLED", "NO_ANSWER");
        at(DAY.plusDays(4), "12:00");
        for (var i = 0; i < 3; i++) {
            hrPunch(ashaId, "IN", DAY.plusDays(i), "09:00");
            hrPunch(ashaId, "OUT", DAY.plusDays(i), "20:00");
            own(DAY.plusDays(i), "PRESENT", 600, 0);
            assertThat(JsonPath.<List<?>>read(day(ashaId, DAY.plusDays(i)), "$.extraWork")).isEmpty();
        }
        assertThat(JsonPath.<List<?>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items")).isEmpty();
        // Nobody can bring it back afterwards.
        overtimeAsk(mgr, DAY, "18:00", "20:00").andExpect(jsonPath("$.code").value("extra.past"));
        answer(asha, declined, true, null).andExpect(jsonPath("$.code").value("extra.answered"));
    }

    @Test
    void otherTimesNeedANewAnswerAndNothingChangesOnceItHasBegun() throws Exception {
        office();
        var id = accepted(overtime(DAY, "18:00", "20:00"));
        change(id, DAY, "18:00", "20:00", "A better reason").andExpect(status().isNoContent());
        assertThat(standing(id)).as("only the reason changed").isEqualTo("ACCEPTED");
        change(id, DAY, "18:00", "21:00", "One more hour").andExpect(status().isNoContent());
        assertThat(standing(id)).isEqualTo("WAITING");
        assertThat(told(asha)).contains("attendance.extra-changed");
        accepted(id);
        change(id, DAY.plusDays(1), "18:00", "21:00", "A day later").andExpect(status().isNoContent());
        accepted(id);
        at(DAY.plusDays(1), "18:00");
        change(id, DAY.plusDays(2), "18:00", "21:00", "Too late now").andExpect(jsonPath("$.code").value("extra.begun"));
        send(mgr, post(EXTRAS + "/" + id + "/cancel"), "{}").andExpect(jsonPath("$.code").value("extra.begun"));
        send(mgr, put(EXTRAS + "/" + id), body(ashaId, "OVERTIME", DAY.plusDays(2), "18:00", "21:00", "Old screen").replace("}", ",\"version\":0}"))
                .andExpect(jsonPath("$.code").value("record.changed"));
        assertThat(JsonPath.<Boolean>read(detail(mgr, id), "$.canCancel")).isFalse();
    }

    @Test
    void whatDoesNotFitIsRefused() throws Exception {
        var shifts = hospital("morning"); // 06:00 to 14:00
        at(DAY, "07:00");
        refused(overtimeAsk(mgr, DAY, "13:00", "16:00"), "extra.overlap");
        refused(overtimeAsk(mgr, DAY, "14:00", "14:20"), "extra.short");
        refused(overtimeAsk(mgr, DAY, "14:00", "07:00"), "extra.long");
        refused(overtimeAsk(mgr, DAY, "05:00", "06:00"), "extra.past");
        refused(overtimeAsk(mgr, DAY.minusDays(1), "14:00", "16:00"), "extra.past");
        refused(overtimeAsk(mgr, DAY.plusDays(400), "14:00", "16:00"), "extra.date");
        refused(overtimeAsk(mgr, LocalDate.of(2026, 12, 29), "14:00", "16:00"), "extra.date");
        refused(send(mgr, post(EXTRAS), body(ashaId, "OVERTIME", DAY, "14:00", "16:00", "")), "extra.reason");
        refused(send(mgr, post(EXTRAS), body(ashaId, "DAY_OFF", DAY, "14:00", "16:00", "Busy")), "extra.not-day-off");
        refused(overtimeAsk(asha, DAY, "14:00", "16:00"), "extra.own");
        // Both the overtime and an extra shift want the same hours; also while the first still waits for its answer.
        var id = overtime(DAY, "14:00", "16:00");
        refused(extra(mgr, DAY, shifts.get("evening")), "extra.overlap-other");
        refused(overtimeAsk(mgr, DAY, "15:00", "17:00"), "extra.overlap-other");
        answer(asha, id, false, "Not today").andExpect(status().isNoContent());
        idOf(extra(mgr, DAY, shifts.get("evening")));
        // Into the next morning's own shift.
        refused(overtimeAsk(mgr, DAY, "23:00", "07:00"), "extra.overlap");
        // A second extra shift may hand over up to two hours, planned overtime nothing.
        refused(overtimeAsk(mgr, DAY, "21:00", "23:00"), "extra.overlap-other");
    }

    @Test
    void aShiftThatChangesAfterwardsNeverCountsAMinuteTwice() throws Exception {
        office();
        accepted(overtime(DAY, "18:00", "20:00"));
        give(free("Later", "11:00", "19:00"), DAY).andExpect(status().is2xxSuccessful());
        at(DAY.plusDays(1), "12:00");
        hrPunch(ashaId, "IN", DAY, "11:00");
        hrPunch(ashaId, "OUT", DAY, "20:00");
        own(DAY, "PRESENT", 480, 0);
        extraIs(DAY, 0, "WORKED", "NONE", 60, 60, "PENDING");
    }

    @Test
    void theCompanyMayOnlySendAMessage() throws Exception {
        office();
        rules(",\"extraWorkAnswer\":false", DAY);
        var id = overtime(DAY, "18:00", "20:00");
        assertThat(standing(id)).isEqualTo("ACCEPTED");
        assertThat(told(asha)).contains("attendance.extra-asked");
        assertThat(JsonPath.<List<String>>read(send(mgr, post(EXTRAS + "/check"), body(ashaId, "OVERTIME", DAY.plusDays(1), "18:00", "23:00", "Busy"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.warnings"))
                .containsExactly("OVER_DAILY_LIMIT", "ANSWER_NOT_NEEDED");
    }

    // ----- extra shifts -----

    @Test
    void anExtraShiftCountsItsPlannedHoursOnly() throws Exception {
        var shifts = hospital("morning");
        added(DAY, shifts.get("evening"));
        punch(asha, "IN", DAY.atTime(6, 0), INDIA);
        punch(asha, "OUT", DAY.atTime(23, 0), INDIA);
        everyHour(DAY.plusDays(1).atTime(12, 10), DAY.plusDays(1).atTime(13, 10), INDIA);
        own(DAY, "PRESENT", 480, 0);
        extraIs(DAY, 0, "WORKED", "FULL", 540, 480, "PENDING");
    }

    @Test
    void anExtraShiftAndOvertimeAfterItEachHaveTheirOwnHours() throws Exception {
        var shifts = hospital("morning");
        added(DAY, shifts.get("evening"));
        accepted(overtime(DAY, "22:00", "23:00"));
        punch(asha, "IN", DAY.atTime(6, 0), INDIA);
        punch(asha, "OUT", DAY.atTime(23, 30), INDIA);
        everyHour(DAY.plusDays(1).atTime(12, 10), DAY.plusDays(1).atTime(13, 10), INDIA);
        own(DAY, "PRESENT", 480, 0);
        extraIs(DAY, 0, "WORKED", "FULL", 480, 480, "PENDING");
        extraIs(DAY, 1, "WORKED", "NONE", 90, 60, "PENDING");
    }

    // ----- days off -----

    @Test
    void theKnownAnswersOfWorkOnADayOff() throws Exception {
        offices(480);
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", LATER).andExpect(status().is2xxSuccessful());
        // Out, minutes in the plan, comp off days.
        var rows = List.of(new Object[] {"18:00", 480, 1.0}, new Object[] {"14:00", 240, 0.5}, new Object[] {"12:00", 180, 0.0},
                new Object[] {"21:00", 480, 1.0});
        for (var i = 0; i < rows.size(); i++) {
            accepted(dayOff(SUNDAY.plusWeeks(i), "09:00", "18:00"));
        }
        var unasked = SUNDAY.plusWeeks(4);
        at(unasked.plusDays(1), "12:00");
        for (var i = 0; i < rows.size(); i++) {
            hrPunch(ashaId, "IN", SUNDAY.plusWeeks(i), "09:00");
            hrPunch(ashaId, "OUT", SUNDAY.plusWeeks(i), (String) rows.get(i)[0]);
        }
        hrPunch(ashaId, "IN", unasked, "09:00");
        hrPunch(ashaId, "OUT", unasked, "18:00");
        var inbox = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].type");
        assertThat(inbox).hasSize(4).containsOnly("attendance.dayoff");
        assertThat(asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), SUNDAY, unasked))).as("nothing before it is confirmed").isEmpty();
        for (var request : JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].id")) {
            approve(mgr, request, "{}").andExpect(status().is2xxSuccessful());
        }
        for (var i = 0; i < rows.size(); i++) {
            assertThat(JsonPath.<Integer>read(day(ashaId, SUNDAY.plusWeeks(i)), "$.extraWork[0].countedMinutes")).isEqualTo(rows.get(i)[1]);
            assertThat(statusOf(SUNDAY.plusWeeks(i))).isEqualTo("WEEKLY_OFF");
        }
        assertThat(asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), SUNDAY, unasked)).stream()
                .map(w -> w.workedMinutes() >= w.fullDayMinutes() ? 1.0 : w.workedMinutes() >= w.halfDayMinutes() ? 0.5 : 0.0))
                .containsExactly(1.0, 0.5, 0.0, 1.0);
        own(unasked, "WEEKLY_OFF", 480, 0);
    }

    @Test
    void aWeeklyOffAndAHolidayEachHaveTheirBenefit() throws Exception {
        offices(480);
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", LATER).andExpect(status().is2xxSuccessful());
        rules(",\"weeklyOffBenefit\":\"EXTRA_PAY\",\"holidayBenefit\":\"BOTH\"", SUNDAY);
        rules(",\"weeklyOffBenefit\":\"EMPLOYEE_CHOOSES\"", SUNDAY.plusWeeks(1));
        var pay = accepted(dayOff(SUNDAY, "09:00", "18:00"));
        var chosen = dayOff(SUNDAY.plusWeeks(1), "09:00", "18:00");
        answer(asha, chosen, true, null).andExpect(jsonPath("$.code").value("extra.choose"));
        send(asha, post(EXTRAS + "/" + chosen + "/answer"), "{\"accept\":true,\"benefit\":\"COMP_OFF\"}").andExpect(status().isNoContent());
        at(SUNDAY.plusWeeks(2), "12:00");
        for (var date : List.of(SUNDAY, SUNDAY.plusWeeks(1))) {
            hrPunch(ashaId, "IN", date, "09:00");
            hrPunch(ashaId, "OUT", date, "18:00");
        }
        for (var request : JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].id")) {
            approve(mgr, request, "{}").andExpect(status().is2xxSuccessful());
        }
        assertThat(asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), SUNDAY, SUNDAY.plusWeeks(1)))).extracting(w -> w.date())
                .containsExactly(SUNDAY.plusWeeks(1));
        assertThat(JsonPath.<Integer>read(totals(SUNDAY, SUNDAY.plusWeeks(1)), "$[0].dayOffExtraPayMinutes")).isEqualTo(480);
        assertThat(JsonPath.<Integer>read(totals(SUNDAY, SUNDAY.plusWeeks(1)), "$[0].workedOffDays")).isEqualTo(2);
        assertThat(standing(pay)).isEqualTo("CONFIRMED");
    }

    @Test
    void aDayOffThatBecomesAWorkingDayDropsThePlan() throws Exception {
        offices(480);
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", LATER).andExpect(status().is2xxSuccessful());
        var id = accepted(dayOff(SUNDAY, "09:00", "18:00"));
        at(SUNDAY.plusDays(1), "12:00");
        hrPunch(ashaId, "IN", SUNDAY, "09:00");
        hrPunch(ashaId, "OUT", SUNDAY, "18:00");
        assertThat(standing(id)).isEqualTo("TO_CONFIRM");
        ownOffs(admin, ashaId, "[]", LATER).andExpect(status().is2xxSuccessful());
        own(SUNDAY, "PRESENT", 480, 0);
        assertThat(standing(id)).isEqualTo("DAY_CHANGED");
        assertThat(JsonPath.<List<?>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items")).isEmpty();
    }

    /** Saturday is a half day off: the usual half is the person's own work, and only what was asked for beyond it is extra. */
    @Test
    void aHalfSaturdayHasItsOwnHalfAndThePlannedOvertime() throws Exception {
        offices(480);
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":6,\"weeks\":[1,2,3,4,5],\"halfDay\":true}]", LATER).andExpect(status().is2xxSuccessful());
        var saturday = DAY.plusDays(5);
        refused(send(mgr, post(EXTRAS), body(ashaId, "DAY_OFF", saturday, "14:00", "18:00", "Stock taking")), "extra.not-day-off");
        accepted(overtime(saturday, "14:00", "18:00"));
        accepted(overtime(saturday.plusWeeks(1), "18:00", "20:00"));
        accepted(overtime(saturday.plusWeeks(2), "14:00", "18:00"));
        at(saturday.plusWeeks(3).plusDays(1), "12:00");
        for (var row : List.of(List.of("0", "09:00", "18:00"), List.of("1", "09:00", "13:00"), List.of("1", "18:00", "20:00"),
                List.of("2", "09:00", "13:00"), List.of("3", "09:00", "18:00"))) {
            hrPunch(ashaId, "IN", saturday.plusWeeks(Integer.parseInt(row.get(0))), row.get(1));
            hrPunch(ashaId, "OUT", saturday.plusWeeks(Integer.parseInt(row.get(0))), row.get(2));
        }
        own(saturday, "PRESENT", 240, 0);
        extraIs(saturday, 0, "WORKED", "NONE", 240, 240, "PENDING");
        own(saturday.plusWeeks(1), "PRESENT", 240, 0);
        extraIs(saturday.plusWeeks(1), 0, "WORKED", "NONE", 120, 120, "PENDING");
        own(saturday.plusWeeks(2), "PRESENT", 240, 0);
        extraIs(saturday.plusWeeks(2), 0, "NOT_WORKED", "NONE", 0, 0, "NONE");
        own(saturday.plusWeeks(3), "PRESENT", 480, 0); // stayed without being asked: the hours only
    }

    @Test
    void anExtraShiftOnAHalfSaturdayAndOnAHoliday() throws Exception {
        var shifts = hospital("morning");
        var saturday = DAY.plusDays(5);
        var holiday = DAY.plusDays(1);
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":6,\"weeks\":[1,2,3,4,5],\"halfDay\":true}]", LATER).andExpect(status().is2xxSuccessful());
        holidays(holiday);
        added(saturday, shifts.get("evening"));
        added(holiday, shifts.get("evening"));
        at(saturday.plusDays(2), "12:00");
        hrPunch(ashaId, "IN", saturday, "06:00");
        hrPunch(ashaId, "OUT", saturday, "10:00");
        for (var date : List.of(saturday, holiday)) {
            hrPunch(ashaId, "IN", date, "14:00");
            hrPunch(ashaId, "OUT", date, "22:00");
        }
        own(saturday, "PRESENT", 240, 0);
        extraIs(saturday, 0, "WORKED", "FULL", 480, 480, "PENDING");
        own(holiday, "HOLIDAY", 0, 0);
        extraIs(holiday, 0, "WORKED", "FULL", 480, 480, "PENDING");
        assertThat(JsonPath.<Boolean>read(day(ashaId, holiday), "$.workedOnOffDay")).as("the extra shift counts, not also the holiday").isFalse();
    }

    @Test
    void agreedWorkOnAHolidayHasTheHolidaysBenefit() throws Exception {
        offices(480);
        var first = DAY.plusDays(1);
        holidays(first, first.plusDays(1), first.plusDays(2));
        rules(",\"weeklyOffBenefit\":\"COMP_OFF\",\"holidayBenefit\":\"EXTRA_PAY\"", LATER.plusDays(3));
        refused(overtimeAsk(mgr, first, "18:00", "20:00"), "extra.is-day-off");
        accepted(dayOff(first, "09:00", "18:00"));
        accepted(dayOff(first.plusDays(1), "09:00", "13:00"));
        at(first.plusDays(4), "12:00");
        for (var i = 0; i < 3; i++) { // the third holiday was not asked for
            hrPunch(ashaId, "IN", first.plusDays(i), "09:00");
            hrPunch(ashaId, "OUT", first.plusDays(i), i == 1 ? "13:00" : "18:00");
        }
        assertThat(JsonPath.<Integer>read(totals(first, first.plusDays(2)), "$[0].dayOffExtraPayMinutes")).as("not confirmed yet").isZero();
        var inbox = JsonPath.<List<String>>read(read(mgr, "/api/v1/approvals/inbox"), "$.items[*].id");
        assertThat(inbox).hasSize(2);
        for (var request : inbox) {
            approve(mgr, request, "{}").andExpect(status().is2xxSuccessful());
        }
        own(first, "HOLIDAY", 0, 0); // the agreed hours are kept with the extra work, and once in the month's total
        assertThat(JsonPath.<Integer>read(day(ashaId, first), "$.extraWork[0].countedMinutes")).isEqualTo(480);
        assertThat(JsonPath.<Integer>read(totals(first, first.plusDays(2)), "$[0].workedMinutes")).isEqualTo(480 + 240 + 480);
        own(first.plusDays(2), "HOLIDAY", 480, 0);
        assertThat(JsonPath.<Integer>read(totals(first, first.plusDays(2)), "$[0].dayOffExtraPayMinutes")).isEqualTo(480 + 240);
        assertThat(asCompany(() -> daysOffWorked.between(UUID.fromString(ashaId), first, first.plusDays(2)))).as("no comp off").isEmpty();
    }

    /** Public holidays of 2027 in Asha's branch. */
    private void holidays(LocalDate... dates) throws Exception {
        var branch = JsonPath.<String>read(read(admin, ORG + "/branches"), "$.items[0].id");
        var calendar = created("/api/v1/holiday-calendars", "{\"name\":\"Kochi\",\"year\":2027,\"optionalLimit\":0}");
        send(admin, put("/api/v1/holiday-calendars/" + calendar + "/branches"), "{\"branchIds\":[\"" + branch + "\"]}").andExpect(status().isNoContent());
        for (var date : dates) {
            created("/api/v1/holiday-calendars/" + calendar + "/holidays", "{\"date\":\"" + date + "\",\"name\":\"Founders day\",\"optional\":false}");
        }
    }

    // ----- people without a sign-in, and who may see what -----

    @Test
    void theManagerWritesDownTheAnswerOfSomeoneWithoutASignIn() throws Exception {
        office();
        var ravi = employee("Ravi");
        job(ravi, JsonPath.<List<String>>read(read(admin, ORG + "/branches"), "$.items[*].id").get(0), "2026-01-01", "ACTIVE", mgrId);
        var ask = body(ravi, "OVERTIME", DAY, "18:00", "20:00", "Year end");
        assertThat(JsonPath.<List<String>>read(send(mgr, post(EXTRAS + "/check"), ask).andReturn().getResponse().getContentAsString(), "$.warnings"))
                .containsExactly("NO_SIGN_IN");
        var id = idOf(send(mgr, post(EXTRAS), ask));
        send(asha, get(EXTRAS + "/" + id), "").andExpect(status().is4xxClientError());
        answer(asha, id, true, null).andExpect(status().isForbidden());
        answer(mgr, id, true, null).andExpect(status().isNoContent());
        at(DAY.plusDays(1), "12:00");
        hrPunch(ravi, "IN", DAY, "09:00");
        hrPunch(ravi, "OUT", DAY, "20:00");
        assertThat(JsonPath.<Boolean>read(detail(admin, id), "$.canDecide")).isTrue();
        send(mgr, post(EXTRAS + "/" + id + "/decide"), "{\"approve\":true}").andExpect(status().isForbidden());
        send(admin, post(EXTRAS + "/" + id + "/decide"), "{\"approve\":false,\"reason\":\"Not needed\"}").andExpect(status().isNoContent());
        assertThat(JsonPath.<String>read(detail(mgr, id), "$.work.status")).isEqualTo("REJECTED");
        assertThat(JsonPath.<List<String>>read(detail(mgr, id), "$.history[*].action")).containsExactly("ASKED", "ACCEPTED", "REJECTED");
    }

    @Test
    void anotherCompanyReachesNothing() throws Exception {
        office();
        var id = overtime(DAY, "18:00", "20:00");
        var home = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var other = company;
        var stranger = person(true);
        assertThat(JsonPath.<Integer>read(read(stranger, EXTRAS), "$.total")).isZero();
        for (var request : List.of(get(EXTRAS + "/" + id), post(EXTRAS + "/" + id + "/cancel"), post(EXTRAS + "/" + id + "/answer"),
                post(EXTRAS + "/" + id + "/decide"))) {
            send(stranger, request, "{}").andExpect(status().is4xxClientError());
        }
        overtimeAsk(stranger, DAY, "18:00", "20:00").andExpect(status().is4xxClientError());
        assertThat(asCompany(() -> eventRows.findAll())).isEmpty();
        var jdbc = new JdbcTemplate(dataSource);
        for (var table : List.of("extra_shifts", "extra_work_events")) {
            assertThat((int) asCompany(() -> transaction.execute(tx -> jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?",
                    Integer.class, home)))).as(table).isZero();
            assertThat((int) asCompany(() -> transaction.execute(tx -> jdbc.update("update " + table + " set updated_by = null where tenant_id = ?", home)))).isZero();
            assertThat((int) asCompany(() -> transaction.execute(tx -> jdbc.update("delete from " + table + " where tenant_id = ?", home)))).isZero();
        }
        assertThat(other).isNotEqualTo(home);
        company = home;
        assertThat(asCompany(() -> eventRows.findAll())).hasSize(1);
        assertThat(standing(id)).isEqualTo("WAITING");
    }

    // ----- people without a shift -----

    @Test
    void peopleWithoutAShiftAreListedAndHrIsReminded() throws Exception {
        var kochi = branch("Kochi", INDIA, entity);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
        ownOffs(admin, ashaId, "[{\"dayOfWeek\":7,\"weeks\":[1,2,3,4,5],\"halfDay\":false}]", LATER).andExpect(status().is2xxSuccessful());
        at(DAY, "12:00");
        overtimeAsk(mgr, DAY, "18:00", "20:00").andExpect(jsonPath("$.code").value("extra.no-shift"));
        for (var date : List.of(LATER, LATER.plusDays(1))) {
            hrPunch(ashaId, "IN", date, "09:00");
            hrPunch(ashaId, "OUT", date, "18:00");
        }
        var list = read(admin, "/api/v1/attendance/no-shift");
        var asked = JsonPath.<List<Map<String, Object>>>read(list, "$[?(@.employeeId=='" + ashaId + "')]").getFirst();
        assertThat(asked).containsEntry("since", LATER.toString());
        assertThat((int) asked.get("days")).isGreaterThanOrEqualTo(2);
        send(asha, get("/api/v1/attendance/no-shift"), "").andExpect(status().isForbidden());
        assertThat(asCompany(noShift::remind)).as("a Monday").isEqualTo(1);
        assertThat(told(admin)).contains("attendance.no-shift");
        at(DAY.plusDays(1), "12:00");
        assertThat(asCompany(noShift::remind)).as("a Tuesday").isZero();
        at(LocalDate.of(2027, 1, 28), "12:00");
        assertThat(asCompany(noShift::remind)).as("three days before the end").isEqualTo(1);
        at(DAY, "12:00");
        give(free("Office", "09:00", "17:00"), LATER).andExpect(status().is2xxSuccessful());
        assertThat(statusOf(LATER)).isEqualTo("PRESENT");
        assertThat(JsonPath.<List<?>>read(read(admin, "/api/v1/attendance/no-shift"), "$[?(@.employeeId=='" + ashaId + "')]")).isEmpty();
    }

    // ----- helpers -----

    /** Asha has 09:00 to 18:00 with an hour's break; a full day is 7 hours. */
    private void office() throws Exception {
        offices(420);
    }

    private void offices(int full) throws Exception {
        at(LATER.plusDays(3), "12:00");
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "09:00", "18:00", 60, full, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
    }

    private void nights() throws Exception {
        at(LATER.plusDays(3), "12:00");
        var kochi = branch("Kochi", INDIA, entity);
        shift(kochi, "22:00", "06:00", 0, 480, 240);
        job(ashaId, kochi, "2026-01-01", "ACTIVE", mgrId);
    }

    private void at(LocalDate date, String time) {
        clock.now = date.atTime(java.time.LocalTime.parse(time)).atZone(INDIA).toInstant();
    }

    private static String body(String employee, String kind, LocalDate date, String from, String to, String reason) {
        return "{\"employeeId\":\"" + employee + "\",\"kind\":\"" + kind + "\",\"date\":\"" + date + "\",\"startTime\":\"" + from
                + "\",\"endTime\":\"" + to + "\",\"reason\":\"" + reason + "\"}";
    }

    private ResultActions overtimeAsk(Person who, LocalDate date, String from, String to) throws Exception {
        return send(who, post(EXTRAS), body(ashaId, "OVERTIME", date, from, to, "Year end"));
    }

    private String overtime(LocalDate date, String from, String to) throws Exception {
        return idOf(overtimeAsk(mgr, date, from, to));
    }

    private String dayOff(LocalDate date, String from, String to) throws Exception {
        return idOf(send(mgr, post(EXTRAS), body(ashaId, "DAY_OFF", date, from, to, "Stock taking")));
    }

    private ResultActions answer(Person who, String id, boolean accept, String note) throws Exception {
        return send(who, post(EXTRAS + "/" + id + "/answer"), "{\"accept\":" + accept + (note == null ? "" : ",\"note\":\"" + note + "\"") + "}");
    }

    private ResultActions change(String id, LocalDate date, String from, String to, String reason) throws Exception {
        var version = JsonPath.<Integer>read(detail(mgr, id), "$.work.version");
        return send(mgr, put(EXTRAS + "/" + id), body(ashaId, "OVERTIME", date, from, to, reason).replace("}", ",\"version\":" + version + "}"));
    }

    private static void refused(ResultActions result, String code) throws Exception {
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    private String detail(Person who, String id) throws Exception {
        return read(who, EXTRAS + "/" + id);
    }

    private String standing(String id) throws Exception {
        return JsonPath.read(detail(mgr, id), "$.work.status");
    }

    private String totals(LocalDate from, LocalDate to) throws Exception {
        return read(admin, "/api/v1/attendance/totals?from=" + from + "&to=" + to);
    }

    private List<String> told(Person who) throws Exception {
        return JsonPath.read(read(who, "/api/v1/notifications?page=0&size=50"), "$.items[*].type");
    }
}

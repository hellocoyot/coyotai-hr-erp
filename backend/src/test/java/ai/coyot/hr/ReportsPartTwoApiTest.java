package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The reports of step 2.9 (docs/specs/2.9-reports-part-2.md), with answers worked out by hand. Two weeks of November
 * 2026, 2 to 14, seen on Sunday the 15th. Mira never punches. Asha moves from Kochi (Care) to Goa (Ward) on the 10th:
 *
 * <pre>
 * 2  09:30 to 18:00  7h30, half day, 30 late       10  09:20 to 18:20  8h, 20 late
 * 3  09:00 to 17:30  7h30, half day, 30 early      11  nothing
 * 4  09:00 to 20:00  2h overtime, approved         12  09:00 to 18:45  45 min overtime, rejected
 * 5  09:00 to 19:00  1h overtime, waiting          13, 14  nothing
 * 6  casual leave    7  nothing    8  Sunday       9  unpaid leave in the morning, 13:30 to 18:00 (4h)
 * </pre>
 */
class ReportsPartTwoApiTest extends LeaveApiSupport {

    private static final String TWO_WEEKS = "f.from=2026-11-02&f.to=2026-11-14";

    @Autowired AttendanceDayRepository dayRepository;

    private String goa;
    private String ward;

    private void twoWeeks() throws Exception {
        goa = branch("Goa", INDIA, entity);
        var hours = created("/api/v1/shifts", shiftJson("09:00", "18:00", 60, 480, 240, null).replace("\"Shift\"", "\"Goa hours\"").replace("\"S\"", "\"G\""));
        send(admin, put("/api/v1/shifts/branch-defaults/" + goa), "{\"shiftId\":\"" + hours + "\",\"validFrom\":\"2026-01-01\"}").andExpect(status().isNoContent());
        ward = created(ORG + "/departments", "{\"name\":\"Ward\"}");
        department = ward;
        job(ashaId, goa, "2026-11-10", "ACTIVE", mgrId);
        at(LocalDate.of(2026, 11, 15), 12);
        punches("2026-11-02", "09:30", "18:00");
        punches("2026-11-03", "09:00", "17:30");
        punches("2026-11-04", "09:00", "20:00");
        punches("2026-11-05", "09:00", "19:00");
        send(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(casual, "10", "Days from the old list")).andExpect(status().isNoContent());
        entered(ask(casual, "2026-11-06", "2026-11-06"), true);
        entered(half(type("Loss of pay"), "2026-11-09", "FIRST"), true);
        punches("2026-11-09", "13:30", "18:00");
        punches("2026-11-10", "09:20", "18:20");
        punches("2026-11-12", "09:00", "18:45");
        approve(mgr, overtimeRequest("2026-11-04")).andExpect(status().is2xxSuccessful());
        send(mgr, post(APPROVALS + overtimeRequest("2026-11-12") + "/reject"), "{\"note\":\"Not asked for\"}").andExpect(status().is2xxSuccessful());
    }

    private String overtimeRequest(String date) {
        return asCompany(() -> transaction.execute(tx -> dayRepository.findByEmployeeIdAndWorkDate(UUID.fromString(ashaId),
                LocalDate.parse(date)).orElseThrow().getOvertimeRequestId().toString()));
    }

    @Test
    void attendanceByBranchCountsEachDayWhereThePersonWorkedOnIt() throws Exception {
        twoWeeks();
        var report = report(hr, "attendance-branches", TWO_WEEKS);
        assertThat(report.rows()).extracting(r -> r.get("name")).containsExactly("Goa", "Kochi");
        // Goa: only Asha, from the 10th.
        numbers(report.rows().get(0), Map.of("people", 1, "present", 2, "half", 0, "absent", 3, "off", 0, "late", 1, "worked", 16.75,
                "overtime", 0, "paidLeave", 0, "unpaidLeave", 0));
        // Kochi: Asha up to the 9th, and Mira on all twelve working days.
        numbers(report.rows().get(1), Map.of("people", 2, "present", 2, "half", 3, "absent", 13, "off", 2, "late", 1, "worked", 38));
        numbers(report.rows().get(1), Map.of("overtime", 2, "overtimeWaiting", 1, "paidLeave", 1, "unpaidLeave", 0.5));
        // Asha worked at both, and is one person in the total.
        numbers(report.total(), Map.of("people", 2, "present", 4, "half", 3, "absent", 16, "off", 2, "late", 2, "worked", 54.75,
                "overtime", 2, "paidLeave", 1, "unpaidLeave", 0.5));
        assertThat(report.total()).containsEntry("name", "Total");
        assertThat(report(hr, "attendance-branches", TWO_WEEKS + "&f.branch=" + goa).rows()).hasSize(1);
        assertThat(report(hr, "attendance-branches", TWO_WEEKS + "&f.legalEntity=" + entity).rows()).hasSize(2);
        assertThat(report(hr, "attendance-branches", TWO_WEEKS + "&f.legalEntity=" + entity("Second Pvt")).rows()).isEmpty();
        // The same numbers as the month totals of the Attendance page.
        var totals = report(hr, "attendance-totals", TWO_WEEKS + ALL_TOTALS);
        for (var key : List.of("present", "half", "absent", "off", "late", "worked", "overtime", "overtimeWaiting", "paidLeave", "unpaidLeave")) {
            assertThat(totals.rows().stream().mapToDouble(r -> number(r.get(key))).sum()).as(key).isEqualTo(number(report.total().get(key)));
        }
        // Without dates: this month.
        assertThat(report(hr, "attendance-branches", "").total().get("present")).isEqualTo(4);
    }

    private static final String ALL_TOTALS = "&columns=name,present,half,absent,off,late,worked,overtime,overtimeWaiting,paidLeave,unpaidLeave";

    @Test
    void theLateReportHasOneLineForEachPerson() throws Exception {
        twoWeeks();
        hrPunch(mgrId, "IN", LocalDate.of(2026, 11, 13), "10:00");
        hrPunch(mgrId, "OUT", LocalDate.of(2026, 11, 13), "18:00");
        var nina = employee("Nina"); // on time every day she came: not in the report
        job(nina, kochi, "2026-11-13", "ACTIVE", mgrId);
        hrPunch(nina, "IN", LocalDate.of(2026, 11, 13), "09:05");
        hrPunch(nina, "OUT", LocalDate.of(2026, 11, 13), "18:00");
        var all = "&columns=name,lateDays,lateMinutes,mostLate,earlyDays,earlyMinutes,mostEarly";
        var rows = report(hr, "attendance-late", TWO_WEEKS + all).rows();
        assertThat(rows).extracting(r -> r.get("name")).containsExactly("Asha Test", "Mira Test"); // most often late first
        numbers(rows.get(0), Map.of("lateDays", 2, "lateMinutes", 50, "mostLate", 30, "earlyDays", 1, "earlyMinutes", 30, "mostEarly", 30));
        numbers(rows.get(1), Map.of("lateDays", 1, "lateMinutes", 60, "mostLate", 60, "earlyDays", 0, "earlyMinutes", 0, "mostEarly", 0));
        assertThat(report(hr, "attendance-late", TWO_WEEKS + "&f.employee=" + mgrId).rows()).hasSize(1);
        assertThat(report(hr, "attendance-late", "f.from=2026-11-06&f.to=2026-11-08").rows()).isEmpty();
    }

    @Test
    void overtimeShowsWhatIsApprovedWaitingAndRejected() throws Exception {
        twoWeeks();
        var report = report(hr, "overtime", TWO_WEEKS);
        assertThat(report.rows()).extracting(r -> r.get("date")).containsExactly("2026-11-12", "2026-11-05", "2026-11-04");
        assertThat(report.rows()).extracting(r -> r.get("branch")).containsExactly("Goa", "Kochi", "Kochi");
        assertThat(report.rows()).extracting(r -> r.get("kind")).containsOnly("Overtime");
        assertThat(report.rows()).extracting(r -> r.get("rejected")).containsExactly(0.75, null, null);
        assertThat(report.rows()).extracting(r -> r.get("waiting")).containsExactly(null, 1.0, null);
        assertThat(report.rows()).extracting(r -> r.get("approved")).containsExactly(null, null, 2.0);
        numbers(report.total(), Map.of("approved", 2, "waiting", 1, "rejected", 0.75));
        var approved = report(hr, "overtime", TWO_WEEKS + "&f.status=APPROVED");
        assertThat(approved.rows()).hasSize(1);
        numbers(approved.total(), Map.of("approved", 2, "waiting", 0, "rejected", 0));
    }

    @Test
    void theRegisterHasALetterForEachDayOfTheMonth() throws Exception {
        twoWeeks();
        holiday("2026-11-13");
        var rows = report(hr, "attendance-register", "f.month=2026-11-20").rows();
        assertThat(rows).extracting(r -> r.get("name")).containsExactly("Asha Test", "Mira Test");
        var asha = rows.get(0);
        assertThat(letters(asha).subList(1, 14)).containsExactly("H", "H", "P", "P", "L", "A", "WO", "UL/P", "P", "A", "P", "A", "A");
        assertThat(letters(asha).subList(14, 31)).startsWith("WO").endsWith((Object) null); // 16 on: still to come, and there is no 31 November
        assertThat(letters(asha).subList(15, 31)).containsOnlyNulls();
        numbers(asha, Map.of("present", 4, "half", 3, "paidLeave", 1, "unpaidLeave", 0.5));
        assertThat(letters(rows.get(1)).get(12)).isEqualTo("HOL"); // a holiday of Kochi, not of Goa
        assertThat(report(hr, "attendance-register", "f.month=2026-12-01").rows()).isEmpty();
        assertThat(report(hr, "attendance-register", "").rows()).hasSize(2);
    }

    @Test
    void daysBeforeAttendanceStartsAreInNoReport() throws Exception {
        twoWeeks();
        send(admin, put("/api/v1/attendance/starts"), "{\"legalEntityId\":\"" + entity + "\",\"startsOn\":\"2026-11-09\",\"version\":-1}")
                .andExpect(status().isBadRequest()); // the approved overtime of the 4th
        send(admin, put("/api/v1/attendance/starts"), "{\"legalEntityId\":\"" + entity + "\",\"startsOn\":\"2026-11-04\",\"version\":-1}")
                .andExpect(status().isNoContent());
        assertThat(letters(report(hr, "attendance-register", "").rows().get(0)).subList(0, 5)).containsExactly(null, null, null, "P", "P");
        numbers(report(hr, "attendance-late", TWO_WEEKS).rows().get(0), Map.of("lateDays", 1, "lateMinutes", 20, "earlyDays", 0));
        numbers(report(hr, "attendance-branches", TWO_WEEKS).total(), Map.of("half", 1, "absent", 14));
    }

    // ----- leave -----

    @Test
    void leaveByDepartmentCountsEachDayWhereThePersonWorkedOnIt() throws Exception {
        twoWeeks();
        entered(ask(casual, "2026-11-19", "2026-11-20"), true);
        asked(ask(casual, "2026-11-23", "2026-11-23")); // waits: not counted
        var report = report(hr, "leave-departments", "");
        assertThat(report.rows()).extracting(r -> r.get("name")).containsExactly("Care", "Ward");
        var casualDays = "type-" + casual;
        var unpaidDays = "type-" + type("Loss of pay");
        numbers(report.rows().get(0), Map.of("people", 1, casualDays, 1, unpaidDays, 0.5, "total", 1.5, "unpaid", 0.5));
        numbers(report.rows().get(1), Map.of("people", 1, casualDays, 2, unpaidDays, 0, "total", 2, "unpaid", 0));
        numbers(report.total(), Map.of("people", 1, casualDays, 3, unpaidDays, 0.5, "total", 3.5, "unpaid", 0.5));
        assertThat(report(hr, "leave-departments", "f.department=" + ward).rows()).extracting(r -> r.get("name")).containsExactly("Ward");
        assertThat(report(hr, "leave-departments", "f.branch=" + kochi).rows()).extracting(r -> r.get("name")).containsExactly("Care");
        numbers(report(hr, "leave-departments", "f.from=2026-11-20&f.to=2026-11-20").total(), Map.of("total", 1));
        assertThat(report(hr, "leave-departments", "f.from=2026-10-01&f.to=2026-10-31").rows()).isEmpty();
        refused("leave-departments", "f.from=2026-11-20&f.to=2026-11-01", "leave.dates");
        // A kind that is switched off keeps its column, so the columns still add up.
        var version = JsonPath.<Integer>read(read(admin, "/api/v1/leave-policies/" + policy), "$.policy.version");
        send(admin, put("/api/v1/leave-policies/" + policy + "/rules/" + casual), "{\"included\":false,\"validFrom\":\"2026-11-15\",\"version\":" + version + "}")
                .andExpect(status().isNoContent());
        send(admin, put("/api/v1/leave-types/" + casual + "/active"), "{\"active\":false}").andExpect(status().is2xxSuccessful());
        numbers(report(hr, "leave-departments", "").total(), Map.of(casualDays, 3, "total", 3.5));
    }

    @Test
    void leaveHistoryShowsEveryChangeWithTheBalanceAfterIt() throws Exception {
        twoWeeks();
        send(hr, post(leaveOf(ashaId) + "/adjustments"), adjustment(casual, "-2.5", "Secret illness")).andExpect(status().isNoContent());
        var second = entered(ask(casual, "2026-11-19", "2026-11-20"), true);
        send(hr, post("/api/v1/leave-requests/" + second + "/cancel"), cancel("2026-11-20", "2026-11-20")).andExpect(status().is2xxSuccessful());
        creditJob();
        var rows = report(hr, "leave-history", "f.employee=" + ashaId).rows();
        assertThat(rows).extracting(r -> r.get("date")).isSortedAccordingTo((a, b) -> ((String) b).compareTo((String) a));
        var own = rows.stream().filter(r -> r.get("leave").equals("Casual leave")).toList();
        // Every balance is the one below it and the days of its own line, and the last one is the balance of the Leave tab.
        for (var i = 0; i < own.size(); i++) {
            var below = i == own.size() - 1 ? 0 : number(own.get(i + 1).get("balance"));
            assertThat(number(own.get(i).get("balance"))).as(own.toString()).isEqualTo(below + number(own.get(i).get("days")));
        }
        // The clock of the test stands still, so changes of one day may come in any order.
        var words = own.stream().map(r -> r.get("what") + " " + r.get("days")).toList();
        assertThat(words.subList(0, 2)).containsExactlyInAnyOrder("Given back 1.0", "Leave taken -2.0");
        assertThat(words.subList(2, 4)).containsExactlyInAnyOrder("Corrected by HR -2.5", "Corrected by HR 10.0");
        assertThat(words.subList(4, 6)).containsExactly("Leave taken -1.0", "Added 1.0");
        assertThat(own.subList(0, 2)).allMatch(r -> "2026-11-19".equals(r.get("date")) && "2026-11-20".equals(r.get("lastDay")));
        // Eleven months of one day each and 10 from HR, less 1 + 2.5 + 2 days, and 1 given back.
        assertThat(number(own.get(0).get("balance"))).isEqualTo(16.5);
        var unpaid = rows.stream().filter(r -> r.get("leave").equals("Loss of pay")).toList();
        assertThat(unpaid).hasSize(1);
        assertThat(unpaid.getFirst()).containsEntry("what", "Leave taken").containsEntry("days", -0.5).containsEntry("balance", null);
        assertThat(rows.toString()).doesNotContain("Secret illness");
        // Without a person: this month, of everyone. With days or a kind: only those, and the balance stays the true one.
        assertThat(report(hr, "leave-history", "").rows()).extracting(r -> r.get("name")).contains("Asha Test", "Mira Test");
        assertThat(report(hr, "leave-history", "").rows()).allMatch(r -> ((String) r.get("date")).startsWith("2026-11"));
        // On one day the people stand by name.
        assertThat(report(hr, "leave-history", "f.from=2026-11-01&f.to=2026-11-01").rows()).extracting(r -> r.get("name")).containsExactly("Asha Test", "Mira Test");
        var some = report(hr, "leave-history", "f.employee=" + ashaId + "&f.type=" + casual + "&f.from=2026-11-19").rows();
        assertThat(some).hasSize(2);
        assertThat(some.get(0)).isEqualTo(own.get(0));
    }

    /** The list was empty, and the Excel file of People → Leave failed when a kind was chosen. */
    @Test
    void theLeaveReportCanBeNarrowedToOneKindOfLeave() throws Exception {
        twoWeeks();
        var kinds = JsonPath.<List<String>>read(read(hr, "/api/v1/reports/leave-requests"), "$.filters[?(@.name=='type')].options[*].label");
        assertThat(kinds).contains("Casual leave", "Loss of pay");
        assertThat(report(hr, "leave-requests", "").rows()).hasSize(2);
        assertThat(report(hr, "leave-requests", "f.type=" + casual).rows()).extracting(r -> r.get("leave")).containsExactly("Casual leave");
        var file = mvc.perform(get("/api/v1/reports/leave-requests/export?format=xlsx&f.type=" + casual).cookie(hr.session()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var book = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(file))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(1);
        }
    }

    // ----- who may see what -----

    @Test
    void eachRoleSeesThePeopleItReachesAndOtherCompaniesNobody() throws Exception {
        twoWeeks();
        var codes = List.of("attendance-branches", "attendance-late", "overtime", "attendance-register", "leave-departments", "leave-history");
        assertThat(JsonPath.<List<String>>read(read(hr, "/api/v1/reports"), "$[*].code")).containsAll(codes);
        for (var code : codes) {
            assertThat(report(hr, code, "").rows()).as(code).isNotEmpty();
            for (var who : List.of(asha, mgr)) { // no attendance.view or leave.view
                send(who, get("/api/v1/reports/" + code + "/run"), "").andExpect(status().isForbidden());
            }
        }
        // HR of Goa reaches Asha, who works there now, and not Mira.
        var far = person(false);
        give(far, BuiltinRole.HR_EXECUTIVE, ScopeType.BRANCHES, List.of(UUID.fromString(goa)));
        assertThat(report(far, "attendance-register", "").rows()).extracting(r -> r.get("name")).containsExactly("Asha Test");
        numbers(report(far, "attendance-branches", "").total(), Map.of("people", 1));
        assertThat(report(far, "leave-history", "f.employee=" + mgrId).rows()).isEmpty();
        assertThat(report(far, "leave-departments", "").rows()).hasSize(1);
        var home = company;
        company = companies.createCompany("Other " + UUID.randomUUID(), null);
        var stranger = person(true);
        company = home;
        for (var code : codes) {
            var filter = code.equals("attendance-register") || code.equals("attendance-late") || code.equals("overtime") || code.equals("leave-history")
                    ? "f.employee=" + ashaId : "";
            assertThat(report(stranger, code, filter).rows()).as(code).isEmpty();
        }
    }

    @Test
    void tooManyDaysAreRefusedAndTheFileEndsWithTheTotal() throws Exception {
        twoWeeks();
        for (var code : List.of("attendance-branches", "attendance-late", "overtime")) {
            refused(code, "f.from=2026-09-01&f.to=2026-11-30", "attendance.range");
        }
        var file = mvc.perform(get("/api/v1/reports/attendance-branches/export?format=xlsx&" + TWO_WEEKS).cookie(hr.session())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(file))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getLastRowNum()).isEqualTo(3);
            assertThat(sheet.getRow(3).getCell(0).getStringCellValue()).isEqualTo("Total");
            assertThat(sheet.getRow(3).getCell(1).getNumericCellValue()).isEqualTo(2);
        }
    }

    // ----- helpers -----

    private record Report(List<Map<String, Object>> rows, Map<String, Object> total) {
    }

    /** A report as the screen gets it, each line by column. */
    private Report report(Person who, String code, String filters) throws Exception {
        var text = read(who, "/api/v1/reports/" + code + "/run?size=200&" + filters);
        var keys = JsonPath.<List<String>>read(text, "$.columns[*].key");
        var rows = new ArrayList<Map<String, Object>>();
        for (var line : JsonPath.<List<List<Object>>>read(text, "$.rows")) {
            rows.add(line(keys, line));
        }
        var total = JsonPath.<Map<String, Object>>read(text, "$").get("totalRow");
        return new Report(rows, total == null ? null : line(keys, (List<?>) total));
    }

    private static Map<String, Object> line(List<String> keys, List<?> values) {
        var out = new LinkedHashMap<String, Object>();
        for (var i = 0; i < keys.size(); i++) {
            out.put(keys.get(i), values.get(i));
        }
        return out;
    }

    private static void numbers(Map<String, Object> row, Map<String, Number> expected) {
        expected.forEach((key, value) -> {
            assertThat(row).containsKey(key);
            assertThat(number(row.get(key))).as(key + " in " + row).isEqualTo(value.doubleValue());
        });
    }

    private static double number(Object value) {
        assertThat(value).isInstanceOf(Number.class);
        return ((Number) value).doubleValue();
    }

    private static List<Object> letters(Map<String, Object> row) {
        var out = new ArrayList<Object>();
        for (var day = 1; day <= 31; day++) {
            out.add(row.get("d" + day));
        }
        return out;
    }

    private void refused(String code, String filters, String problem) throws Exception {
        send(hr, get("/api/v1/reports/" + code + "/run?" + filters), "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(problem));
    }
}

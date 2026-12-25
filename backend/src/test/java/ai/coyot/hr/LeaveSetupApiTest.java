package ai.coyot.hr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.coyot.hr.access.application.RoleService;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.access.domain.ScopeType;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRepository;
import ai.coyot.hr.leave.infrastructure.LeavePolicyRuleRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.platform.application.PlatformCompanyService;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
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
 * Step 2.5: leave types, leave policies (who they are for, their order and their dated rules), the leave year and new
 * joiner rule of each legal company, and "check a person". The pure calculations are in {@code LeaveRulesTest}.
 */
@org.springframework.test.context.TestPropertySource(properties = "test.own-context=leavesetup")
class LeaveSetupApiTest extends IntegrationTest {

    static final String PASSWORD = "violet-harbour-42";
    static final String API = "/api/v1/employees";
    static final String ORG = "/api/v1/organization";
    static final String TYPES = "/api/v1/leave-types";
    static final String POLICIES = "/api/v1/leave-policies";
    static final String SETTINGS = "/api/v1/leave-settings";
    static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);
    static final int YEAR = TODAY.getYear();
    static final String JAN_1 = YEAR + "-01-01";

    record Person(UUID id, Cookie session) {
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CompanyService companies;
    @Autowired
    PlatformCompanyService platform;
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
    LeaveTypeRepository types;
    @Autowired
    LeavePolicyRepository policies;
    @Autowired
    LeavePolicyRuleRepository rules;

    UUID companyA;
    UUID companyB;
    Person adminA;
    Person adminB;
    Person hrA;
    Person executive;
    String entityA;
    String kochi;
    String pune;
    String department;
    String nurse;
    String permanent;
    String contract;
    String asha;   // Kochi, permanent, joined long ago, female
    String ravi;   // Pune, contract, joined long ago, male

    @BeforeEach
    void setUp() throws Exception {
        companyA = companies.createCompany("Alpha " + UUID.randomUUID(), null);
        companyB = companies.createCompany("Beta " + UUID.randomUUID(), null);
        adminA = person(companyA, true);
        adminB = person(companyB, true);
        hrA = person(companyA, false);
        executive = person(companyA, false);
        assign(hrA, BuiltinRole.HR_MANAGER);
        assign(executive, BuiltinRole.HR_EXECUTIVE);
        entityA = entity(adminA, "Alpha Pvt", "IN", "INR");
        kochi = branch(adminA, "Kochi A", entityA);
        pune = branch(adminA, "Pune A", entityA);
        department = created(adminA, ORG + "/departments", "{\"name\":\"Care\"}");
        nurse = created(adminA, ORG + "/lists/designations", "{\"name\":\"Nurse\",\"sortOrder\":1}");
        var kinds = read(adminA, ORG + "/lists/employment_types");
        permanent = JsonPath.<List<String>>read(kinds, "$.items[?(@.name=='Permanent')].id").getFirst();
        contract = JsonPath.<List<String>>read(kinds, "$.items[?(@.name=='Contract')].id").getFirst();
        asha = employee("Asha", "FEMALE", "2020-03-10", kochi, permanent, "");
        ravi = employee("Ravi", "MALE", "2020-03-10", pune, contract, "");
    }

    // ----- leave types -----

    @Test
    void everyCompanyStartsWithEightTypesAndMayAddItsOwn() throws Exception {
        var list = read(hrA, TYPES);
        assertThat(JsonPath.<List<String>>read(list, "$[*].name")).containsExactly("Casual leave", "Sick leave", "Earned leave",
                "Annual leave", "Maternity leave", "Paternity leave", "Loss of pay", "Compensatory off");
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.active==false)].name")).containsExactly("Annual leave");
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.paid==false)].name")).containsExactly("Loss of pay");

        var marriage = created(hrA, TYPES, "{\"name\":\"Marriage leave\",\"shortCode\":\"MRL\",\"paid\":true}");
        refused(hrA, post(TYPES), "{\"name\":\"marriage LEAVE\",\"shortCode\":\"X\",\"paid\":true}", "leave-type.name-taken");
        refused(hrA, post(TYPES), "{\"name\":\"Other\",\"shortCode\":\"mrl\",\"paid\":true}", "leave-type.name-taken");
        refused(hrA, post(TYPES), "{\"name\":\" \",\"shortCode\":\"X\",\"paid\":true}", "leave-type.name");
        refused(hrA, post(TYPES), "{\"name\":\"Other\",\"shortCode\":\"12345678901\",\"paid\":true}", "leave-type.code");
        // Not used by a policy yet: paid or unpaid may still change. A stale copy is refused.
        ok(hrA, put(TYPES + "/" + marriage), "{\"name\":\"Wedding leave\",\"shortCode\":\"WL\",\"paid\":false,\"version\":0}");
        send(hrA, put(TYPES + "/" + marriage), "{\"name\":\"Old\",\"shortCode\":\"WL\",\"paid\":false,\"version\":0}")
                .andExpect(status().isConflict());
        // Loss of pay is always there.
        refused(hrA, put(TYPES + "/" + type("Loss of pay") + "/active"), "{\"active\":false}", "leave-type.always-on");
        assertThat(audited("Leave type")).isGreaterThanOrEqualTo(2);
    }

    @Test
    void aTypeInAPolicyIsTakenOutBeforeItIsSwitchedOff() throws Exception {
        var policy = policy("Office", "TEMPLATE", JAN_1, "");
        var casual = type("Casual leave");
        assertThat(JsonPath.<List<String>>read(send(hrA, put(TYPES + "/" + casual + "/active"), "{\"active\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("leave-type.in-policy"))
                .andReturn().getResponse().getContentAsString(), "$.items")).containsExactly("Office");
        refused(hrA, put(TYPES + "/" + casual), "{\"name\":\"Casual leave\",\"shortCode\":\"CL\",\"paid\":false,\"version\":0}",
                "leave-type.paid-fixed");
        ok(hrA, put(POLICIES + "/" + policy + "/rules/" + casual), "{\"included\":false,\"version\":" + version(policy) + "}");
        ok(hrA, put(TYPES + "/" + casual + "/active"), "{\"active\":false}");
        assertThat(ruleNames(policy)).doesNotContain("Casual leave");
        // Switched off, it cannot be put back, and a new policy from the template leaves it out.
        refused(hrA, put(POLICIES + "/" + policy + "/rules/" + casual),
                "{\"included\":true,\"rule\":" + rule("MONTHLY", "12", "") + ",\"version\":" + version(policy) + "}", "leave-rule.type-off");
        assertThat(ruleNames(policy("Second", "TEMPLATE", JAN_1, ""))).doesNotContain("Casual leave").contains("Sick leave");
    }

    // ----- policies -----

    @Test
    void aPolicyStartsFromTheCountryTemplateAndIsSampleUntilConfirmed() throws Exception {
        var id = policy("Office", "TEMPLATE", JAN_1, "");
        var detail = read(hrA, POLICIES + "/" + id);
        assertThat(JsonPath.<Boolean>read(detail, "$.policy.sample")).isTrue();
        assertThat(ruleNames(id)).containsExactly("Casual leave", "Sick leave", "Earned leave", "Maternity leave",
                "Paternity leave", "Compensatory off");
        var earned = ruleOf(detail, "Earned leave");
        assertThat(earned).containsEntry("credit", "MONTHLY").containsEntry("days", 18.0).containsEntry("usable", "AFTER_MONTHS")
                .containsEntry("usableMonths", 6).containsEntry("carryDays", 30.0).containsEntry("encashRest", true)
                .containsEntry("encashOnExit", true).containsEntry("noticeDays", 7).containsEntry("offsCount", false);
        assertThat(ruleOf(detail, "Sick leave")).containsEntry("lateDays", 7).containsEntry("documentAfterDays", 2)
                .containsEntry("credit", "YEARLY");
        assertThat(ruleOf(detail, "Maternity leave")).containsEntry("days", 182.0).containsEntry("offsCount", true)
                .containsEntry("gender", "FEMALE").containsEntry("credit", "PER_CASE");
        assertThat(ruleOf(detail, "Compensatory off")).containsEntry("compOffValidDays", 60).containsEntry("credit", "WORKED");
        ok(hrA, post(POLICIES + "/" + id + "/confirm"), "");
        assertThat(JsonPath.<Boolean>read(read(hrA, POLICIES + "/" + id), "$.policy.sample")).isFalse();

        // Only India has a template so far; another country starts empty or from a copy.
        var gulf = entity(adminA, "Alpha Gulf", "AE", "AED");
        refused(hrA, post(POLICIES), create("Gulf", gulf, "TEMPLATE", JAN_1, ""), "leave-policy.no-template");
        var copy = created(hrA, POLICIES, "{\"name\":\"Gulf\",\"legalEntityId\":\"" + gulf + "\",\"start\":\"COPY\",\"copyFrom\":\"" + id + "\"}");
        assertThat(ruleNames(copy)).isEqualTo(ruleNames(id));
        refused(hrA, post(POLICIES), create("office", entityA, "EMPTY", JAN_1, ""), "leave-policy.name-taken");
        refused(hrA, post(POLICIES), create("", entityA, "EMPTY", JAN_1, ""), "leave-policy.name");
        refused(hrA, post(POLICIES), create("Copy", entityA, "COPY", JAN_1, ""), "leave-policy.copy");
        // A branch of another legal company does not belong here.
        refused(hrA, post(POLICIES), create("Mixed", gulf, "EMPTY", JAN_1, ",\"people\":" + people(kochi, null)), "leave-policy.people");
    }

    @Test
    void theFirstPolicyThatFitsIsUsedAndTheOrderCountsFromADate() throws Exception {
        var everyone = policy("Everyone", "TEMPLATE", JAN_1, "");
        assertThat(checkedPolicy(asha)).isEqualTo("Everyone");
        var permanentKochi = policy("Kochi permanent", "TEMPLATE", JAN_1, ",\"people\":" + people(kochi, permanent));
        assertThat(checkedPolicy(asha)).isEqualTo("Everyone"); // a new policy is tried last
        ok(hrA, put(POLICIES + "/order"), order(TODAY.plusDays(30).toString(), permanentKochi, everyone));
        assertThat(checkedPolicy(asha)).isEqualTo("Everyone"); // not yet
        ok(hrA, put(POLICIES + "/order"), order(null, permanentKochi, everyone));
        assertThat(checkedPolicy(asha)).isEqualTo("Kochi permanent");
        assertThat(checkedPolicy(ravi)).isEqualTo("Everyone");
        assertThat(JsonPath.<List<String>>read(read(hrA, POLICIES), "$[*].name")).containsExactly("Kochi permanent", "Everyone");
        send(hrA, put(POLICIES + "/order"), order(null, everyone)).andExpect(status().isConflict());

        // Everyone is switched off: Ravi fits nothing and has only loss of pay.
        assertThat(JsonPath.<Integer>read(read(hrA, POLICIES + "/coverage"), "$.withoutPolicy")).isZero();
        ok(hrA, put(POLICIES + "/" + everyone), change("Everyone", false, people(null, null), null, version(everyone)));
        assertThat(checkedPolicy(ravi)).isNull();
        var coverage = read(hrA, POLICIES + "/coverage");
        assertThat(JsonPath.<Integer>read(coverage, "$.employees")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(coverage, "$.withoutPolicy")).isEqualTo(1);
    }

    @Test
    void aChangeCountsFromItsDateAndTheHistorySaysWhatChanged() throws Exception {
        var id = policy("Office", "TEMPLATE", JAN_1, "");
        var casual = type("Casual leave");
        var stale = version(id);
        ok(hrA, put(POLICIES + "/" + id + "/rules/" + casual), "{\"included\":true,\"rule\":" + rule("MONTHLY", "8", "")
                + ",\"validFrom\":\"" + TODAY.plusDays(40) + "\",\"version\":" + stale + "}");
        send(hrA, put(POLICIES + "/" + id + "/rules/" + casual), "{\"included\":true,\"rule\":" + rule("MONTHLY", "9", "")
                + ",\"version\":" + stale + "}").andExpect(status().isConflict());
        var detail = read(hrA, POLICIES + "/" + id);
        assertThat(ruleOf(detail, "Casual leave")).containsEntry("days", 12.0); // still the old one today
        assertThat(JsonPath.<List<String>>read(detail, "$.rules[?(@.leaveTypeId=='" + casual + "')].nextChange"))
                .containsExactly(TODAY.plusDays(40).toString());
        assertThat(JsonPath.<String>read(detail, "$.history[0].kind")).isEqualTo("RULE_CHANGED");
        assertThat(JsonPath.<String>read(detail, "$.history[0].leaveType")).isEqualTo("Casual leave");
        assertThat(JsonPath.<String>read(detail, "$.history[0].by")).isEqualTo("Test Person");
        assertThat(JsonPath.<List<Map<String, String>>>read(detail, "$.history[0].changes[?(@.field=='days')]"))
                .containsExactly(Map.of("field", "days", "from", "12", "to", "8"));
        // The same rule again changes nothing; a day before the policy starts is refused.
        refused(hrA, put(POLICIES + "/" + id + "/rules/" + casual), "{\"included\":true,\"rule\":" + rule("MONTHLY", "9", "")
                + ",\"validFrom\":\"" + (YEAR - 1) + "-12-31\",\"version\":" + version(id) + "}", "leave-policy.before-start");
        // Who it is for, with names in the history.
        ok(hrA, put(POLICIES + "/" + id), change("Office staff", true, people(kochi, null), null, version(id)));
        detail = read(hrA, POLICIES + "/" + id);
        assertThat(JsonPath.<String>read(detail, "$.policy.name")).isEqualTo("Office staff");
        assertThat(JsonPath.<List<String>>read(detail, "$.history[?(@.kind=='PEOPLE')].changes[0].to")).containsExactly("Kochi A");
        assertThat(audited("Leave rule")).isGreaterThanOrEqualTo(7);
        assertThat(audited("Leave policy people")).isGreaterThanOrEqualTo(2);
    }

    @Test
    void aRuleThatMakesNoSenseIsRefused() throws Exception {
        var id = policy("Office", "EMPTY", JAN_1, "");
        var casual = type("Casual leave");
        var version = version(id);
        for (var bad : Map.of(
                rule("MONTHLY", "7.3", ""), "leave-rule.days",
                rule("MONTHLY", "0", ""), "leave-rule.days",
                rule("MONTHLY", "12", ",\"usable\":\"AFTER_MONTHS\""), "leave-rule.months",
                rule("MONTHLY", "12", ",\"halfDays\":false,\"minDays\":0.5"), "leave-rule.request-days",
                rule("MONTHLY", "12", ",\"minDays\":4,\"maxDays\":3"), "leave-rule.request-days",
                rule("MONTHLY", "12", ",\"noticeDays\":7,\"lateDays\":7"), "leave-rule.notice",
                rule("MONTHLY", "12", ",\"documentAfterDays\":-1"), "leave-rule.document",
                rule("MONTHLY", "12", ",\"carryDays\":5,\"carryMonths\":13"), "leave-rule.year-end",
                rule("WORKED", "12", ""), "leave-rule.incomplete").entrySet()) {
            refused(hrA, put(POLICIES + "/" + id + "/rules/" + casual),
                    "{\"included\":true,\"rule\":" + bad.getKey() + ",\"version\":" + version + "}", bad.getValue());
        }
        refused(hrA, put(POLICIES + "/" + id + "/rules/" + type("Loss of pay")),
                "{\"included\":true,\"rule\":" + rule("MONTHLY", "12", "") + ",\"version\":" + version + "}", "leave-rule.loss-of-pay");
        refused(hrA, put(POLICIES + "/" + id + "/rules/" + type("Compensatory off")),
                "{\"included\":true,\"rule\":" + rule("WORKED", null, "") + ",\"version\":" + version + "}", "leave-rule.expiry");
        refused(hrA, put(POLICIES + "/" + id + "/rules/" + casual), "{\"included\":false,\"version\":" + version + "}", "leave-rule.not-there");
    }

    // ----- check a person -----

    @Test
    void checkingAPersonShowsTheDaysOfTheLeaveYear() throws Exception {
        policy("Office", "TEMPLATE", JAN_1, "");
        var check = read(hrA, POLICIES + "/check/" + asha);
        assertThat(JsonPath.<String>read(check, "$.yearStart")).isEqualTo(JAN_1);
        assertThat(JsonPath.<String>read(check, "$.yearEnd")).isEqualTo(YEAR + "-12-31");
        assertThat(line(check, "Casual leave")).containsEntry("days", 12.0).containsEntry("daysSoFar", (double) TODAY.getMonthValue());
        assertThat(line(check, "Sick leave")).containsEntry("days", 12.0).containsEntry("daysSoFar", 12.0);
        assertThat(line(check, "Earned leave")).containsEntry("days", 18.0).containsEntry("usableFrom", "2020-09-10");
        assertThat(line(check, "Maternity leave")).containsEntry("days", 182.0);
        assertThat(JsonPath.<List<String>>read(check, "$.lines[*].leaveType")).doesNotContain("Paternity leave", "Loss of pay");
        assertThat(JsonPath.<List<String>>read(read(hrA, POLICIES + "/check/" + ravi), "$.lines[*].leaveType"))
                .contains("Paternity leave").doesNotContain("Maternity leave");
        // Someone without a job has no policy to look for.
        var jobless = created(hrA, API, personBody("Jo", "OTHER"));
        send(hrA, get(POLICIES + "/check/" + jobless), "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("leave-check.no-job"));
    }

    @Test
    void eachLegalCompanyChoosesItsNewJoinerRuleAndLeaveYear() throws Exception {
        // The leave year starts last month, and Nila joined on the 20th of it: eleven whole months and a part.
        var first = TODAY.withDayOfMonth(1).minusMonths(1);
        var joiner = employee("Nila", "FEMALE", first.withDayOfMonth(20).toString(), kochi, permanent, "");
        assertThat(JsonPath.<Boolean>read(read(hrA, SETTINGS), "$[0].noPolicies")).isTrue();
        ok(hrA, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":" + first.getMonthValue() + "}"); // before any policy: from the beginning
        ok(hrA, put(SETTINGS + "/" + entityA + "/new-joiners"), "{\"rule\":\"FULL_MONTH\"}");
        policy("Office", "TEMPLATE", first.toString(), "");
        var check = read(hrA, POLICIES + "/check/" + joiner);
        assertThat(JsonPath.<String>read(check, "$.yearStart")).isEqualTo(first.toString());
        assertThat(line(check, "Earned leave")).containsEntry("days", 18.0);
        joinerRule("BY_15TH", first);
        assertThat(line(read(hrA, POLICIES + "/check/" + joiner), "Earned leave")).containsEntry("days", 16.5);
        // By exact days, about half a day more: 17 whatever the length of the month.
        joinerRule("EXACT_DAYS", first);
        assertThat(line(read(hrA, POLICIES + "/check/" + joiner), "Earned leave")).containsEntry("days", 17.0);
        // A change for people who join later leaves Nila's days alone.
        joinerRule("FULL_MONTH", first.withDayOfMonth(21));
        assertThat(line(read(hrA, POLICIES + "/check/" + joiner), "Earned leave")).containsEntry("days", 17.0);

        // The leave year starts on the 1st of its month only; with no date it is the next one.
        var next = TODAY.withDayOfMonth(1).plusMonths(3);
        refused(hrA, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":" + next.getMonthValue() + ",\"validFrom\":\"" + next.plusMonths(1) + "\"}", "leave-year.date");
        refused(hrA, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":" + next.getMonthValue() + ",\"validFrom\":\"" + next.plusDays(1) + "\"}", "leave-year.date");
        refused(hrA, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":13}", "leave-year.month");
        ok(hrA, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":" + next.getMonthValue() + "}");
        var settings = read(hrA, SETTINGS);
        assertThat(JsonPath.<Integer>read(settings, "$[0].startMonth")).isEqualTo(first.getMonthValue());
        assertThat(JsonPath.<Integer>read(settings, "$[0].nextStartMonth")).isEqualTo(next.getMonthValue());
        assertThat(JsonPath.<String>read(settings, "$[0].nextStart")).isEqualTo(next.toString());
        assertThat(JsonPath.<String>read(settings, "$[0].yearEnd")).isEqualTo(next.minusDays(1).toString());
    }

    private void joinerRule(String rule, LocalDate from) throws Exception {
        ok(hrA, put(SETTINGS + "/" + entityA + "/new-joiners"), "{\"rule\":\"" + rule + "\",\"validFrom\":\"" + from + "\"}");
    }

    @Test
    void workOnADayOffEarnsOnlyWhilePolicyGivesCompOff() throws Exception {
        var month = TODAY.withDayOfMonth(1);
        var office = policy("Office", "TEMPLATE", month.toString(), "");
        var shift = created(hrA, "/api/v1/shifts", """
                {"name":"Night","code":"N","flexible":false,"startTime":"22:00","endTime":"06:00","breakMinutes":0,
                 "fullDayMinutes":480,"halfDayMinutes":240,"lateGraceMinutes":10,"earlyGraceMinutes":10}""");
        ok(hrA, put("/api/v1/shifts/branch-defaults/" + kochi), "{\"shiftId\":\"" + shift + "\"}");
        // The attendance step has its own tests; here its results are given: worked on days off this month.
        offDay(month.minusDays(1), 600);          // before the policy: nothing
        offDay(month, 480);                       // a full day
        assertThat(line(read(hrA, POLICIES + "/check/" + asha), "Compensatory off")).containsEntry("days", 1.0);
        jdbcDay("update attendance_days set worked_minutes = 479 where work_date = ?", month);
        assertThat(line(read(hrA, POLICIES + "/check/" + asha), "Compensatory off")).containsEntry("days", 0.5);
        jdbcDay("update attendance_days set worked_minutes = 239 where work_date = ?", month);
        assertThat(((Number) line(read(hrA, POLICIES + "/check/" + asha), "Compensatory off").get("days")).doubleValue()).isZero();
        ok(hrA, put(POLICIES + "/" + office + "/rules/" + type("Compensatory off")),
                "{\"included\":false,\"validFrom\":\"" + month + "\",\"version\":" + version(office) + "}");
        assertThat(JsonPath.<List<String>>read(read(hrA, POLICIES + "/check/" + asha), "$.lines[*].leaveType")).doesNotContain("Compensatory off");
    }

    // ----- locked months -----

    @Test
    void aLockedMonthNeverChanges() throws Exception {
        var id = policy("Office", "TEMPLATE", JAN_1, "");
        var locked = TODAY.withDayOfMonth(1).minusMonths(2);
        assertThat(JsonPath.<String>read(read(hrA, SETTINGS), "$[0].openFrom")).isEqualTo(JAN_1);
        asCompany(companyA, () -> new JdbcTemplate(dataSource).update("""
                insert into attendance_locks (id, tenant_id, legal_entity_id, month_start, locked, created_at, updated_at, version)
                values (uuidv7(), ?, ?, ?, true, now(), now(), 0)""", companyA, UUID.fromString(entityA), locked));
        var before = locked.minusMonths(1).toString(); // an open month, but the locked one comes after it
        for (var day : List.of(locked.plusDays(9).toString(), before)) {
            refused(hrA, post(POLICIES), create("New " + day, entityA, "EMPTY", day, ""), "month.locked");
            refused(hrA, put(SETTINGS + "/" + entityA + "/new-joiners"), "{\"rule\":\"FULL_MONTH\",\"validFrom\":\"" + day + "\"}", "month.locked");
        }
        // The screen suggests the first open day, and the server accepts it.
        var open = locked.isBefore(LocalDate.parse(JAN_1).minusMonths(1)) ? JAN_1 : locked.plusMonths(1).toString();
        assertThat(JsonPath.<String>read(read(hrA, SETTINGS), "$[0].openFrom")).isEqualTo(open);
        policy("After the lock", "TEMPLATE", locked.plusMonths(1).toString(), "");
        // Dates inside this policy's life.
        if (!locked.isBefore(LocalDate.parse(JAN_1))) {
            refused(hrA, put(POLICIES + "/" + id), change("Office", false, people(null, null), locked.toString(), version(id)), "month.locked");
            refused(hrA, put(POLICIES + "/" + id + "/rules/" + type("Casual leave")), "{\"included\":false,\"validFrom\":\"" + locked
                    + "\",\"version\":" + version(id) + "}", "month.locked");
        }
        ok(hrA, put(POLICIES + "/" + id), change("Office", false, people(null, null), null, version(id)));
    }

    // ----- permissions, module and other companies -----

    @Test
    void onlyPeopleWithTheSetupPermissionAndTheModule() throws Exception {
        for (var path : List.of(TYPES, POLICIES, SETTINGS, POLICIES + "/coverage", POLICIES + "/check/" + asha)) {
            mvc.perform(get(path).cookie(executive.session())).andExpect(status().isForbidden());
            mvc.perform(get(path).cookie(adminA.session())).andExpect(status().isOk());
        }
        send(executive, post(TYPES), "{\"name\":\"X\",\"shortCode\":\"X\",\"paid\":true}").andExpect(status().isForbidden());
        send(executive, post(POLICIES), create("X", entityA, "EMPTY", JAN_1, "")).andExpect(status().isForbidden());
        ModuleControl.off(platform, companyA, "leave");
        mvc.perform(get(TYPES).cookie(hrA.session())).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("module.off"));
        ModuleControl.allOn(platform, companyA);
        mvc.perform(get(TYPES).cookie(hrA.session())).andExpect(status().isOk());
    }

    @Test
    void anotherCompanyCannotReadChangeOrDeleteAnything() throws Exception {
        ok(hrA, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":4}");
        ok(hrA, put(SETTINGS + "/" + entityA + "/new-joiners"), "{\"rule\":\"FULL_MONTH\"}");
        var one = policy("One", "TEMPLATE", JAN_1, "");
        var two = policy("Two", "EMPTY", JAN_1, "");
        ok(hrA, put(POLICIES + "/order"), order(null, two, one));
        var casual = type("Casual leave");

        assertThat(JsonPath.<List<Object>>read(read(adminB, POLICIES), "$")).isEmpty();
        assertThat(JsonPath.<List<String>>read(read(adminB, TYPES), "$[*].id")).hasSize(8).doesNotContain(casual);
        mvc.perform(get(POLICIES + "/" + one).cookie(adminB.session())).andExpect(status().isNotFound());
        mvc.perform(get(POLICIES + "/check/" + asha).cookie(adminB.session())).andExpect(status().isNotFound());
        send(adminB, put(TYPES + "/" + casual), "{\"name\":\"X\",\"shortCode\":\"X\",\"paid\":true,\"version\":0}").andExpect(status().isNotFound());
        send(adminB, put(TYPES + "/" + casual + "/active"), "{\"active\":false}").andExpect(status().isNotFound());
        send(adminB, put(POLICIES + "/" + one), change("X", false, people(null, null), null, 0)).andExpect(status().isNotFound());
        send(adminB, post(POLICIES + "/" + one + "/confirm"), "").andExpect(status().isNotFound());
        send(adminB, put(POLICIES + "/" + one + "/rules/" + casual), "{\"included\":false,\"version\":0}").andExpect(status().isNotFound());
        send(adminB, put(POLICIES + "/order"), order(null, one, two)).andExpect(status().isNotFound());
        send(adminB, put(SETTINGS + "/" + entityA + "/year"), "{\"startMonth\":1}").andExpect(status().isNotFound());
        send(adminB, put(SETTINGS + "/" + entityA + "/new-joiners"), "{\"rule\":\"BY_15TH\"}").andExpect(status().isNotFound());
        send(adminB, post(POLICIES), create("X", entityA, "EMPTY", JAN_1, "")).andExpect(status().isNotFound());
        // Company B's own policy cannot copy from A or name A's people.
        var entityB = entity(adminB, "Beta Pvt", "IN", "INR");
        refused(adminB, post(POLICIES), "{\"name\":\"X\",\"legalEntityId\":\"" + entityB + "\",\"start\":\"COPY\",\"copyFrom\":\"" + one + "\"}", "leave-policy.copy");
        refused(adminB, post(POLICIES), create("X", entityB, "EMPTY", JAN_1, ",\"people\":" + people(kochi, null)), "leave-policy.people");
        refused(adminB, post(POLICIES), create("X", entityB, "EMPTY", JAN_1, ",\"people\":" + people(null, permanent)), "leave-policy.people");

        // Through the repositories (both locks), and straight at the database (row security alone).
        asCompany(companyB, () -> {
            assertThat(policies.findById(UUID.fromString(one))).isEmpty();
            assertThat(types.findById(UUID.fromString(casual))).isEmpty();
            assertThat(rules.findByPolicyIdOrderByValidFromAsc(UUID.fromString(one))).isEmpty();
            return null;
        });
        for (var table : List.of("leave_types", "leave_years", "leave_joiner_rules", "leave_policies", "leave_policy_people",
                "leave_policy_orders", "leave_policy_rules")) {
            var counts = asCompany(companyB, () -> {
                var jdbc = new JdbcTemplate(dataSource);
                return List.of(jdbc.queryForObject("select count(*) from " + table + " where tenant_id = ?", Integer.class, companyA),
                        jdbc.update("update " + table + " set updated_by = null where tenant_id = ?", companyA),
                        jdbc.update("delete from " + table + " where tenant_id = ?", companyA));
            });
            assertThat(counts).as(table).containsExactly(0, 0, 0);
            assertThat(asCompany(companyA, () -> new JdbcTemplate(dataSource).queryForObject("select count(*) from " + table, Integer.class)))
                    .as(table + " of company A").isPositive();
        }
        assertThatThrownBy(() -> asCompany(companyB, () -> new JdbcTemplate(dataSource).update("""
                insert into leave_types (id, tenant_id, name, short_code, kind, paid, created_at, updated_at, version)
                values (uuidv7(), ?, 'X', 'X', 'STANDARD', true, now(), now(), 0)""", companyA)))
                .hasStackTraceContaining("row-level security");
        // The country templates are read only for the app.
        assertThatThrownBy(() -> new JdbcTemplate(dataSource).update("update leave_template_rules set days = 1"))
                .hasStackTraceContaining("permission denied");
    }

    // ----- helpers -----

    private String type(String name) throws Exception {
        return JsonPath.<List<String>>read(read(hrA, TYPES), "$[?(@.name=='" + name + "')].id").getFirst();
    }

    private String policy(String name, String start, String from, String more) throws Exception {
        return created(hrA, POLICIES, create(name, entityA, start, from, more));
    }

    private static String create(String name, String entity, String start, String from, String more) {
        return "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + entity + "\",\"start\":\"" + start + "\",\"validFrom\":\"" + from + "\"" + more + "}";
    }

    private static String people(String branch, String employmentType) {
        return "{\"branchIds\":[" + quoted(branch) + "],\"employmentTypeIds\":[" + quoted(employmentType) + "],\"categoryIds\":[],\"gradeIds\":[]}";
    }

    private static String quoted(String id) {
        return id == null ? "" : "\"" + id + "\"";
    }

    private static String change(String name, boolean active, String people, String from, int version) {
        return "{\"name\":\"" + name + "\",\"active\":" + active + ",\"people\":" + people + (from == null ? "" : ",\"validFrom\":\"" + from + "\"")
                + ",\"version\":" + version + "}";
    }

    private String order(String from, String... ids) {
        return "{\"legalEntityId\":\"" + entityA + "\",\"policyIds\":[\"" + String.join("\",\"", ids) + "\"]"
                + (from == null ? "" : ",\"validFrom\":\"" + from + "\"") + "}";
    }

    /** A plain rule; {@code more} overrides fields (the last one wins). */
    private static String rule(String credit, String days, String more) {
        return "{\"credit\":\"" + credit + "\"" + (days == null ? "" : ",\"days\":" + days) + ",\"usable\":\"FIRST_DAY\",\"minDays\":1,\"halfDays\":true"
                + ",\"noticeDays\":0,\"lateDays\":0,\"offsCount\":false,\"belowZeroDays\":0,\"carryDays\":0,\"encashRest\":false,\"encashOnExit\":false" + more + "}";
    }

    private int version(String policy) throws Exception {
        return JsonPath.read(read(hrA, POLICIES + "/" + policy), "$.policy.version");
    }

    private List<String> ruleNames(String policy) throws Exception {
        return JsonPath.read(read(hrA, POLICIES + "/" + policy), "$.policy.leaveTypes");
    }

    private Map<String, Object> ruleOf(String detail, String typeName) throws Exception {
        return JsonPath.<List<Map<String, Object>>>read(detail, "$.rules[?(@.leaveTypeId=='" + type(typeName) + "')].rule").getFirst();
    }

    private static Map<String, Object> line(String check, String type) {
        return JsonPath.<List<Map<String, Object>>>read(check, "$.lines[?(@.leaveType=='" + type + "')]").getFirst();
    }

    private String checkedPolicy(String employee) throws Exception {
        return JsonPath.<Map<String, Object>>read(read(hrA, POLICIES + "/check/" + employee), "$").get("policyName") instanceof String s ? s : null;
    }

    private void offDay(LocalDate day, int minutes) {
        asCompany(companyA, () -> new JdbcTemplate(dataSource).update("""
                insert into attendance_days (id, tenant_id, employee_id, work_date, status, worked_minutes, late_minutes, early_minutes,
                    overtime_minutes, overtime_status, worked_on_off_day, day_off_status, calculated_at, created_at, updated_at, version)
                values (uuidv7(), ?, ?, ?, 'WEEKLY_OFF', ?, 0, 0, 0, 'NONE', true, 'APPROVED', now(), now(), now(), 0)
                on conflict (tenant_id, employee_id, work_date) do update set status = 'WEEKLY_OFF', worked_minutes = excluded.worked_minutes,
                    worked_on_off_day = true""", companyA, UUID.fromString(asha), day, minutes));
    }

    private void jdbcDay(String sql, LocalDate day) {
        asCompany(companyA, () -> new JdbcTemplate(dataSource).update(sql, day));
    }

    private int audited(String type) {
        return asCompany(companyA, () -> new JdbcTemplate(dataSource).queryForObject(
                "select count(*) from audit_events where entity_type = ?", Integer.class, type));
    }

    private String entity(Person who, String name, String country, String currency) throws Exception {
        return created(who, ORG + "/legal-entities", "{\"name\":\"" + name + "\",\"countryCode\":\"" + country + "\",\"currency\":\"" + currency
                + "\",\"fiscalYearStartMonth\":4,\"registrations\":{}}");
    }

    private String branch(Person who, String name, String entity) throws Exception {
        return created(who, ORG + "/branches", "{\"name\":\"" + name + "\",\"legalEntityId\":\"" + entity + "\",\"timeZone\":\"Asia/Kolkata\",\"weeklyOffs\":[]}");
    }

    private static String personBody(String first, String gender) {
        return "{\"firstName\":\"" + first + "\",\"lastName\":\"Nair\",\"dateOfBirth\":\"1991-05-05\",\"gender\":\"" + gender
                + "\",\"contactNumber\":\"+91 98765 43210\"}";
    }

    private String employee(String first, String gender, String joined, String branch, String kind, String more) throws Exception {
        var id = created(hrA, API, personBody(first, gender));
        ok(hrA, post(API + "/" + id + "/job"), "{\"effectiveFrom\":\"" + joined + "\",\"dateOfJoining\":\"" + joined + "\",\"designationId\":\"" + nurse
                + "\",\"departmentId\":\"" + department + "\",\"locationId\":\"" + branch + "\",\"employmentTypeId\":\"" + kind
                + "\",\"employmentStatus\":\"ACTIVE\"" + more + "}");
        return id;
    }

    private String read(Person who, String path) throws Exception {
        return mvc.perform(get(path).cookie(who.session())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String created(Person who, String path, String body) throws Exception {
        return JsonPath.read(send(who, post(path), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private void ok(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        send(who, request, body).andExpect(status().isNoContent());
    }

    private void refused(Person who, MockHttpServletRequestBuilder request, String body, String code) throws Exception {
        send(who, request, body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    private ResultActions send(Person who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.cookie(who.session()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private <T> T asCompany(UUID company, Supplier<T> work) {
        return TenantContext.runAs(new TenantContext.Scope(null, company), () -> transaction.execute(tx -> work.get()));
    }

    private void assign(Person who, BuiltinRole role) {
        TenantContext.runAs(new TenantContext.Scope(adminA.id(), companyA, Set.of(Permission.ROLES_MANAGE), true), () -> {
            roleService.assign(companies.membershipIdOf(who.id()).orElseThrow(),
                    List.of(new RoleService.Assignment(role, null, ScopeType.COMPANY, List.of())));
            return null;
        });
    }

    private Person person(UUID company, boolean admin) throws Exception {
        var email = "l" + UUID.randomUUID() + "@example.test";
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

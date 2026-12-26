package ai.coyot.hr.leave.domain;

import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.leave.domain.LeaveCredits.Period;
import ai.coyot.hr.leave.domain.LeavePolicyPeople.Audience;
import ai.coyot.hr.leave.domain.LeaveRule.Credit;
import ai.coyot.hr.leave.domain.LeaveRule.OnlyFor;
import ai.coyot.hr.leave.domain.LeaveRule.Usable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Known answers for leave credits, new joiners, leave years, eligibility, carry forward and compensatory off. */
class LeaveRulesTest {

    static final Period YEAR_2026 = new Period(date("2026-01-01"), date("2026-12-31"));
    static final LocalDate LONG_AGO = date("2020-03-10");

    @Test
    void creditsOfAYearAddUpExactly() {
        var ten = credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, always(Credit.MONTHLY, "10"));
        assertThat(ten).hasSize(12);
        assertThat(sum(ten)).isEqualByComparingTo("10");
        assertThat(ten.getFirst()).isEqualTo(new LeaveCredits.Credit(date("2026-01-01"), new BigDecimal("1.0")));
        assertThat(ten.stream().map(LeaveCredits.Credit::days)).allMatch(d -> d.doubleValue() == 0.5 || d.doubleValue() == 1);
        for (var days : List.of("0.5", "7.5", "11", "12", "18", "21.5", "30")) {
            for (var credit : List.of(Credit.MONTHLY, Credit.QUARTERLY, Credit.YEARLY)) {
                assertThat(sum(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, always(credit, days))))
                        .as(days + " " + credit).isEqualByComparingTo(days);
            }
        }
    }

    @Test
    void creditsComeAtTheStartOfTheirPeriod() {
        assertThat(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, always(Credit.QUARTERLY, "18"))
                .stream().map(c -> c.date() + " " + c.days()))
                .containsExactly("2026-01-01 4.5", "2026-04-01 4.5", "2026-07-01 4.5", "2026-10-01 4.5");
        assertThat(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, always(Credit.YEARLY, "12")))
                .containsExactly(new LeaveCredits.Credit(date("2026-01-01"), new BigDecimal("12.0")));
        assertThat(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, always(Credit.PER_CASE, "182"))).isEmpty();
        assertThat(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, always(Credit.WORKED, null))).isEmpty();
    }

    /** The answers in the spec: 18 days a year, joined 10 April: 9 months; joined 20 April: 8 months. */
    @ParameterizedTest
    @CsvSource({
            "BY_15TH,    2026-04-10, 13.5", "BY_15TH,    2026-04-15, 13.5", "BY_15TH,    2026-04-16, 12",
            "BY_15TH,    2026-04-20, 12",   "FULL_MONTH, 2026-04-20, 13.5", "FULL_MONTH, 2026-04-30, 13.5",
            "EXACT_DAYS, 2026-04-01, 13.5", // the whole month
            "EXACT_DAYS, 2026-04-16, 13",   // 15 of 30 days: 12.75, up to 13
            "EXACT_DAYS, 2026-04-20, 12.5", // 11 of 30 days: 12.55
            "EXACT_DAYS, 2026-04-30, 12",   // 1 of 30 days: 12.05
            "BY_15TH,    2026-12-20, 0",    "FULL_MONTH, 2026-12-31, 1.5",
            "BY_15TH,    2027-01-01, 0",    // joins after the year
            "BY_15TH,    2025-12-31, 18"})  // joined before it
    void newJoinersGetTheirShare(JoinerRule rule, LocalDate joined, BigDecimal expected) {
        for (var credit : List.of(Credit.MONTHLY, Credit.QUARTERLY, Credit.YEARLY)) {
            assertThat(sum(credits(YEAR_2026, joined, rule, always(credit, "18")))).as(credit.name())
                    .isEqualByComparingTo(expected);
        }
    }

    @Test
    void aNewJoinersFirstCreditIsOnTheJoiningDate() {
        assertThat(credits(YEAR_2026, date("2026-04-10"), JoinerRule.BY_15TH, always(Credit.MONTHLY, "18")).getFirst())
                .isEqualTo(new LeaveCredits.Credit(date("2026-04-10"), new BigDecimal("1.5")));
        assertThat(credits(YEAR_2026, date("2026-04-20"), JoinerRule.BY_15TH, always(Credit.MONTHLY, "18")).getFirst())
                .isEqualTo(new LeaveCredits.Credit(date("2026-05-01"), new BigDecimal("1.5")));
        // Joined in a leap year on 29 February: 1 of 29 days, then ten months.
        var leap = new Period(date("2028-01-01"), date("2028-12-31"));
        assertThat(sum(credits(leap, date("2028-02-29"), JoinerRule.EXACT_DAYS, always(Credit.MONTHLY, "12"))))
                .isEqualByComparingTo("10");
        assertThat(sum(credits(leap, date("2028-02-29"), JoinerRule.FULL_MONTH, always(Credit.MONTHLY, "12"))))
                .isEqualByComparingTo("11");
    }

    @Test
    void aChangedRuleIsUsedFromTheNextCreditAndGivenDaysStay() {
        // 12 a year, 18 from 10 July: seven months at 1 and five at 1.5.
        Function<LocalDate, Optional<LeaveRule>> changed = day ->
                Optional.of(rule(Credit.MONTHLY, day.isBefore(date("2026-07-10")) ? "12" : "18"));
        assertThat(sum(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, changed))).isEqualByComparingTo("14.5");
        // Given for the whole year in January: a change in July counts from the next January.
        Function<LocalDate, Optional<LeaveRule>> yearly = day ->
                Optional.of(rule(Credit.YEARLY, day.isBefore(date("2026-07-01")) ? "12" : "18"));
        assertThat(sum(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, yearly))).isEqualByComparingTo("12");
        // Monthly until June, once a year from July: the rest of the year comes on 1 July, nothing is given twice.
        Function<LocalDate, Optional<LeaveRule>> switched = day ->
                Optional.of(rule(day.isBefore(date("2026-07-01")) ? Credit.MONTHLY : Credit.YEARLY, "12"));
        var all = credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, switched);
        assertThat(sum(all)).isEqualByComparingTo("12");
        assertThat(all.getLast()).isEqualTo(new LeaveCredits.Credit(date("2026-07-01"), new BigDecimal("6.0")));
        // No rule from September (left the company, or a policy without this leave): credits stop.
        Function<LocalDate, Optional<LeaveRule>> stops = day ->
                day.isBefore(date("2026-08-20")) ? Optional.of(rule(Credit.MONTHLY, "12")) : Optional.empty();
        assertThat(sum(credits(YEAR_2026, LONG_AGO, JoinerRule.BY_15TH, stops))).isEqualByComparingTo("8");
    }

    @Test
    void theLeaveYearFollowsTheFirstMonthAndItsChanges() {
        assertThat(LeaveYear.periodOf(List.of(), date("2026-12-24"))).isEqualTo(YEAR_2026);
        var april = List.of(year(LeaveYear.BEGINNING, 4));
        assertThat(LeaveYear.periodOf(april, date("2026-03-31"))).isEqualTo(new Period(date("2025-04-01"), date("2026-03-31")));
        assertThat(LeaveYear.periodOf(april, date("2026-04-01"))).isEqualTo(new Period(date("2026-04-01"), date("2027-03-31")));
        assertThat(LeaveYear.periodOf(april, date("2028-02-29"))).isEqualTo(new Period(date("2027-04-01"), date("2028-03-31")));
        // From January to April on 1 April 2027: a three-month leave year in between, worth a quarter of the days.
        var moved = List.of(year(date("2027-04-01"), 4));
        assertThat(LeaveYear.periodOf(moved, date("2026-06-01"))).isEqualTo(YEAR_2026);
        var between = LeaveYear.periodOf(moved, date("2027-02-10"));
        assertThat(between).isEqualTo(new Period(date("2027-01-01"), date("2027-03-31")));
        assertThat(LeaveYear.periodOf(moved, date("2027-04-01"))).isEqualTo(new Period(date("2027-04-01"), date("2028-03-31")));
        for (var credit : List.of(Credit.MONTHLY, Credit.QUARTERLY, Credit.YEARLY)) {
            assertThat(sum(credits(between, LONG_AGO, JoinerRule.BY_15TH, always(credit, "18")))).isEqualByComparingTo("4.5");
        }
        var fromApril = new Period(date("2026-04-01"), date("2027-03-31"));
        assertThat(sum(credits(fromApril, date("2027-01-10"), JoinerRule.BY_15TH, always(Credit.MONTHLY, "18"))))
                .isEqualByComparingTo("4.5");
    }

    @Test
    void theNewJoinerRuleOfTheJoiningDateIsUsed() {
        var id = UUID.randomUUID();
        var rows = List.of(new LeaveJoinerRule(id, date("2026-06-01"), JoinerRule.EXACT_DAYS));
        assertThat(LeaveJoinerRule.ruleOn(List.of(), date("2026-05-31"))).isEqualTo(JoinerRule.BY_15TH);
        assertThat(LeaveJoinerRule.ruleOn(rows, date("2026-05-31"))).isEqualTo(JoinerRule.BY_15TH);
        assertThat(LeaveJoinerRule.ruleOn(rows, date("2026-06-01"))).isEqualTo(JoinerRule.EXACT_DAYS);
    }

    @Test
    void whoMayUseItAndFromWhen() {
        var joined = date("2026-08-31");
        assertThat(usable(Usable.FIRST_DAY, null).usableFrom(joined, null)).isEqualTo(joined);
        assertThat(usable(Usable.AFTER_MONTHS, 6).usableFrom(joined, null)).isEqualTo(date("2027-02-28"));
        assertThat(usable(Usable.AFTER_CONFIRMATION, null).usableFrom(joined, date("2026-11-30"))).isEqualTo(date("2026-11-30"));
        assertThat(usable(Usable.AFTER_CONFIRMATION, null).usableFrom(joined, null)).isEqualTo(joined);
        var women = new LeaveRule(Credit.PER_CASE, new BigDecimal("182"), Usable.FIRST_DAY, null, OnlyFor.FEMALE, BigDecimal.ONE,
                null, false, 0, 0, true, null, BigDecimal.ZERO, BigDecimal.ZERO, null, false, null, false, null);
        assertThat(women.isFor("FEMALE")).isTrue();
        assertThat(women.isFor("MALE")).isFalse();
        assertThat(women.isFor(null)).isFalse();
        assertThat(rule(Credit.MONTHLY, "12").isFor(null)).isTrue();
    }

    @Test
    void aPersonMustBeInEveryListThatIsNotEmpty() {
        var kochi = UUID.randomUUID();
        var staff = UUID.randomUUID();
        var other = UUID.randomUUID();
        assertThat(Audience.EVERYONE.includes(null, null, null, null)).isTrue();
        var staffInKochi = new Audience(List.of(kochi), List.of(), List.of(staff), List.of());
        assertThat(staffInKochi.includes(kochi, other, staff, null)).isTrue();
        assertThat(staffInKochi.includes(kochi, other, other, null)).isFalse();
        assertThat(staffInKochi.includes(kochi, other, null, null)).isFalse();
        assertThat(staffInKochi.includes(other, other, staff, null)).isFalse();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            // left, carry, encash, limit, wish, carried, encashed, lapsed
            "36,   30, true,  -, 0,  30,   6,  0",
            "42,   30, true,  5, 0,  30,   5,  7",
            "42,   30, false, -, 0,  30,   0,  12",
            "30,   30, true,  -, 0,  30,   0,  0",
            "7.5,  30, true,  -, 0,  7.5,  0,  0",
            "4,    0,  false, -, 0,  0,    0,  4",
            "0,    30, true,  -, 0,  0,    0,  0",
            // a minus goes along, also when nothing may be carried
            "-2,   30, true,  -, 0,  -2,   0,  0",
            "-1.5, 0,  false, -, 5,  -1.5, 0,  0",
            // days the rule pays out anyway are part of the wish
            "36,   30, true,  -, 4,  30,   6,  0",
            "36,   30, true,  -, 10, 26,   10, 0",
            "42,   30, true,  5, 8,  30,   8,  4",
            "3,    30, true,  -, 10, 0,    3,  0"})
    void theYearEndSplitsWhatIsLeft(BigDecimal left, BigDecimal carry, boolean encash, BigDecimal limit, BigDecimal wish,
            BigDecimal carried, BigDecimal encashed, BigDecimal lapsed) {
        var end = yearEnd(carry, null, encash, limit).closeYear(left, date("2027-01-01"), wish);
        assertThat(end.carried()).isEqualByComparingTo(carried);
        assertThat(end.encashed()).isEqualByComparingTo(encashed);
        assertThat(end.lapsed()).isEqualByComparingTo(lapsed);
        assertThat(end.carriedUntil()).isNull();
    }

    @Test
    void carriedDaysCanExpire() {
        var rule = yearEnd(new BigDecimal("10"), 3, false, null);
        assertThat(rule.closeYear(new BigDecimal("4"), date("2027-01-01"), BigDecimal.ZERO).carriedUntil()).isEqualTo(date("2027-03-31"));
        assertThat(rule.closeYear(BigDecimal.ZERO, date("2027-01-01"), BigDecimal.ZERO).carriedUntil()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"479, 0.5", "480, 1", "900, 1", "240, 0.5", "239, 0", "0, 0"})
    void workOnADayOffEarnsByTheShiftsHours(int worked, BigDecimal earned) {
        assertThat(LeaveRule.earnedForWork(worked, 480, 240)).isEqualByComparingTo(earned);
    }

    @Test
    void aDayEarnedLastsItsDays() {
        var rule = new LeaveRule(Credit.WORKED, null, Usable.FIRST_DAY, null, null, BigDecimal.ONE, null, false, 0, 0, false,
                null, BigDecimal.ZERO, BigDecimal.ZERO, null, false, null, false, 60);
        assertThat(rule.compOffLastDay(date("2026-12-25"))).isEqualTo(date("2027-02-23"));
    }

    // ----- helpers -----

    private static LocalDate date(String text) {
        return LocalDate.parse(text);
    }

    private static LeaveYear year(LocalDate from, int month) {
        return new LeaveYear(UUID.randomUUID(), from, month);
    }

    private static List<LeaveCredits.Credit> credits(Period year, LocalDate joined, JoinerRule rule,
            Function<LocalDate, Optional<LeaveRule>> ruleOn) {
        return LeaveCredits.schedule(year, joined, rule, ruleOn);
    }

    private static BigDecimal sum(List<LeaveCredits.Credit> credits) {
        return credits.stream().map(LeaveCredits.Credit::days).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Function<LocalDate, Optional<LeaveRule>> always(Credit credit, String days) {
        return day -> Optional.of(rule(credit, days));
    }

    private static LeaveRule rule(Credit credit, String days) {
        return new LeaveRule(credit, days == null ? null : new BigDecimal(days), Usable.FIRST_DAY, null, null, BigDecimal.ONE,
                null, false, 0, 0, false, null, BigDecimal.ZERO, BigDecimal.ZERO, null, false, null, false, null);
    }

    private static LeaveRule usable(Usable usable, Integer months) {
        return new LeaveRule(Credit.MONTHLY, BigDecimal.TEN, usable, months, null, BigDecimal.ONE, null, false, 0, 0, false, null,
                BigDecimal.ZERO, BigDecimal.ZERO, null, false, null, false, null);
    }

    private static LeaveRule yearEnd(BigDecimal carry, Integer months, boolean encash, BigDecimal limit) {
        return new LeaveRule(Credit.MONTHLY, BigDecimal.TEN, Usable.FIRST_DAY, null, null, BigDecimal.ONE, null, false, 0, 0, false,
                null, BigDecimal.ZERO, carry, months, encash, limit, false, null);
    }
}

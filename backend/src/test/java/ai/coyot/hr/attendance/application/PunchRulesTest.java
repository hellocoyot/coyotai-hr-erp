package ai.coyot.hr.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.coyot.hr.organization.application.OrganizationLookup;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The punch rules with known answers: distance, the branch radius, the office network list and the business day. */
class PunchRulesTest {

    // ----- distance and the branch radius -----

    @Test
    void distancesBetweenPointsHaveKnownAnswers() {
        // One degree along a meridian is 111,195.08 m on a sphere of radius 6,371,008.8 m.
        assertThat(PunchGeometry.metres(0, 0, 1, 0)).isCloseTo(111_195.08, org.assertj.core.data.Offset.offset(0.01));
        assertThat(PunchGeometry.metres(0, 10, 0, 10.001)).isCloseTo(111.195, org.assertj.core.data.Offset.offset(0.01));
        assertThat(PunchGeometry.metres(9.9312, 76.2673, 9.9312, 76.2673)).isZero();
        // The same distance both ways, and across the date line and the poles.
        assertThat(PunchGeometry.metres(10, 20, 11, 22)).isEqualTo(PunchGeometry.metres(11, 22, 10, 20));
        assertThat(PunchGeometry.metres(0, 179.9995, 0, -179.9995)).isCloseTo(111.195, org.assertj.core.data.Offset.offset(0.01));
        assertThat(PunchGeometry.metres(90, 0, -90, 0)).isCloseTo(Math.PI * PunchGeometry.EARTH_RADIUS_M, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    void aPunchRightOnTheEdgeOfTheRadiusIsInside() {
        var edge = PunchGeometry.metres(9.9312, 76.2673, 9.9312 + 0.0008993, 76.2673);
        assertThat(PunchGeometry.inside(edge, edge)).isTrue();
        assertThat(PunchGeometry.inside(edge, edge - 0.001)).isFalse();
        assertThat(PunchGeometry.inside(99.9, 100)).isTrue();
        assertThat(PunchGeometry.inside(100, 100)).isTrue();
        assertThat(PunchGeometry.inside(100.1, 100)).isFalse();
    }

    private static OrganizationLookup.BranchPlace branch(boolean point) {
        return new OrganizationLookup.BranchPlace(UUID.randomUUID(), "Kochi", true, "Asia/Kolkata",
                point ? new BigDecimal("9.931200") : null, point ? new BigDecimal("76.267300") : null, 100);
    }

    @Test
    void theGpsCheckAcceptsInsideAndRefusesOutside() {
        var kochi = branch(true);
        // 99.9 m and 100.1 m north of the branch point.
        var inside = new PunchService.Place(9.9312 + 0.000898421, 76.2673, 12.0);
        var outside = new PunchService.Place(9.9312 + 0.000900220, 76.2673, 12.0);
        assertThat(PunchService.checkPlace(true, kochi, inside)).isEqualTo(100);
        assertThatThrownBy(() -> PunchService.checkPlace(true, kochi, outside))
                .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.outside-area"));
        // At the exact point, the distance is zero.
        assertThat(PunchService.checkPlace(true, kochi, new PunchService.Place(9.9312, 76.2673, null))).isZero();
    }

    @Test
    void theGpsCheckNeedsALocationWhenTheBranchAsksForOne() {
        var kochi = branch(true);
        assertThatThrownBy(() -> PunchService.checkPlace(true, kochi, null))
                .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.location-needed"));
        assertThatThrownBy(() -> PunchService.checkPlace(true, kochi, new PunchService.Place(null, null, null)))
                .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.location-needed"));
        assertThatThrownBy(() -> PunchService.checkPlace(true, branch(false), new PunchService.Place(9.9, 76.2, 5.0)))
                .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.branch-no-place"));
        assertThatThrownBy(() -> PunchService.checkPlace(true, kochi, new PunchService.Place(95.0, 76.2, 5.0)))
                .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.location-invalid"));
        assertThatThrownBy(() -> PunchService.checkPlace(false, kochi, new PunchService.Place(9.9, 190.0, 5.0)))
                .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.location-invalid"));
    }

    @Test
    void withoutTheRuleAPlaceThatWasSentIsStillMeasuredButNeverRefused() {
        var kochi = branch(true);
        assertThat(PunchService.checkPlace(false, kochi, null)).isNull();
        assertThat(PunchService.checkPlace(false, branch(false), new PunchService.Place(9.9, 76.2, 5.0))).isNull();
        // About 111 km away: kept as a distance, not refused.
        assertThat(PunchService.checkPlace(false, kochi, new PunchService.Place(10.9312, 76.2673, 5.0))).isBetween(111_000, 111_400);
    }

    // ----- the office network list -----

    @Test
    void anEmptyNetworkListAllowsEveryAddress() {
        assertThat(PunchNetworks.allows("", "203.0.113.9")).isTrue();
        assertThat(PunchNetworks.allows("  \n ", "2001:db8::1")).isTrue();
        assertThat(PunchNetworks.allows(null, null)).isTrue();
    }

    @Test
    void theNetworkListMatchesSingleAddressesAndRanges() {
        var list = "203.0.113.7\n198.51.100.0/24, 2001:db8:abcd::/48";
        assertThat(PunchNetworks.allows(list, "203.0.113.7")).isTrue();
        assertThat(PunchNetworks.allows(list, "203.0.113.8")).isFalse();
        assertThat(PunchNetworks.allows(list, "198.51.100.0")).isTrue();
        assertThat(PunchNetworks.allows(list, "198.51.100.255")).isTrue();
        assertThat(PunchNetworks.allows(list, "198.51.101.1")).isFalse();
        assertThat(PunchNetworks.allows(list, "2001:db8:abcd:1::5")).isTrue();
        assertThat(PunchNetworks.allows(list, "2001:db8:abce::1")).isFalse();
        // A range that does not end on a whole byte: /20 covers 16 addresses blocks of 4096.
        assertThat(PunchNetworks.allows("10.0.16.0/20", "10.0.31.255")).isTrue();
        assertThat(PunchNetworks.allows("10.0.16.0/20", "10.0.32.0")).isFalse();
        assertThat(PunchNetworks.allows("0.0.0.0/0", "8.8.8.8")).isTrue();
        // An IPv6 address never matches an IPv4 entry, and an address nobody can read matches nothing.
        assertThat(PunchNetworks.allows("203.0.113.7", "2001:db8::1")).isFalse();
        assertThat(PunchNetworks.allows("203.0.113.7", "not an address")).isFalse();
        assertThat(PunchNetworks.allows("203.0.113.7", null)).isFalse();
    }

    @Test
    void theNetworkListRefusesWhatIsNotAnAddress() {
        for (var bad : new String[] {"office.example.com", "300.1.1.1", "10.0.0", "10.0.0.0/33", "10.0.0.0/x", "2001:db8::/129",
                "10.0.0.1/-1", "1.2.3.4.5", "::g"}) {
            assertThatThrownBy(() -> PunchNetworks.normalise(bad)).as(bad)
                    .isInstanceOfSatisfying(AttendanceException.class, e -> assertThat(e.code()).isEqualTo("punch.network-invalid"));
        }
        assertThat(PunchNetworks.normalise(" 203.0.113.7 ,\n198.51.100.0/24;  ")).isEqualTo("203.0.113.7\n198.51.100.0/24");
        assertThat(PunchNetworks.normalise(null)).isEmpty();
    }

    // ----- the business day -----

    private static WorkCalendar.ShiftRules shift(String start, String end, boolean crosses) {
        return new WorkCalendar.ShiftRules(UUID.randomUUID(), "S", false, LocalTime.parse(start), LocalTime.parse(end),
                crosses, 30, 450, 225, 10, 10);
    }

    private static LocalDateTime at(String dateTime) {
        return LocalDateTime.parse(dateTime);
    }

    @Test
    void anOrdinaryPunchCountsForTheDayItHappenedOn() {
        var day = shift("09:00", "18:00", false);
        assertThat(PunchDays.businessDate(at("2026-12-02T08:55:00"), day, day)).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(PunchDays.businessDate(at("2026-12-02T00:10:00"), null, null)).isEqualTo(LocalDate.of(2026, 12, 2));
        // A flexible shift never crosses midnight, so it never pulls a punch back.
        var flexible = new WorkCalendar.ShiftRules(UUID.randomUUID(), "F", true, LocalTime.of(7, 0), LocalTime.of(19, 0),
                false, 60, 480, 240, 0, 0);
        assertThat(PunchDays.businessDate(at("2026-12-02T01:30:00"), flexible, null)).isEqualTo(LocalDate.of(2026, 12, 2));
    }

    @Test
    void aNightShiftPunchAfterMidnightCountsForTheDayTheShiftStarted() {
        var night = shift("22:00", "06:00", true);
        var first = LocalDate.of(2026, 12, 1);
        var second = LocalDate.of(2026, 12, 2);
        assertThat(PunchDays.businessDate(at("2026-12-02T01:30:00"), night, null)).isEqualTo(first);
        assertThat(PunchDays.businessDate(at("2026-12-02T00:00:00"), night, null)).isEqualTo(first);
        assertThat(PunchDays.businessDate(at("2026-12-02T06:00:00"), night, null)).isEqualTo(first);
        // Four hours after the end is still the night shift's day; one second later is the new day.
        assertThat(PunchDays.businessDate(at("2026-12-02T10:00:00"), night, null)).isEqualTo(first);
        assertThat(PunchDays.businessDate(at("2026-12-02T10:00:01"), night, null)).isEqualTo(second);
        // The evening punch-in of the same person on the second is the second's own.
        assertThat(PunchDays.businessDate(at("2026-12-02T21:50:00"), night, night)).isEqualTo(second);
    }

    @Test
    void whenTheDaysOwnShiftStartsSoonTheLineIsHalfWayBetween() {
        var night = shift("22:00", "06:00", true);
        var morning = shift("08:00", "16:00", false);
        // The night shift ends at 06:00 and the day shift starts at 08:00: the line is 07:00.
        assertThat(PunchDays.businessDate(at("2026-12-02T06:59:00"), night, morning)).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(PunchDays.businessDate(at("2026-12-02T07:01:00"), night, morning)).isEqualTo(LocalDate.of(2026, 12, 2));
        // A day shift that starts before the night shift ends: the line is the end of the night shift.
        var early = shift("05:00", "13:00", false);
        assertThat(PunchDays.businessDate(at("2026-12-02T05:59:00"), night, early)).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(PunchDays.businessDate(at("2026-12-02T06:01:00"), night, early)).isEqualTo(LocalDate.of(2026, 12, 2));
        // A day shift that starts after the four hours: the four hours rule decides.
        var late = shift("14:00", "22:00", false);
        assertThat(PunchDays.businessDate(at("2026-12-02T09:59:00"), night, late)).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(PunchDays.businessDate(at("2026-12-02T10:01:00"), night, late)).isEqualTo(LocalDate.of(2026, 12, 2));
    }

    @Test
    void aLeapDayNightShiftRollsOverTheMonthEnd() {
        var night = shift("22:00", "06:00", true);
        assertThat(PunchDays.businessDate(at("2028-03-01T02:00:00"), night, null)).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(PunchDays.businessDate(at("2028-02-29T02:00:00"), night, null)).isEqualTo(LocalDate.of(2028, 2, 28));
        assertThat(PunchDays.businessDate(at("2027-03-01T02:00:00"), night, null)).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test
    void onlyAFixedShiftPastMidnightIsANightShift() {
        var night = shift("22:00", "06:00", true);
        assertThat(PunchDays.nightShift(day(WorkCalendar.Kind.WORKING, night))).isEqualTo(night);
        assertThat(PunchDays.nightShift(day(WorkCalendar.Kind.HOLIDAY, night))).isEqualTo(night);
        assertThat(PunchDays.nightShift(day(WorkCalendar.Kind.WEEKLY_OFF, night))).isEqualTo(night);
        assertThat(PunchDays.nightShift(day(WorkCalendar.Kind.WORKING, shift("09:00", "18:00", false)))).isNull();
        assertThat(PunchDays.nightShift(day(WorkCalendar.Kind.WORKING, null))).isNull();
    }

    @Test
    void aTypedTimeIsTheNextMorningUpToTheNightsLastMomentButNeverAtTheShiftsStart() {
        var date = LocalDate.of(2026, 12, 1);
        var night = shift("22:00", "06:00", true);
        assertThat(PunchDays.nextMorningUntil(date, night, null)).isEqualTo(LocalTime.of(10, 0));
        assertThat(PunchDays.nextMorningUntil(date, night, night)).isEqualTo(LocalTime.of(10, 0));
        // The next day's shift starts at 08:00: half way is 07:00.
        assertThat(PunchDays.nextMorningUntil(date, night, shift("08:00", "16:00", false))).isEqualTo(LocalTime.of(7, 0));
        // 16:00 to 14:00: four hours after the end would swallow the 16:00 start.
        assertThat(PunchDays.nextMorningUntil(date, shift("16:00", "14:00", true), null)).isEqualTo(LocalTime.of(15, 59));
        assertThat(PunchDays.nextMorningUntil(date, shift("23:30", "23:00", true), null)).isEqualTo(LocalTime.of(23, 29));
    }

    @Test
    void aPunchInIsForTheNightFromFourHoursBeforeItStarts() {
        var night = shift("22:00", "06:00", true);
        var date = LocalDate.of(2026, 12, 1);
        assertThat(PunchDays.cameInForTheNight(date, night, at("2026-12-01T17:59:00"))).isFalse();
        assertThat(PunchDays.cameInForTheNight(date, night, at("2026-12-01T18:00:00"))).isTrue();
        assertThat(PunchDays.cameInForTheNight(date, night, at("2026-12-01T23:30:00"))).isTrue();
    }

    private static WorkCalendar.WorkDay day(WorkCalendar.Kind kind, WorkCalendar.ShiftRules shift) {
        return new WorkCalendar.WorkDay(LocalDate.of(2026, 12, 1), kind, false, null, null, UUID.randomUUID(),
                shift == null ? WorkCalendar.ShiftSource.NONE : WorkCalendar.ShiftSource.OWN, shift);
    }

    @Test
    void aPhoneIsToldFromAComputerByTheBrowsersLabel() {
        assertThat(new PunchService.Device("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile/15E148", "1.1.1.1").computer()).isFalse();
        assertThat(new PunchService.Device("Mozilla/5.0 (Linux; Android 14; Pixel 8) Mobile Safari/537.36", "1.1.1.1").computer()).isFalse();
        assertThat(new PunchService.Device("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Chrome/120", "1.1.1.1").computer()).isTrue();
        assertThat(new PunchService.Device(null, "1.1.1.1").computer()).isTrue();
    }
}

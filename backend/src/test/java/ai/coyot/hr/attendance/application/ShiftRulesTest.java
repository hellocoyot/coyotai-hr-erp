package ai.coyot.hr.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.coyot.hr.attendance.domain.Shift;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/** The rules a shift must keep, with no database. */
class ShiftRulesTest {

    private static ShiftService.Details fixed(String start, String end, int breakMinutes, int full, int half) {
        return new ShiftService.Details("S", "S", false, LocalTime.parse(start), LocalTime.parse(end), breakMinutes, full,
                half, 10, 10);
    }

    private static ShiftService.Details flexible(String start, String end, int breakMinutes, int full, int half) {
        return new ShiftService.Details("F", "F", true, LocalTime.parse(start), LocalTime.parse(end), breakMinutes, full,
                half, 0, 0);
    }

    private static void refused(ShiftService.Details details, String code) {
        assertThatThrownBy(() -> ShiftService.validate(details)).isInstanceOf(AttendanceException.class)
                .extracting(e -> ((AttendanceException) e).code()).isEqualTo(code);
    }

    @Test
    void anOrdinaryDayShiftAndANightShiftAreAccepted() {
        assertThatCode(() -> ShiftService.validate(fixed("09:00", "18:00", 60, 480, 240))).doesNotThrowAnyException();
        assertThatCode(() -> ShiftService.validate(fixed("22:00", "06:00", 30, 450, 225))).doesNotThrowAnyException();
    }

    @Test
    void theHalfDayMustBeShorterThanTheFullDayAndNotTiny() {
        refused(fixed("09:00", "18:00", 60, 480, 480), "shift.hours");
        refused(fixed("09:00", "18:00", 60, 480, 500), "shift.hours");
        refused(fixed("09:00", "18:00", 60, 480, 14), "shift.hours");
        refused(fixed("09:00", "18:00", 60, 1500, 240), "shift.hours");
    }

    @Test
    void aFixedShiftNeedsDifferentTimesAndABreakShorterThanTheShift() {
        refused(fixed("09:00", "09:00", 0, 480, 240), "shift.times");
        refused(fixed("09:00", "10:00", 60, 40, 20), "shift.break-long");
        assertThatCode(() -> ShiftService.validate(fixed("09:00", "10:00", 59, 40, 20))).doesNotThrowAnyException();
        refused(fixed("09:00", "18:00", 241, 480, 240), "shift.minutes");
    }

    @Test
    void aFlexibleWindowMustHoldTheFullDayAndTheBreakAndStayInsideOneDay() {
        assertThatCode(() -> ShiftService.validate(flexible("07:00", "19:00", 60, 480, 240))).doesNotThrowAnyException();
        assertThatCode(() -> ShiftService.validate(flexible("09:00", "18:00", 60, 480, 240))).doesNotThrowAnyException();   // exactly 9 hours
        refused(flexible("09:00", "17:59", 60, 480, 240), "shift.window-short");
        refused(flexible("20:00", "06:00", 0, 480, 240), "shift.flexible-window");
    }

    @Test
    void aShiftKnowsWhenItCrossesMidnightAndHowLongItRuns() {
        var night = new Shift();
        night.setStartTime(LocalTime.of(22, 0));
        night.setEndTime(LocalTime.of(6, 0));
        assertThat(night.crossesMidnight()).isTrue();
        assertThat(night.spanMinutes()).isEqualTo(8 * 60);
        var day = new Shift();
        day.setStartTime(LocalTime.of(9, 0));
        day.setEndTime(LocalTime.of(18, 0));
        assertThat(day.crossesMidnight()).isFalse();
        assertThat(day.spanMinutes()).isEqualTo(9 * 60);
        var flexible = new Shift();
        flexible.setFlexible(true);
        flexible.setStartTime(LocalTime.of(7, 0));
        flexible.setEndTime(LocalTime.of(19, 0));
        assertThat(flexible.crossesMidnight()).isFalse();
    }
}

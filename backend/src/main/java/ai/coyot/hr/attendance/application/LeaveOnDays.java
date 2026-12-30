package ai.coyot.hr.attendance.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What attendance needs to know about leave. The leave module provides it, so attendance does not depend on leave. */
public interface LeaveOnDays {

    /** Approved leave on one day; a day may have two halves of different kinds. {@code paid} + {@code unpaid}: at most 1. */
    record DayLeave(boolean firstHalf, boolean secondHalf, BigDecimal paid, BigDecimal unpaid) {

        boolean wholeDay() {
            return firstHalf && secondHalf;
        }
    }

    /** A day somebody still has to decide about. */
    record Waiting(UUID employeeId, LocalDate date) {
    }

    /** The approved leave of a person that takes days, by date. */
    Map<LocalDate, DayLeave> approved(UUID employeeId, LocalDate from, LocalDate to);

    /** Days of leave that were asked for and are not decided yet. */
    List<Waiting> undecided(LocalDate from, LocalDate to);

    /** Leave requests, and wishes to cancel leave, that are not decided yet. */
    List<Waiting> waiting(LocalDate from, LocalDate to);

    /** Whether the person's leave policy gives comp off for work on this day. */
    default boolean givesCompOff(UUID employeeId, LocalDate day) {
        return false;
    }
}

package ai.coyot.hr.leave.domain;

import java.time.LocalDate;

/** How the month in which a person joins earns leave. Each legal company chooses one. */
public enum JoinerRule {
    /** Joined on or before the 15th: the whole month. Later: nothing for that month. */
    BY_15TH,
    /** Always the whole month. */
    FULL_MONTH,
    /** The share of the month from the joining date to its end, both days counted. */
    EXACT_DAYS;

    /** How many of the {@code joined} month's days count for leave. The whole month is its length. */
    int daysOfMonth(LocalDate joined) {
        var length = joined.lengthOfMonth();
        return switch (this) {
            case BY_15TH -> joined.getDayOfMonth() <= 15 ? length : 0;
            case FULL_MONTH -> length;
            case EXACT_DAYS -> length - joined.getDayOfMonth() + 1;
        };
    }
}

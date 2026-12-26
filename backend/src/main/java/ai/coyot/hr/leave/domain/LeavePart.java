package ai.coyot.hr.leave.domain;

/** How much of a day a leave covers: all of it, or the half before or after the middle of the shift. */
public enum LeavePart {
    FULL, FIRST, SECOND;

    /** Whether two leaves on the same day would be at the same time. */
    public boolean overlaps(LeavePart other) {
        return this == FULL || other == FULL || this == other;
    }
}

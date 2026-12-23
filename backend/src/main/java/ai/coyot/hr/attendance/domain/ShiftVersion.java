package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/** The hours of a shift from {@code validFrom} on. The latest version up to a day is the one that day uses. */
@Audited("Shift hours")
@Entity
@Table(name = "shift_versions")
public class ShiftVersion extends TimeRecord {

    /** The date used for the "before the first dated change" version. */
    public static final LocalDate BEGINNING = LocalDate.of(1900, 1, 1);

    private UUID shiftId;
    private LocalDate validFrom;
    private boolean flexible;
    private LocalTime startTime;
    private LocalTime endTime;
    private int breakMinutes;
    private int fullDayMinutes;
    private int halfDayMinutes;
    private int lateGraceMinutes;
    private int earlyGraceMinutes;

    protected ShiftVersion() {
    }

    public ShiftVersion(UUID shiftId, LocalDate validFrom) {
        this.shiftId = shiftId;
        this.validFrom = validFrom;
    }

    /** Takes the hours of the shift as it is now. */
    public void copyHours(Shift s) {
        flexible = s.isFlexible();
        startTime = s.getStartTime();
        endTime = s.getEndTime();
        breakMinutes = s.getBreakMinutes();
        fullDayMinutes = s.getFullDayMinutes();
        halfDayMinutes = s.getHalfDayMinutes();
        lateGraceMinutes = s.getLateGraceMinutes();
        earlyGraceMinutes = s.getEarlyGraceMinutes();
    }

    public boolean crossesMidnight() {
        return !flexible && endTime.isBefore(startTime);
    }

    public UUID getShiftId() { return shiftId; }
    public LocalDate getValidFrom() { return validFrom; }
    public boolean isFlexible() { return flexible; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public int getBreakMinutes() { return breakMinutes; }
    public int getFullDayMinutes() { return fullDayMinutes; }
    public int getHalfDayMinutes() { return halfDayMinutes; }
    public int getLateGraceMinutes() { return lateGraceMinutes; }
    public int getEarlyGraceMinutes() { return earlyGraceMinutes; }
}

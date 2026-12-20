package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalTime;

/**
 * A working pattern. Times are the branch's local clock times. An end earlier than the start crosses midnight and the
 * shift belongs to the day it starts. A flexible shift has no fixed start: the times are the earliest start and the
 * latest end, and the full-day hours are worked inside that window. Switched off, never deleted.
 */
@Audited("Shift")
@Entity
@Table(name = "shifts")
public class Shift extends TimeRecord {

    private String name;
    private String code;
    private boolean flexible;
    private LocalTime startTime;
    private LocalTime endTime;
    private int breakMinutes;
    private int fullDayMinutes;
    private int halfDayMinutes;
    private int lateGraceMinutes;
    private int earlyGraceMinutes;
    private boolean active = true;

    /** True when the end is earlier than the start, so the shift runs past midnight. */
    public boolean crossesMidnight() {
        return !flexible && endTime.isBefore(startTime);
    }

    /** Minutes between start and end on the clock (past midnight when it crosses). */
    public int spanMinutes() {
        var minutes = (int) Duration.between(startTime, endTime).toMinutes();
        return minutes <= 0 ? minutes + 24 * 60 : minutes;
    }

    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public String getCode() { return code; }
    public void setCode(String value) { code = value; }
    public boolean isFlexible() { return flexible; }
    public void setFlexible(boolean value) { flexible = value; }
    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime value) { startTime = value; }
    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime value) { endTime = value; }
    public int getBreakMinutes() { return breakMinutes; }
    public void setBreakMinutes(int value) { breakMinutes = value; }
    public int getFullDayMinutes() { return fullDayMinutes; }
    public void setFullDayMinutes(int value) { fullDayMinutes = value; }
    public int getHalfDayMinutes() { return halfDayMinutes; }
    public void setHalfDayMinutes(int value) { halfDayMinutes = value; }
    public int getLateGraceMinutes() { return lateGraceMinutes; }
    public void setLateGraceMinutes(int value) { lateGraceMinutes = value; }
    public int getEarlyGraceMinutes() { return earlyGraceMinutes; }
    public void setEarlyGraceMinutes(int value) { earlyGraceMinutes = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

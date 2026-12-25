package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** One extra shift of one person, on the date it starts, and what the calculation of that day found. */
@Audited("Extra shift")
@Entity
@Table(name = "extra_shifts")
public class ExtraShift extends TimeRecord {

    public enum State { PLANNED, IN_PROGRESS, WORKED, NOT_WORKED, MISSING_PUNCH }

    /** How the company counts it: its hours as overtime, or as a shift of its own. */
    public enum CountsAs { OVERTIME, SECOND_SHIFT }

    /** How much of the shift was worked. NONE: less than its half day, or nothing yet. */
    public enum Part { NONE, HALF, FULL }

    private UUID employeeId;
    private LocalDate workDate;
    private UUID shiftId;
    private String note;
    private boolean removed;
    @Enumerated(EnumType.STRING)
    private State state = State.PLANNED;
    @Enumerated(EnumType.STRING)
    private CountsAs countsAs = CountsAs.OVERTIME;
    @Enumerated(EnumType.STRING)
    private Part part = Part.NONE;
    /** The real hours, whatever is decided or limited. */
    private int workedMinutes;
    /** What counts as overtime once approved; 0 when it counts as a second shift. */
    private int overtimeMinutes;
    private int overLimitMinutes;
    @Enumerated(EnumType.STRING)
    private AttendanceDay.OvertimeStatus approvalStatus = AttendanceDay.OvertimeStatus.NONE;
    private UUID approvalRequestId;

    protected ExtraShift() {
    }

    public ExtraShift(UUID employeeId, LocalDate workDate, UUID shiftId, String note) {
        this.employeeId = employeeId;
        this.workDate = workDate;
        this.shiftId = shiftId;
        this.note = note;
    }

    public void remove() { removed = true; }

    /** Takes what the calculation found. */
    public void found(State state, CountsAs countsAs, Part part, int worked, int overtime, int overLimit) {
        this.state = state;
        this.countsAs = countsAs;
        this.part = part;
        this.workedMinutes = worked;
        this.overtimeMinutes = overtime;
        this.overLimitMinutes = overLimit;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getWorkDate() { return workDate; }
    public UUID getShiftId() { return shiftId; }
    public String getNote() { return note; }
    public boolean isRemoved() { return removed; }
    public State getState() { return state; }
    public CountsAs getCountsAs() { return countsAs; }
    public Part getPart() { return part; }
    public int getWorkedMinutes() { return workedMinutes; }
    public int getOvertimeMinutes() { return overtimeMinutes; }
    public int getOverLimitMinutes() { return overLimitMinutes; }
    public AttendanceDay.OvertimeStatus getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(AttendanceDay.OvertimeStatus v) { approvalStatus = v; }
    public UUID getApprovalRequestId() { return approvalRequestId; }
    public void setApprovalRequestId(UUID v) { approvalRequestId = v; }
}

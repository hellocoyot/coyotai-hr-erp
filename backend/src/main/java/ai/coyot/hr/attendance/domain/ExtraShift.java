package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Extra work one person was asked to do (docs/specs/2.6c-planned-extra-work.md): overtime, an extra shift, or work on a
 * weekly off or holiday. It holds the plan, the person's answer, and what the calculation of that day found. The table
 * was made for extra shifts and kept its name.
 */
@Audited("Extra work")
@Entity
@Table(name = "extra_shifts")
public class ExtraShift extends TimeRecord {

    public enum Kind { EXTRA_SHIFT, OVERTIME, DAY_OFF }

    /** What the person said. Only accepted work takes part in the calculation. */
    public enum Answer { WAITING, ACCEPTED, DECLINED, NO_ANSWER }

    /** What work on a day off gives. EMPLOYEE_CHOOSES becomes COMP_OFF or EXTRA_PAY when they accept. */
    public enum Benefit { COMP_OFF, EXTRA_PAY, BOTH, EMPLOYEE_CHOOSES;

        public boolean compOff() {
            return this == COMP_OFF || this == BOTH;
        }

        public boolean extraPay() {
            return this == EXTRA_PAY || this == BOTH;
        }
    }

    /** DAY_CHANGED: the plan no longer fits the day, for example a day off that became a working day, or leave. */
    public enum State { PLANNED, IN_PROGRESS, WORKED, NOT_WORKED, MISSING_PUNCH, DAY_CHANGED }

    /** How the company counts an extra shift: its hours as overtime, or as a shift of its own. */
    public enum CountsAs { OVERTIME, SECOND_SHIFT }

    /** How much of a shift was worked. NONE: less than its half day, or nothing yet. */
    public enum Part { NONE, HALF, FULL }

    private UUID employeeId;
    /** The working day it counts for: overtime after a night belongs to the day the night began. */
    private LocalDate workDate;
    @Enumerated(EnumType.STRING)
    private Kind kind = Kind.EXTRA_SHIFT;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private UUID shiftId;
    private String note;
    private UUID askedBy;
    @Enumerated(EnumType.STRING)
    private Answer answer = Answer.WAITING;
    private Instant answeredAt;
    private UUID answeredBy;
    private String answerNote;
    @Enumerated(EnumType.STRING)
    private Benefit benefit;
    /** Cancelled before it began. */
    private boolean removed;
    @Enumerated(EnumType.STRING)
    private State state = State.PLANNED;
    @Enumerated(EnumType.STRING)
    private CountsAs countsAs = CountsAs.OVERTIME;
    @Enumerated(EnumType.STRING)
    private Part part = Part.NONE;
    /** The real hours, whatever is decided or limited. */
    private int workedMinutes;
    /** The hours inside the planned time. */
    private int countedMinutes;
    /** What counts as overtime once confirmed; 0 for a second shift and for work on a day off. */
    private int overtimeMinutes;
    private int overLimitMinutes;
    @Enumerated(EnumType.STRING)
    private AttendanceDay.OvertimeStatus approvalStatus = AttendanceDay.OvertimeStatus.NONE;
    private UUID approvalRequestId;

    protected ExtraShift() {
    }

    public ExtraShift(UUID employeeId, Kind kind) {
        this.employeeId = employeeId;
        this.kind = kind;
    }

    public void plan(LocalDate workDate, LocalDateTime startsAt, LocalDateTime endsAt, UUID shiftId, String note, Benefit benefit,
            UUID askedBy) {
        this.workDate = workDate;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.shiftId = shiftId;
        this.note = note;
        this.benefit = benefit;
        this.askedBy = askedBy;
    }

    public void answered(Answer answer, UUID by, Instant at, String note) {
        this.answer = answer;
        this.answeredBy = by;
        this.answeredAt = at;
        this.answerNote = note;
    }

    public void remove() { removed = true; }

    /** Takes what the calculation found. */
    public void found(State state, CountsAs countsAs, Part part, int worked, int counted, int overtime, int overLimit) {
        this.state = state;
        this.countsAs = countsAs;
        this.part = part;
        this.workedMinutes = worked;
        this.countedMinutes = counted;
        this.overtimeMinutes = overtime;
        this.overLimitMinutes = overLimit;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getWorkDate() { return workDate; }
    public Kind getKind() { return kind; }
    public LocalDateTime getStartsAt() { return startsAt; }
    public LocalDateTime getEndsAt() { return endsAt; }
    public UUID getShiftId() { return shiftId; }
    public String getNote() { return note; }
    public UUID getAskedBy() { return askedBy; }
    public Answer getAnswer() { return answer; }
    public Instant getAnsweredAt() { return answeredAt; }
    public String getAnswerNote() { return answerNote; }
    public Benefit getBenefit() { return benefit; }
    public void setBenefit(Benefit v) { benefit = v; }
    public boolean isRemoved() { return removed; }
    public State getState() { return state; }
    public CountsAs getCountsAs() { return countsAs; }
    public Part getPart() { return part; }
    public int getWorkedMinutes() { return workedMinutes; }
    public int getCountedMinutes() { return countedMinutes; }
    public int getOvertimeMinutes() { return overtimeMinutes; }
    public int getOverLimitMinutes() { return overLimitMinutes; }
    public AttendanceDay.OvertimeStatus getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(AttendanceDay.OvertimeStatus v) { approvalStatus = v; }
    public UUID getApprovalRequestId() { return approvalRequestId; }
    public void setApprovalRequestId(UUID v) { approvalRequestId = v; }
}

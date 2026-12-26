package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** An optional holiday that a person takes. Undone: not active. */
@Audited("Optional holiday")
@Entity
@Table(name = "optional_holiday_picks")
public class OptionalHolidayPick extends TimeRecord {

    private UUID employeeId;
    private LocalDate holidayDate;
    private boolean active;
    private boolean byHr;

    protected OptionalHolidayPick() {
    }

    public OptionalHolidayPick(UUID employeeId, LocalDate holidayDate) {
        this.employeeId = employeeId;
        this.holidayDate = holidayDate;
    }

    public UUID getEmployeeId() { return employeeId; }
    public LocalDate getHolidayDate() { return holidayDate; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { active = v; }
    public boolean isByHr() { return byHr; }
    public void setByHr(boolean v) { byHr = v; }
}

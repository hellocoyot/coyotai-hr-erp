package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** One holiday in a calendar. Public (everyone is off) or optional (each person may pick a few). Taken out, never deleted. */
@Audited("Holiday")
@Entity
@Table(name = "holidays")
public class Holiday extends TimeRecord {

    private UUID calendarId;
    private LocalDate holidayDate;
    private String name;
    private boolean optional;
    private boolean active = true;

    protected Holiday() {
    }

    public Holiday(UUID calendarId, LocalDate holidayDate) {
        this.calendarId = calendarId;
        this.holidayDate = holidayDate;
    }

    public UUID getCalendarId() { return calendarId; }
    public LocalDate getHolidayDate() { return holidayDate; }
    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public boolean isOptional() { return optional; }
    public void setOptional(boolean value) { optional = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

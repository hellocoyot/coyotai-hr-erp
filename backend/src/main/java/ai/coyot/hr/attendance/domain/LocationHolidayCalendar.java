package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** The calendar a branch follows in a year, from a date on. No calendar: none from that date. */
@Audited("Branch holiday calendar")
@Entity
@Table(name = "location_holiday_calendars")
public class LocationHolidayCalendar extends TimeRecord {

    private UUID locationId;
    private UUID calendarId;
    private short year;
    private java.time.LocalDate validFrom;

    protected LocationHolidayCalendar() {
    }

    public LocationHolidayCalendar(UUID locationId, int year, java.time.LocalDate validFrom) {
        this.locationId = locationId;
        this.year = (short) year;
        this.validFrom = validFrom;
    }

    public UUID getLocationId() { return locationId; }
    public UUID getCalendarId() { return calendarId; }
    public void setCalendarId(UUID value) { calendarId = value; }
    public int getYear() { return year; }
    public java.time.LocalDate getValidFrom() { return validFrom; }
}

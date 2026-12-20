package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** The calendar a branch follows in a year. */
@Audited("Branch holiday calendar")
@Entity
@Table(name = "location_holiday_calendars")
public class LocationHolidayCalendar extends TimeRecord {

    private UUID locationId;
    private UUID calendarId;
    private short year;

    protected LocationHolidayCalendar() {
    }

    public LocationHolidayCalendar(UUID locationId, int year) {
        this.locationId = locationId;
        this.year = (short) year;
    }

    public UUID getLocationId() { return locationId; }
    public UUID getCalendarId() { return calendarId; }
    public void setCalendarId(UUID value) { calendarId = value; }
    public int getYear() { return year; }
}

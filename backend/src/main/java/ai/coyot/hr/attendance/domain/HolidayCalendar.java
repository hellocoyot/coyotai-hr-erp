package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A named list of holidays for one year. Switched off, never deleted. */
@Audited("Holiday calendar")
@Entity
@Table(name = "holiday_calendars")
public class HolidayCalendar extends TimeRecord {

    private String name;
    private short year;
    private String country;
    private int optionalLimit;
    private boolean sample;
    private boolean active = true;

    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public int getYear() { return year; }
    public void setYear(int value) { year = (short) value; }
    public String getCountry() { return country; }
    public void setCountry(String value) { country = value; }
    public int getOptionalLimit() { return optionalLimit; }
    public void setOptionalLimit(int value) { optionalLimit = value; }
    public boolean isSample() { return sample; }
    public void setSample(boolean value) { sample = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

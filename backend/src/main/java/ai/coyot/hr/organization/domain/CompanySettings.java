package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A company's profile and its everyday settings. */
@Audited("Company settings")
@Entity
@Table(name = "company_settings")
public class CompanySettings {

    public enum DateFormat { DAY_MONTH_YEAR, MONTH_DAY_YEAR, YEAR_MONTH_DAY, DAY_MONTH_NAME_YEAR }

    public enum TimeFormat { H12, H24 }

    public enum WeekStart { MONDAY, SUNDAY, SATURDAY }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private String displayName;
    private String contactEmail;
    private String phone;
    private String website;
    @Enumerated(EnumType.STRING)
    private DateFormat dateFormat = DateFormat.DAY_MONTH_YEAR;
    @Enumerated(EnumType.STRING)
    private TimeFormat timeFormat = TimeFormat.H12;
    private String language = "en";
    @Enumerated(EnumType.STRING)
    private WeekStart weekStartsOn = WeekStart.MONDAY;
    private String employeeIdPrefix = "EMP";
    private int employeeIdDigits = 4;
    private int nextEmployeeNumber = 1;
    private boolean settingsSaved;
    private boolean checklistHidden;
    private UUID logoFileId;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    public void touch(UUID by, Instant now) {
        if (createdAt == null) {
            createdAt = now;
            createdBy = by;
        }
        updatedAt = now;
        updatedBy = by;
    }

    /** What an employee number looks like, for example EMP-0042. */
    public static String employeeId(String prefix, int digits, int number) {
        var padded = String.format("%0" + digits + "d", number);
        return prefix.isEmpty() ? padded : prefix + "-" + padded;
    }

    public UUID getId() { return id; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String value) { displayName = value; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String value) { contactEmail = value; }
    public String getPhone() { return phone; }
    public void setPhone(String value) { phone = value; }
    public String getWebsite() { return website; }
    public void setWebsite(String value) { website = value; }
    public DateFormat getDateFormat() { return dateFormat; }
    public void setDateFormat(DateFormat value) { dateFormat = value; }
    public TimeFormat getTimeFormat() { return timeFormat; }
    public void setTimeFormat(TimeFormat value) { timeFormat = value; }
    public String getLanguage() { return language; }
    public void setLanguage(String value) { language = value; }
    public WeekStart getWeekStartsOn() { return weekStartsOn; }
    public void setWeekStartsOn(WeekStart value) { weekStartsOn = value; }
    public String getEmployeeIdPrefix() { return employeeIdPrefix; }
    public void setEmployeeIdPrefix(String value) { employeeIdPrefix = value; }
    public int getEmployeeIdDigits() { return employeeIdDigits; }
    public void setEmployeeIdDigits(int value) { employeeIdDigits = value; }
    public int getNextEmployeeNumber() { return nextEmployeeNumber; }
    public boolean isSettingsSaved() { return settingsSaved; }
    public void setSettingsSaved(boolean value) { settingsSaved = value; }
    public boolean isChecklistHidden() { return checklistHidden; }
    public void setChecklistHidden(boolean value) { checklistHidden = value; }
    public UUID getLogoFileId() { return logoFileId; }
    public void setLogoFileId(UUID value) { logoFileId = value; }
    public Long getVersion() { return version; }
}

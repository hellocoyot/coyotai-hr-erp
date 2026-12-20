package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/**
 * One weekly off of a branch: a day, in some or all weeks of the month, whole or half. Rows with the same
 * {@code effectiveFrom} form one version of the branch's pattern; a version of day 0 means no weekly offs.
 */
@Audited("Weekly off")
@Entity
@Table(name = "location_weekly_offs")
public class WeeklyOff {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID locationId;
    private short dayOfWeek;
    private String weeks;
    private boolean halfDay;
    private LocalDate effectiveFrom;

    protected WeeklyOff() {
    }

    public WeeklyOff(UUID locationId, LocalDate effectiveFrom, int dayOfWeek, List<Integer> weeks, boolean halfDay) {
        this.locationId = locationId;
        this.effectiveFrom = effectiveFrom;
        this.dayOfWeek = (short) dayOfWeek;
        this.weeks = weeks.stream().distinct().sorted().map(String::valueOf).collect(Collectors.joining(","));
        this.halfDay = halfDay;
    }

    public UUID getLocationId() {
        return locationId;
    }

    public int getDayOfWeek() {
        return dayOfWeek;
    }

    public List<Integer> getWeeks() {
        return Arrays.stream(weeks.split(",")).map(Integer::valueOf).toList();
    }

    public boolean isHalfDay() {
        return halfDay;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    /** The marker row of a version with no weekly offs at all (day 0). */
    public boolean isNoneMarker() {
        return dayOfWeek == 0;
    }
}

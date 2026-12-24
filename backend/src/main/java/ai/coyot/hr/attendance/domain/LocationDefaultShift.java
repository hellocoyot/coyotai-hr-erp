package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** The shift used, from a date on, for anyone in a branch who has none of their own. No shift: no default. */
@Audited("Default shift")
@Entity
@Table(name = "location_default_shifts")
public class LocationDefaultShift extends TimeRecord {

    private UUID locationId;
    private UUID shiftId;
    private java.time.LocalDate validFrom;

    protected LocationDefaultShift() {
    }

    public LocationDefaultShift(UUID locationId, java.time.LocalDate validFrom) {
        this.locationId = locationId;
        this.validFrom = validFrom;
    }

    public java.time.LocalDate getValidFrom() { return validFrom; }

    public UUID getLocationId() { return locationId; }
    public UUID getShiftId() { return shiftId; }
    public void setShiftId(UUID value) { shiftId = value; }
}

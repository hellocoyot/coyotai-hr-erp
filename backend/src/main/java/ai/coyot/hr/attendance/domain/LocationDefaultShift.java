package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** The shift used for anyone in a branch who has none of their own. */
@Audited("Default shift")
@Entity
@Table(name = "location_default_shifts")
public class LocationDefaultShift extends TimeRecord {

    private UUID locationId;
    private UUID shiftId;

    protected LocationDefaultShift() {
    }

    public LocationDefaultShift(UUID locationId) {
        this.locationId = locationId;
    }

    public UUID getLocationId() { return locationId; }
    public UUID getShiftId() { return shiftId; }
    public void setShiftId(UUID value) { shiftId = value; }
}

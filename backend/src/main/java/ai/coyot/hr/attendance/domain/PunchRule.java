package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** What one branch asks for when someone punches. No row for a branch means no GPS check and computers allowed. */
@Audited("Punching rules")
@Entity
@Table(name = "punch_rules")
public class PunchRule extends TimeRecord {

    private UUID locationId;
    private boolean gpsRequired;
    private boolean computerAllowed = true;
    private String officeNetworks = "";

    protected PunchRule() {
    }

    public PunchRule(UUID locationId) {
        this.locationId = locationId;
    }

    public UUID getLocationId() { return locationId; }
    public boolean isGpsRequired() { return gpsRequired; }
    public void setGpsRequired(boolean value) { gpsRequired = value; }
    public boolean isComputerAllowed() { return computerAllowed; }
    public void setComputerAllowed(boolean value) { computerAllowed = value; }
    public String getOfficeNetworks() { return officeNetworks; }
    public void setOfficeNetworks(String value) { officeNetworks = value; }
}

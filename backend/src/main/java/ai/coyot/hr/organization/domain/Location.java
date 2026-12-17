package ai.coyot.hr.organization.domain;

import jakarta.persistence.Column;
import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** A branch. */
@Audited("Branch")
@Entity
@Table(name = "locations")
public class Location extends OrganizationRecord {

    private UUID legalEntityId;
    private String address;
    private String timeZone;
    private BigDecimal latitude;
    private BigDecimal longitude;
    @Column(name = "radius_m")
    private int radiusM;

    public void update(UUID legalEntityId, String address, String timeZone, BigDecimal latitude,
            BigDecimal longitude, int radiusM) {
        this.legalEntityId = legalEntityId;
        this.address = address;
        this.timeZone = timeZone;
        this.latitude = latitude;
        this.longitude = longitude;
        this.radiusM = radiusM;
    }

    public UUID getLegalEntityId() {
        return legalEntityId;
    }

    public String getAddress() {
        return address;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public int getRadiusM() {
        return radiusM;
    }
}

package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One punch. Never edited or deleted: the details are fixed when it is made (the columns cannot be updated), and the
 * only change is cancelling it, which keeps the punch and says who cancelled it and why.
 */
@Audited("Punch")
@Entity
@Table(name = "punches")
public class Punch extends TimeRecord {

    public enum Kind { IN, OUT }

    public enum Source { PHONE, COMPUTER, HR, MACHINE, REQUEST }

    @Column(updatable = false)
    private UUID employeeId;
    @Column(updatable = false)
    private UUID locationId;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private Kind kind;
    @Column(updatable = false)
    private Instant punchedAt;
    private LocalDate businessDate;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private Source source;
    @Column(updatable = false, precision = 9, scale = 6)
    private BigDecimal latitude;
    @Column(updatable = false, precision = 9, scale = 6)
    private BigDecimal longitude;
    @Column(name = "accuracy_m", updatable = false, precision = 8, scale = 1)
    private BigDecimal accuracyM;
    @Column(name = "distance_m", updatable = false)
    private Integer distanceM;
    @Column(updatable = false)
    private String reason;
    private boolean cancelled;
    private Instant cancelledAt;
    private UUID cancelledBy;
    private String cancelReason;

    protected Punch() {
    }

    public Punch(UUID employeeId, UUID locationId, Kind kind, Instant punchedAt, LocalDate businessDate, Source source) {
        this.employeeId = employeeId;
        this.locationId = locationId;
        this.kind = kind;
        this.punchedAt = punchedAt;
        this.businessDate = businessDate;
        this.source = source;
    }

    /** Where the phone said it was, how well it knew, and how far that is from the branch point. */
    public void setPlace(BigDecimal latitude, BigDecimal longitude, BigDecimal accuracyM, Integer distanceM) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracyM = accuracyM;
        this.distanceM = distanceM;
    }

    /** HR's reason, kept with a punch HR entered. */
    public void setReason(String reason) {
        this.reason = reason;
    }

    /** The shift was entered or changed afterwards, so the punch counts for another day. Its time never changes. */
    public void moveTo(LocalDate day) {
        this.businessDate = day;
    }

    public void cancel(UUID by, Instant at, String why) {
        this.cancelled = true;
        this.cancelledBy = by;
        this.cancelledAt = at;
        this.cancelReason = why;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getLocationId() { return locationId; }
    public Kind getKind() { return kind; }
    public Instant getPunchedAt() { return punchedAt; }
    public LocalDate getBusinessDate() { return businessDate; }
    public Source getSource() { return source; }
    public BigDecimal getLatitude() { return latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public BigDecimal getAccuracyM() { return accuracyM; }
    public Integer getDistanceM() { return distanceM; }
    public String getReason() { return reason; }
    public boolean isCancelled() { return cancelled; }
    public Instant getCancelledAt() { return cancelledAt; }
    public UUID getCancelledBy() { return cancelledBy; }
    public String getCancelReason() { return cancelReason; }
}

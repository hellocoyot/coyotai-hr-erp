package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A disciplinary or performance entry on a person's record. Withdrawn, never deleted. */
@Audited(value = "Employee record", hide = {"detailsEncrypted"})
@Entity
@Table(name = "employee_records")
public class PersonRecord extends EmployeeRecord {

    public enum Kind { DISCIPLINARY, PERFORMANCE }

    public enum Rating { OUTSTANDING, EXCEEDS, MEETS, NEEDS_IMPROVEMENT }

    private UUID employeeId;
    @Enumerated(EnumType.STRING)
    private Kind kind;
    private LocalDate recordDate;
    private String title;
    private String detailsEncrypted;
    private String reviewPeriod;
    @Enumerated(EnumType.STRING)
    private Rating rating;
    private boolean active = true;
    private Instant withdrawnAt;
    private UUID withdrawnBy;

    protected PersonRecord() {
    }

    public PersonRecord(UUID employeeId, Kind kind) {
        this.employeeId = employeeId;
        this.kind = kind;
    }

    public UUID getEmployeeId() { return employeeId; }
    public Kind getKind() { return kind; }
    public LocalDate getRecordDate() { return recordDate; }
    public void setRecordDate(LocalDate value) { recordDate = value; }
    public String getTitle() { return title; }
    public void setTitle(String value) { title = value; }
    public String getDetailsEncrypted() { return detailsEncrypted; }
    public void setDetailsEncrypted(String value) { detailsEncrypted = value; }
    public String getReviewPeriod() { return reviewPeriod; }
    public void setReviewPeriod(String value) { reviewPeriod = value; }
    public Rating getRating() { return rating; }
    public void setRating(Rating value) { rating = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
    public Instant getWithdrawnAt() { return withdrawnAt; }
    public void setWithdrawnAt(Instant value) { withdrawnAt = value; }
    public UUID getWithdrawnBy() { return withdrawnBy; }
    public void setWithdrawnBy(UUID value) { withdrawnBy = value; }
}

package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A document on a person's file: the current file, its dates and whether HR has checked it. Withdrawn, never deleted. */
@Audited("Employee document")
@Entity
@Table(name = "employee_documents")
public class PersonDocument extends EmployeeRecord {

    public enum Status { PENDING, VERIFIED, REJECTED }

    private UUID employeeId;
    private UUID documentTypeId;
    private String title;
    private LocalDate issueDate;
    private LocalDate expiryDate;
    private String remark;
    private UUID fileId;
    private String fileName;
    private Instant fileUploadedAt;
    private UUID fileUploadedBy;
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;
    private String statusReason;
    private UUID statusBy;
    private Instant statusAt;
    private boolean active = true;
    private Instant withdrawnAt;
    private UUID withdrawnBy;

    protected PersonDocument() {
    }

    public PersonDocument(UUID employeeId, UUID documentTypeId) {
        this.employeeId = employeeId;
        this.documentTypeId = documentTypeId;
    }

    public UUID getEmployeeId() { return employeeId; }
    public UUID getDocumentTypeId() { return documentTypeId; }
    public String getTitle() { return title; }
    public void setTitle(String value) { title = value; }
    public LocalDate getIssueDate() { return issueDate; }
    public void setIssueDate(LocalDate value) { issueDate = value; }
    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate value) { expiryDate = value; }
    public String getRemark() { return remark; }
    public void setRemark(String value) { remark = value; }
    public UUID getFileId() { return fileId; }
    public void setFileId(UUID value) { fileId = value; }
    public String getFileName() { return fileName; }
    public void setFileName(String value) { fileName = value; }
    public Instant getFileUploadedAt() { return fileUploadedAt; }
    public void setFileUploadedAt(Instant value) { fileUploadedAt = value; }
    public UUID getFileUploadedBy() { return fileUploadedBy; }
    public void setFileUploadedBy(UUID value) { fileUploadedBy = value; }
    public Status getStatus() { return status; }
    public void setStatus(Status value) { status = value; }
    public String getStatusReason() { return statusReason; }
    public void setStatusReason(String value) { statusReason = value; }
    public UUID getStatusBy() { return statusBy; }
    public void setStatusBy(UUID value) { statusBy = value; }
    public Instant getStatusAt() { return statusAt; }
    public void setStatusAt(Instant value) { statusAt = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
    public Instant getWithdrawnAt() { return withdrawnAt; }
    public void setWithdrawnAt(Instant value) { withdrawnAt = value; }
    public UUID getWithdrawnBy() { return withdrawnBy; }
    public void setWithdrawnBy(UUID value) { withdrawnBy = value; }
}

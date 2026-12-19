package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A company policy file employees can read. Switched off, never deleted; a replaced file is kept. */
@Audited("Policy")
@Entity
@Table(name = "policies")
public class Policy extends EmployeeRecord {

    /** Who sees the policy. */
    public enum Scope { COMPANY, LEGAL_ENTITY, BRANCH, DEPARTMENT }

    private String title;
    private String note;
    @Enumerated(EnumType.STRING)
    private Scope scopeType = Scope.COMPANY;
    private UUID scopeId;
    private UUID fileId;
    private String fileName;
    private Instant fileUploadedAt;
    private boolean active = true;

    public String getTitle() { return title; }
    public void setTitle(String value) { title = value; }
    public String getNote() { return note; }
    public void setNote(String value) { note = value; }
    public Scope getScopeType() { return scopeType; }
    public void setScopeType(Scope value) { scopeType = value; }
    public UUID getScopeId() { return scopeId; }
    public void setScopeId(UUID value) { scopeId = value; }
    public UUID getFileId() { return fileId; }
    public void setFileId(UUID value) { fileId = value; }
    public String getFileName() { return fileName; }
    public void setFileName(String value) { fileName = value; }
    public Instant getFileUploadedAt() { return fileUploadedAt; }
    public void setFileUploadedAt(Instant value) { fileUploadedAt = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

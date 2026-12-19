package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** A company announcement. Switched off, never deleted. */
@Audited("Announcement")
@Entity
@Table(name = "announcements")
public class Announcement extends EmployeeRecord {

    private String title;
    private String body;
    @Enumerated(EnumType.STRING)
    private Policy.Scope scopeType = Policy.Scope.COMPANY;
    private UUID scopeId;
    private LocalDate expiresOn;
    private UUID fileId;
    private String fileName;
    private boolean active = true;

    public String getTitle() { return title; }
    public void setTitle(String value) { title = value; }
    public String getBody() { return body; }
    public void setBody(String value) { body = value; }
    public Policy.Scope getScopeType() { return scopeType; }
    public void setScopeType(Policy.Scope value) { scopeType = value; }
    public UUID getScopeId() { return scopeId; }
    public void setScopeId(UUID value) { scopeId = value; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate value) { expiresOn = value; }
    public UUID getFileId() { return fileId; }
    public void setFileId(UUID value) { fileId = value; }
    public String getFileName() { return fileName; }
    public void setFileName(String value) { fileName = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

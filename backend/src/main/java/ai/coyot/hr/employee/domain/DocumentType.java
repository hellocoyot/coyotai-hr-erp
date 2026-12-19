package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A kind of document a company keeps for its people. Switched off, never deleted. */
@Audited("Document type")
@Entity
@Table(name = "document_types")
public class DocumentType extends EmployeeRecord {

    private String name;
    private boolean hasExpiry;
    private boolean confidential;
    private boolean active = true;
    private int sortOrder;

    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public boolean isHasExpiry() { return hasExpiry; }
    public void setHasExpiry(boolean value) { hasExpiry = value; }
    public boolean isConfidential() { return confidential; }
    public void setConfidential(boolean value) { confidential = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int value) { sortOrder = value; }
}

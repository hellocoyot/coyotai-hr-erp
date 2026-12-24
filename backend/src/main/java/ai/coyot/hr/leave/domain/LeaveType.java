package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A kind of leave a company gives. Switched off, never deleted. */
@Audited("Leave type")
@Entity
@Table(name = "leave_types")
public class LeaveType extends LeaveRecord {

    /** Loss of pay is unpaid and has no balance; compensatory off is only earned by working on a day off. */
    public enum Kind { STANDARD, LOSS_OF_PAY, COMP_OFF }

    private String name;
    private String shortCode;
    @Enumerated(EnumType.STRING)
    private Kind kind = Kind.STANDARD;
    private boolean paid = true;
    private String startingCode;
    private short sortOrder = 100;
    private boolean active = true;

    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public String getShortCode() { return shortCode; }
    public void setShortCode(String value) { shortCode = value; }
    public Kind getKind() { return kind; }
    public boolean isPaid() { return paid; }
    public void setPaid(boolean value) { paid = value; }
    public String getStartingCode() { return startingCode; }
    public short getSortOrder() { return sortOrder; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
}

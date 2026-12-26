package ai.coyot.hr.organization.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;

@Audited("Department")
@Entity
@Table(name = "departments")
public class Department extends OrganizationRecord {

    private UUID parentId;
    private UUID headEmployeeId;

    /**
     * True if putting {@code department} under {@code parent} would make it its own ancestor.
     *
     * @param parents each department that has a parent, mapped to it
     */
    public static boolean makesLoop(UUID department, UUID parent, Map<UUID, UUID> parents) {
        var seen = new HashSet<UUID>();
        for (var current = parent; current != null && seen.add(current); current = parents.get(current)) {
            if (current.equals(department)) {
                return true;
            }
        }
        return false;
    }

    /** The employee who leads the department, or null. Used by the approval step "The department head". */
    public UUID getHeadEmployeeId() {
        return headEmployeeId;
    }

    public void setHeadEmployeeId(UUID headEmployeeId) {
        this.headEmployeeId = headEmployeeId;
    }

    public UUID getParentId() {
        return parentId;
    }

    public void setParentId(UUID parentId) {
        this.parentId = parentId;
    }
}

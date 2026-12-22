package ai.coyot.hr.attendance.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A person who may punch from anywhere even where the branch needs GPS (field staff). */
@Audited("Punching exemption")
@Entity
@Table(name = "punch_exemptions")
public class PunchExemption extends TimeRecord {

    private UUID employeeId;

    protected PunchExemption() {
    }

    public PunchExemption(UUID employeeId) {
        this.employeeId = employeeId;
    }

    public UUID getEmployeeId() { return employeeId; }
}

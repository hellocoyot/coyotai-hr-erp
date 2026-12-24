package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A named set of leave rules of one legal company. Who it is for and its rules are kept with dates, beside it. */
@Audited("Leave policy")
@Entity
@Table(name = "leave_policies")
public class LeavePolicy extends LeaveRecord {

    private String name;
    private UUID legalEntityId;
    private boolean sample;

    protected LeavePolicy() {
    }

    public LeavePolicy(String name, UUID legalEntityId, boolean sample) {
        this.name = name;
        this.legalEntityId = legalEntityId;
        this.sample = sample;
    }

    public String getName() { return name; }
    public void setName(String value) { name = value; }
    public UUID getLegalEntityId() { return legalEntityId; }
    /** Made from a country template and not yet confirmed by HR. */
    public boolean isSample() { return sample; }
    public void setSample(boolean value) { sample = value; }
}

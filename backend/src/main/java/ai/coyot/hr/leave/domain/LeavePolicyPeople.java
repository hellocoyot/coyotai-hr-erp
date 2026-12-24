package ai.coyot.hr.leave.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Who a policy is for, and whether it is on, from {@code validFrom} on. */
@Audited("Leave policy people")
@Entity
@Table(name = "leave_policy_people")
public class LeavePolicyPeople extends LeaveRecord {

    /** An empty list means everyone. A person must be in every list that is not empty. */
    public record Audience(List<UUID> branches, List<UUID> employmentTypes, List<UUID> categories, List<UUID> grades) {

        public static final Audience EVERYONE = new Audience(List.of(), List.of(), List.of(), List.of());

        public boolean includes(UUID branch, UUID employmentType, UUID category, UUID grade) {
            return fits(branches, branch) && fits(employmentTypes, employmentType) && fits(categories, category)
                    && fits(grades, grade);
        }

        private static boolean fits(List<UUID> chosen, UUID value) {
            return chosen.isEmpty() || (value != null && chosen.contains(value));
        }
    }

    private UUID policyId;
    private LocalDate validFrom;
    private boolean active;
    private String branchIds = "";
    private String employmentTypeIds = "";
    private String categoryIds = "";
    private String gradeIds = "";

    protected LeavePolicyPeople() {
    }

    public LeavePolicyPeople(UUID policyId, LocalDate validFrom) {
        this.policyId = policyId;
        this.validFrom = validFrom;
    }

    public Audience audience() {
        return new Audience(IdList.read(branchIds), IdList.read(employmentTypeIds), IdList.read(categoryIds),
                IdList.read(gradeIds));
    }

    public void set(boolean on, Audience a) {
        active = on;
        branchIds = IdList.write(a.branches());
        employmentTypeIds = IdList.write(a.employmentTypes());
        categoryIds = IdList.write(a.categories());
        gradeIds = IdList.write(a.grades());
    }

    public UUID getPolicyId() { return policyId; }
    public LocalDate getValidFrom() { return validFrom; }
    public boolean isActive() { return active; }
}

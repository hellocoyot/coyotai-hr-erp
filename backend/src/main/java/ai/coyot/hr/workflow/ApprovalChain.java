package ai.coyot.hr.workflow;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A company's own chain for one kind of request. */
@Audited("Approval chain")
@Entity
@Table(name = "approval_chains")
class ApprovalChain {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private String type;
    /** 0: the company's standard steps. From 1 on: different steps for some requests, tried in this order. */
    private int position;
    private String branchIds = "";
    private String departmentIds = "";
    private String kindIds = "";
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "chain_id", nullable = false)
    @OrderBy("position")
    private List<ApprovalChainStep> steps = new ArrayList<>();
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected ApprovalChain() {
    }

    ApprovalChain(String type) {
        this.type = type;
    }

    /** Different steps for some requests of {@code type}. */
    ApprovalChain(String type, int position) {
        this.type = type;
        this.position = position;
    }

    /** Who and what these steps are for. An empty list means all; every list that is not empty must fit. */
    void setFor(List<UUID> branches, List<UUID> departments, List<String> kinds) {
        branchIds = branches.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(","));
        departmentIds = departments.stream().map(UUID::toString).collect(java.util.stream.Collectors.joining(","));
        kindIds = String.join(",", kinds);
    }

    boolean fits(UUID branch, UUID department, String kind) {
        return fits(branchIds, branch) && fits(departmentIds, department) && fits(kindIds, kind);
    }

    private static boolean fits(String chosen, Object value) {
        return chosen.isEmpty() || (value != null && read(chosen).contains(value.toString()));
    }

    private static List<String> read(String ids) {
        return ids.isEmpty() ? List.of() : List.of(ids.split(","));
    }

    UUID getId() { return id; }
    int getPosition() { return position; }
    void setPosition(int value) { position = value; }
    List<UUID> branches() { return read(branchIds).stream().map(UUID::fromString).toList(); }
    List<UUID> departments() { return read(departmentIds).stream().map(UUID::fromString).toList(); }
    List<String> kinds() { return read(kindIds); }

    void write(List<StepDef> defs, UUID by, Instant now) {
        steps.clear();
        for (var i = 0; i < defs.size(); i++) {
            steps.add(new ApprovalChainStep(i + 1, defs.get(i)));
        }
        if (createdAt == null) {
            createdAt = now;
            createdBy = by;
        }
        updatedAt = now;
        updatedBy = by;
    }

    String getType() { return type; }

    List<StepDef> defs() {
        return steps.stream().map(ApprovalChainStep::toDef).toList();
    }
}

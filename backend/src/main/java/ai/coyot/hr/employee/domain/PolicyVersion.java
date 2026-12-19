package ai.coyot.hr.employee.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A file a policy had before it was replaced. Never changed once written. */
@Entity
@Table(name = "policy_versions")
public class PolicyVersion {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID policyId;
    private UUID fileId;
    private String fileName;
    private Instant uploadedAt;
    private Instant replacedAt;
    private UUID replacedBy;

    protected PolicyVersion() {
    }

    public PolicyVersion(UUID policyId, UUID fileId, String fileName, Instant uploadedAt, Instant replacedAt,
            UUID replacedBy) {
        this.policyId = policyId;
        this.fileId = fileId;
        this.fileName = fileName;
        this.uploadedAt = uploadedAt;
        this.replacedAt = replacedAt;
        this.replacedBy = replacedBy;
    }

    public UUID getId() { return id; }
    public UUID getPolicyId() { return policyId; }
    public UUID getFileId() { return fileId; }
    public String getFileName() { return fileName; }
    public Instant getUploadedAt() { return uploadedAt; }
    public Instant getReplacedAt() { return replacedAt; }
    public UUID getReplacedBy() { return replacedBy; }
}

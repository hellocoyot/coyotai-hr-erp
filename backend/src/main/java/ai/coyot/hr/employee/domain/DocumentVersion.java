package ai.coyot.hr.employee.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A file a document had before it was replaced. Never changed once written. */
@Entity
@Table(name = "employee_document_versions")
public class DocumentVersion {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID documentId;
    private UUID fileId;
    private String fileName;
    private Instant uploadedAt;
    private UUID uploadedBy;
    private Instant replacedAt;
    private UUID replacedBy;

    protected DocumentVersion() {
    }

    public DocumentVersion(UUID documentId, UUID fileId, String fileName, Instant uploadedAt, UUID uploadedBy,
            Instant replacedAt, UUID replacedBy) {
        this.documentId = documentId;
        this.fileId = fileId;
        this.fileName = fileName;
        this.uploadedAt = uploadedAt;
        this.uploadedBy = uploadedBy;
        this.replacedAt = replacedAt;
        this.replacedBy = replacedBy;
    }

    public UUID getId() { return id; }
    public UUID getDocumentId() { return documentId; }
    public UUID getFileId() { return fileId; }
    public String getFileName() { return fileName; }
    public Instant getUploadedAt() { return uploadedAt; }
    public UUID getUploadedBy() { return uploadedBy; }
    public Instant getReplacedAt() { return replacedAt; }
    public UUID getReplacedBy() { return replacedBy; }
}

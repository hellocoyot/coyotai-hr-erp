package ai.coyot.hr.files;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** One company file: who it belongs to, what it is, and where its bytes are. */
@Audited("File")
@Entity
@Table(name = "stored_files")
class StoredFile {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private String purpose;
    private String fileName;
    private String contentType;
    private long sizeBytes;
    private String sha256;
    private String storageKey;
    private Instant deletedAt;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected StoredFile() {
    }

    StoredFile(String purpose, String fileName, String contentType, long sizeBytes, String sha256, UUID by,
            Instant now) {
        this.purpose = purpose;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    void markStorageKey(String key) {
        this.storageKey = key;
    }

    void markDeleted(UUID by, Instant now) {
        this.deletedAt = now;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    String getPurpose() { return purpose; }
    String getFileName() { return fileName; }
    String getContentType() { return contentType; }
    long getSizeBytes() { return sizeBytes; }
    String getSha256() { return sha256; }
    String getStorageKey() { return storageKey; }
    Instant getDeletedAt() { return deletedAt; }
}

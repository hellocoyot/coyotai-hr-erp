package ai.coyot.hr.notification;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** A company's own wording for one kind of message. */
@Audited("Notification message")
@Entity
@Table(name = "notification_templates")
class NotificationTemplate {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private String type;
    private String subject;
    private String body;
    private Instant createdAt;
    private UUID createdBy;
    private Instant updatedAt;
    private UUID updatedBy;
    @Version
    private Long version;

    protected NotificationTemplate() {
    }

    NotificationTemplate(String type) {
        this.type = type;
    }

    void write(String subject, String body, UUID by, Instant now) {
        this.subject = subject;
        this.body = body;
        if (createdAt == null) {
            createdAt = now;
            createdBy = by;
        }
        updatedAt = now;
        updatedBy = by;
    }

    UUID getId() { return id; }
    String getType() { return type; }
    String getSubject() { return subject; }
    String getBody() { return body; }
    Long getVersion() { return version; }
}

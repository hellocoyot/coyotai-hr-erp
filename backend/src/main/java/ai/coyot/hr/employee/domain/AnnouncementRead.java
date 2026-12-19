package ai.coyot.hr.employee.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;
import org.hibernate.annotations.UuidGenerator;

/** The fact that one employee opened one announcement. Never changed once written. */
@Entity
@Table(name = "announcement_reads")
public class AnnouncementRead {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    @TenantId
    private UUID tenantId;
    private UUID announcementId;
    private UUID employeeId;
    private Instant readAt;

    protected AnnouncementRead() {
    }

    public AnnouncementRead(UUID announcementId, UUID employeeId, Instant readAt) {
        this.announcementId = announcementId;
        this.employeeId = employeeId;
        this.readAt = readAt;
    }

    public UUID getId() { return id; }
    public UUID getAnnouncementId() { return announcementId; }
    public UUID getEmployeeId() { return employeeId; }
    public Instant getReadAt() { return readAt; }
}

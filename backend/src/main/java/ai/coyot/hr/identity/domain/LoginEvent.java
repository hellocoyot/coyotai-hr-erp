package ai.coyot.hr.identity.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "login_events")
public class LoginEvent {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    private UUID userId;
    private String email;
    @Enumerated(EnumType.STRING)
    private LoginOutcome outcome;
    private String ipAddress;
    private String userAgent;
    private Instant occurredAt;

    protected LoginEvent() {
    }

    public LoginEvent(UUID userId, String email, LoginOutcome outcome, String ipAddress, String userAgent, Instant now) {
        this.userId = userId;
        this.email = email;
        this.outcome = outcome;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent == null || userAgent.length() <= 300 ? userAgent : userAgent.substring(0, 300);
        this.occurredAt = now;
    }

    public LoginOutcome getOutcome() {
        return outcome;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}

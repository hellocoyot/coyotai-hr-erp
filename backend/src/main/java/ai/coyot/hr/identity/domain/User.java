package ai.coyot.hr.identity.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

@Entity
@Table(name = "users")
public class User {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;
    private String email;
    private String fullName;
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    private UserStatus status;
    private boolean platformAdmin;
    private boolean platformSupport;
    private int failedAttempts;
    private Instant lockedUntil;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private Long version;

    protected User() {
    }

    public static User invited(String email, String fullName, boolean platformAdmin, Instant now) {
        var user = new User();
        user.email = email;
        user.fullName = fullName;
        user.platformAdmin = platformAdmin;
        user.status = UserStatus.INVITED;
        user.createdAt = now;
        user.updatedAt = now;
        return user;
    }

    public static User invited(String email, String fullName, PlatformRole role, Instant now) {
        var user = invited(email, fullName, role == PlatformRole.ADMIN, now);
        user.platformSupport = role == PlatformRole.SUPPORT;
        return user;
    }

    /** Gives, changes or (with null) takes away platform access. */
    public void setPlatformRole(PlatformRole role, Instant now) {
        platformAdmin = role == PlatformRole.ADMIN;
        platformSupport = role == PlatformRole.SUPPORT;
        updatedAt = now;
    }

    public PlatformRole getPlatformRole() {
        return platformAdmin ? PlatformRole.ADMIN : platformSupport ? PlatformRole.SUPPORT : null;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** @return true when this attempt has just locked the account. */
    public boolean recordFailedAttempt(Instant now) {
        if (lockedUntil != null && !isLocked(now)) {
            lockedUntil = null;
            failedAttempts = 0;
        }
        failedAttempts++;
        updatedAt = now;
        if (failedAttempts < MAX_FAILED_ATTEMPTS) {
            return false;
        }
        lockedUntil = now.plus(LOCK_DURATION);
        return true;
    }

    public void recordSuccessfulLogin(Instant now) {
        failedAttempts = 0;
        lockedUntil = null;
        updatedAt = now;
    }

    /** Accepting an invitation or a reset link proves the email address and unlocks the account. */
    public void setPassword(String hash, Instant now) {
        passwordHash = hash;
        if (status == UserStatus.INVITED) {
            status = UserStatus.ACTIVE;
        }
        recordSuccessfulLogin(now);
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserStatus getStatus() {
        return status;
    }

    public boolean isPlatformAdmin() {
        return platformAdmin;
    }

    public boolean isPlatformSupport() {
        return platformSupport;
    }
}

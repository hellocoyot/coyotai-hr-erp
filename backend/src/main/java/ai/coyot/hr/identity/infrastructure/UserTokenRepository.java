package ai.coyot.hr.identity.infrastructure;

import ai.coyot.hr.identity.domain.TokenPurpose;
import ai.coyot.hr.identity.domain.UserToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserTokenRepository extends JpaRepository<UserToken, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from UserToken t where t.tokenHash = :hash")
    Optional<UserToken> findForUse(String hash);

    boolean existsByUserIdAndPurposeAndCreatedAtAfter(UUID userId, TokenPurpose purpose, Instant after);

    @Modifying
    @Query("delete from UserToken t where t.expiresAt < :before")
    int deleteExpiredBefore(Instant before);

    @Modifying(flushAutomatically = true)
    @Query("update UserToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
    void retireAll(UUID userId, Instant now);
}

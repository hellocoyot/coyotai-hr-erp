package ai.coyot.hr.identity.infrastructure;

import ai.coyot.hr.identity.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByPlatformAdminTrue();

    java.util.List<User> findByPlatformAdminTrueOrPlatformSupportTrueOrderByEmail();

    /** Locks the row so parallel guesses are counted one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> findForLogin(String email);
}

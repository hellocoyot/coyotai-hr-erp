package ai.coyot.hr.identity.infrastructure;

import ai.coyot.hr.identity.domain.LoginEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginEventRepository extends JpaRepository<LoginEvent, UUID> {

    List<LoginEvent> findTop10ByUserIdOrderByOccurredAtDesc(UUID userId);
}

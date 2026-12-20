package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.WeeklyOff;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeeklyOffRepository extends JpaRepository<WeeklyOff, UUID> {

    List<WeeklyOff> findByLocationIdInOrderByDayOfWeek(Collection<UUID> locationIds);

    List<WeeklyOff> findByLocationId(UUID locationId);

    List<WeeklyOff> findByLocationIdAndEffectiveFrom(UUID locationId, java.time.LocalDate effectiveFrom);
}

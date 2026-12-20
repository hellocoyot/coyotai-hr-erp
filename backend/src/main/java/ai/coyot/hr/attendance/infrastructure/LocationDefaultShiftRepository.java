package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.LocationDefaultShift;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationDefaultShiftRepository extends JpaRepository<LocationDefaultShift, UUID> {

    Optional<LocationDefaultShift> findByLocationId(UUID locationId);
}

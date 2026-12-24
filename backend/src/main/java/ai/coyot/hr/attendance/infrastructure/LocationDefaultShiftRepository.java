package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.LocationDefaultShift;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocationDefaultShiftRepository extends JpaRepository<LocationDefaultShift, UUID> {

    List<LocationDefaultShift> findByLocationIdOrderByValidFromAsc(UUID locationId);
}

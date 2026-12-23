package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.ShiftVersion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShiftVersionRepository extends JpaRepository<ShiftVersion, UUID> {

    List<ShiftVersion> findByShiftIdOrderByValidFromAsc(UUID shiftId);

    Optional<ShiftVersion> findByShiftIdAndValidFrom(UUID shiftId, LocalDate validFrom);
}

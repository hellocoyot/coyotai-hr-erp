package ai.coyot.hr.attendance.infrastructure;

import ai.coyot.hr.attendance.domain.Shift;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShiftRepository extends JpaRepository<Shift, UUID> {

    List<Shift> findAllByOrderByNameAscIdAsc();
}

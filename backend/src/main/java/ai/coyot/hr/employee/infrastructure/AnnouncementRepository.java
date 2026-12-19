package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.Announcement;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnnouncementRepository extends JpaRepository<Announcement, UUID> {

    List<Announcement> findAllByOrderByCreatedAtDescIdDesc();

    List<Announcement> findByActiveTrueOrderByCreatedAtDescIdDesc();
}

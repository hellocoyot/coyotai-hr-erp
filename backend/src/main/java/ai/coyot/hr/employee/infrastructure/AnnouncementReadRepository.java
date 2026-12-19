package ai.coyot.hr.employee.infrastructure;

import ai.coyot.hr.employee.domain.AnnouncementRead;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnnouncementReadRepository extends JpaRepository<AnnouncementRead, UUID> {

    List<AnnouncementRead> findByEmployeeId(UUID employeeId);

    List<AnnouncementRead> findByAnnouncementIdIn(Collection<UUID> announcementIds);

    boolean existsByAnnouncementIdAndEmployeeId(UUID announcementId, UUID employeeId);
}

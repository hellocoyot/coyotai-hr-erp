package ai.coyot.hr.letters.infrastructure;

import ai.coyot.hr.letters.domain.LetterTemplateVersion;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LetterTemplateVersionRepository extends JpaRepository<LetterTemplateVersion, UUID> {

    List<LetterTemplateVersion> findByTemplateIdOrderByVersionNoDesc(UUID templateId);
}

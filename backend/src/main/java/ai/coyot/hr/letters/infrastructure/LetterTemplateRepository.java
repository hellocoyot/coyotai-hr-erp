package ai.coyot.hr.letters.infrastructure;

import ai.coyot.hr.letters.domain.LetterTemplate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LetterTemplateRepository extends JpaRepository<LetterTemplate, UUID> {
}

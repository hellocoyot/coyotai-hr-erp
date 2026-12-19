package ai.coyot.hr.letters.infrastructure;

import ai.coyot.hr.letters.domain.Letter;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface LetterRepository extends JpaRepository<Letter, UUID>, JpaSpecificationExecutor<Letter> {
}

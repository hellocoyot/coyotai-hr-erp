package ai.coyot.hr.letters.infrastructure;

import ai.coyot.hr.letters.domain.LetterSigning;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LetterSigningRepository extends JpaRepository<LetterSigning, UUID> {

    Optional<LetterSigning> findByLegalEntityId(UUID legalEntityId);
}

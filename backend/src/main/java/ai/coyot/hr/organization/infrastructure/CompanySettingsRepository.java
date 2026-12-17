package ai.coyot.hr.organization.infrastructure;

import ai.coyot.hr.organization.domain.CompanySettings;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface CompanySettingsRepository extends JpaRepository<CompanySettings, UUID> {

    /** Does not move the version, so showing or hiding the list never clashes with someone saving settings. */
    @Modifying
    @Query("update CompanySettings s set s.checklistHidden = :hidden")
    int setChecklistHidden(boolean hidden);

    /** Also keeps the version, so changing the logo never clashes with someone saving settings. */
    @Modifying
    @Query("update CompanySettings s set s.logoFileId = :fileId")
    int setLogo(UUID fileId);
}

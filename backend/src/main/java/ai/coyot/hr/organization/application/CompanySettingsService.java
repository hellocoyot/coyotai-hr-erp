package ai.coyot.hr.organization.application;

import ai.coyot.hr.files.FileException;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.organization.domain.CompanySettings;
import ai.coyot.hr.organization.domain.CompanySettings.DateFormat;
import ai.coyot.hr.organization.domain.CompanySettings.TimeFormat;
import ai.coyot.hr.organization.domain.CompanySettings.WeekStart;
import ai.coyot.hr.organization.infrastructure.CompanySettingsRepository;
import ai.coyot.hr.organization.infrastructure.DepartmentRepository;
import ai.coyot.hr.organization.infrastructure.LegalEntityRepository;
import ai.coyot.hr.organization.infrastructure.LocationRepository;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** A company's profile, its everyday settings, and the "get started" checklist. */
@Service
public class CompanySettingsService {

    /** Languages the product is translated into. */
    public static final Set<String> LANGUAGES = Set.of("en");

    public record Details(String displayName, String contactEmail, String phone, String website,
            DateFormat dateFormat, TimeFormat timeFormat, String language, WeekStart weekStartsOn,
            String employeeIdPrefix, int employeeIdDigits) {
    }

    @Schema(name = "CompanySettingsView")
    public record View(
            String displayName,
            String contactEmail,
            String phone,
            String website,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) DateFormat dateFormat,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) TimeFormat timeFormat,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String language,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) WeekStart weekStartsOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeIdPrefix,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int employeeIdDigits,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeIdExample,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> languages,
            /** The logo's file id, or null when the company has none. */
            UUID logoId,
            /** Null until the company saves its settings for the first time. */
            Long version) {
    }

    @Schema(name = "ChecklistItem")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean done) {
    }

    @Schema(name = "SetupChecklist")
    public record Checklist(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Item> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hidden) {
    }

    private final CompanySettingsRepository settings;
    private final LegalEntityRepository legalEntities;
    private final LocationRepository locations;
    private final DepartmentRepository departments;
    private final CompanyService company;
    private final TransactionTemplate transaction;
    private final FileStorage files;
    private final Clock clock;

    CompanySettingsService(CompanySettingsRepository settings, LegalEntityRepository legalEntities,
            LocationRepository locations, DepartmentRepository departments, CompanyService company,
            TransactionTemplate transaction, FileStorage files, Clock clock) {
        this.settings = settings;
        this.legalEntities = legalEntities;
        this.locations = locations;
        this.departments = departments;
        this.company = company;
        this.transaction = transaction;
        this.files = files;
        this.clock = clock;
    }

    /** Every member may read these: they decide how dates and times are shown to everyone. */
    public View get() {
        requireCompany();
        return transaction.execute(tx -> view(settings.findAll().stream().findFirst().orElse(null)));
    }

    public void save(Details details, Long version) {
        var scope = TenantContext.require(Permission.ORGANIZATION_EDIT);
        if (!LANGUAGES.contains(details.language())) {
            throw new OrganizationException("language.unknown");
        }
        try {
            transaction.executeWithoutResult(tx -> {
                var row = current();
                // A row that only holds the checklist choice counts as "never saved", so any version is fine.
                var neverSaved = row.getId() == null || !row.isSettingsSaved();
                if (!neverSaved && !row.getVersion().equals(version)) {
                    throw new OrganizationException("record.changed");
                }
                row.setDisplayName(blankToNull(details.displayName()));
                row.setContactEmail(blankToNull(details.contactEmail()));
                row.setPhone(blankToNull(details.phone()));
                row.setWebsite(blankToNull(details.website()));
                row.setDateFormat(details.dateFormat());
                row.setTimeFormat(details.timeFormat());
                row.setLanguage(details.language());
                row.setWeekStartsOn(details.weekStartsOn());
                row.setEmployeeIdPrefix(details.employeeIdPrefix().strip().toUpperCase());
                row.setEmployeeIdDigits(details.employeeIdDigits());
                row.setSettingsSaved(true);
                row.touch(scope.userId(), clock.instant());
                settings.saveAndFlush(row);
            });
        } catch (DataIntegrityViolationException e) {
            // Two first saves at the same moment: the second finds the row already there.
            throw new OrganizationException("record.changed");
        }
    }

    public Checklist checklist() {
        TenantContext.require(Permission.ORGANIZATION_EDIT);
        return transaction.execute(tx -> {
            var row = settings.findAll().stream().findFirst().orElse(null);
            return new Checklist(List.of(
                    new Item("legalCompany", legalEntities.countByActiveTrue() > 0),
                    new Item("branch", locations.countByActiveTrue() > 0),
                    new Item("department", departments.countByActiveTrue() > 0),
                    new Item("settings", row != null && row.isSettingsSaved()),
                    new Item("people", company.activeMemberCount() > 1)),
                    row != null && row.isChecklistHidden());
        });
    }

    public void hideChecklist(boolean hidden) {
        var scope = TenantContext.require(Permission.ORGANIZATION_EDIT);
        try {
            transaction.executeWithoutResult(tx -> {
                if (settings.setChecklistHidden(hidden) == 0) {
                    var row = new CompanySettings();
                    row.setChecklistHidden(hidden);
                    row.touch(scope.userId(), clock.instant());
                    settings.saveAndFlush(row);
                }
            });
        } catch (DataIntegrityViolationException e) {
            throw new OrganizationException("record.changed");
        }
    }

    /** Largest logo accepted. */
    public static final long LOGO_MAX_BYTES = 2L * 1024 * 1024;

    /** Replaces the company logo. PNG, JPEG or WebP up to 2 MB (never SVG: it can carry scripts). */
    public UUID saveLogo(String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.ORGANIZATION_EDIT);
        var saved = files.save("company-logo", fileName, bytes,
                Set.of(FileKind.PNG, FileKind.JPEG, FileKind.WEBP), LOGO_MAX_BYTES);
        var old = new UUID[1];
        try {
            transaction.executeWithoutResult(tx -> {
                old[0] = settings.findAll().stream().findFirst().map(CompanySettings::getLogoFileId).orElse(null);
                if (settings.setLogo(saved.id()) == 0) {
                    var row = new CompanySettings();
                    row.setLogoFileId(saved.id());
                    row.touch(scope.userId(), clock.instant());
                    settings.saveAndFlush(row);
                }
            });
        } catch (DataIntegrityViolationException e) {
            files.delete(saved.id());
            throw new OrganizationException("record.changed");
        }
        if (old[0] != null) {
            files.delete(old[0]);
        }
        return saved.id();
    }

    public void removeLogo() {
        TenantContext.require(Permission.ORGANIZATION_EDIT);
        var old = transaction.execute(tx -> {
            var id = settings.findAll().stream().findFirst().map(CompanySettings::getLogoFileId).orElse(null);
            if (id != null) {
                settings.setLogo(null);
            }
            return id;
        });
        if (old != null) {
            files.delete(old);
        }
    }

    /** The logo for any member of the company (it appears in everyone's top bar). */
    public java.util.Optional<FileStorage.Content> logo() {
        requireCompany();
        var id = transaction.execute(tx ->
                settings.findAll().stream().findFirst().map(CompanySettings::getLogoFileId).orElse(null));
        return id == null ? java.util.Optional.empty() : files.read(id);
    }

    private CompanySettings current() {
        return settings.findAll().stream().findFirst().orElseGet(CompanySettings::new);
    }

    private static void requireCompany() {
        if (TenantContext.current().tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static View view(CompanySettings row) {
        var shown = row == null ? new CompanySettings() : row;
        return new View(shown.getDisplayName(), shown.getContactEmail(), shown.getPhone(), shown.getWebsite(),
                shown.getDateFormat(), shown.getTimeFormat(), shown.getLanguage(), shown.getWeekStartsOn(),
                shown.getEmployeeIdPrefix(), shown.getEmployeeIdDigits(),
                CompanySettings.employeeId(shown.getEmployeeIdPrefix(), shown.getEmployeeIdDigits(), 1),
                List.copyOf(new java.util.TreeSet<>(LANGUAGES)), shown.getLogoFileId(),
                row == null ? null : row.getVersion());
    }
}

package ai.coyot.hr.letters.application;

import ai.coyot.hr.letters.domain.LetterTemplate;
import ai.coyot.hr.letters.domain.LetterTemplateVersion;
import ai.coyot.hr.letters.infrastructure.LetterTemplateRepository;
import ai.coyot.hr.letters.infrastructure.LetterTemplateVersionRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The wording of each kind of letter. A company starts with sample wording and replaces it with its own. */
@Service
public class LetterTemplateService {

    public record Extra(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String key,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean required) {
    }

    @Schema(name = "LetterTemplateView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LetterKind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int templateVersion,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant changedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> fields,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Extra> extras,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canEdit) {
    }

    private final LetterTemplateRepository templates;
    private final LetterTemplateVersionRepository versions;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LetterTemplateService(LetterTemplateRepository templates, LetterTemplateVersionRepository versions,
            TransactionTemplate transaction, Clock clock) {
        this.templates = templates;
        this.versions = versions;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Every kind, with sample wording for the ones the company has not written yet. */
    public List<View> list() {
        var scope = TenantContext.current();
        if (!scope.permissions().contains(Permission.LETTERS_GENERATE)
                && !scope.permissions().contains(Permission.LETTERS_TEMPLATES_MANAGE)) {
            TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        }
        var canEdit = scope.permissions().contains(Permission.LETTERS_TEMPLATES_MANAGE);
        try {
            return transaction.execute(tx -> java.util.Arrays.stream(LetterKind.values())
                    .map(kind -> view(current(kind), canEdit)).toList());
        } catch (DataIntegrityViolationException e) {
            // Two people opened the list for the first time together; the other one made the rows.
            return transaction.execute(tx -> java.util.Arrays.stream(LetterKind.values())
                    .map(kind -> view(current(kind), canEdit)).toList());
        }
    }

    /** Saves new wording as the next version. Older versions are kept. */
    public void save(LetterKind kind, long version, String name, String body) {
        var scope = TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        var cleanName = name == null ? "" : name.strip();
        if (cleanName.isEmpty() || cleanName.length() > 120) {
            throw new LetterException("letter.name");
        }
        LetterMerge.validate(body, LetterFields.allowed(kind));
        if (!LetterMerge.printable(body) || !LetterMerge.printable(cleanName)) {
            throw new LetterException("letter.script");
        }
        try {
            transaction.executeWithoutResult(tx -> {
                var template = current(kind);
                if (template.getVersion() != version) {
                    throw new LetterException("record.changed");
                }
                template.setName(cleanName);
                template.setBody(body.strip() + "\n");
                template.setTemplateVersion(template.getTemplateVersion() + 1);
                template.touch(scope.userId(), clock.instant());
                templates.saveAndFlush(template);
                var saved = new LetterTemplateVersion(template.getId(), template.getTemplateVersion(),
                        template.getName(), template.getBody());
                saved.touch(scope.userId(), clock.instant());
                versions.save(saved);
            });
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new LetterException("record.changed");
        }
    }

    /** The template of this kind, made from the sample wording when the company has none. Run in a transaction. */
    LetterTemplate current(LetterKind kind) {
        return templates.findAll().stream().filter(t -> t.getKind().equals(kind.name())).findFirst().orElseGet(() -> {
            var scope = TenantContext.current();
            var template = new LetterTemplate();
            template.setKind(kind.name());
            template.setName(kind.sampleName());
            template.setBody(kind.sampleBody());
            template.setTemplateVersion(1);
            template.touch(scope.userId(), clock.instant());
            var saved = templates.saveAndFlush(template);
            var first = new LetterTemplateVersion(saved.getId(), 1, saved.getName(), saved.getBody());
            first.touch(scope.userId(), clock.instant());
            versions.save(first);
            return saved;
        });
    }

    private View view(LetterTemplate t, boolean canEdit) {
        var kind = LetterKind.valueOf(t.getKind());
        return new View(kind, t.getVersion(), t.getName(), t.getBody(), t.getTemplateVersion(), t.getUpdatedAt(),
                LetterFields.allowedList(kind),
                kind.extras().stream().map(e -> new Extra(e.key(), e.date(), e.required())).toList(), canEdit);
    }
}

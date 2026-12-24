package ai.coyot.hr.letters.application;

import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.letters.domain.LetterSigning;
import ai.coyot.hr.letters.infrastructure.LetterSigningRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Who signs the letters of each legal company, and the signature and stamp pictures. */
@Service
public class LetterSigningService {

    public static final long PICTURE_MAX_BYTES = 1024 * 1024;
    private static final Set<FileKind> PICTURES = Set.of(FileKind.PNG, FileKind.JPEG);
    private static final String PURPOSE = "letter-signing";

    public enum Picture { SIGNATURE, STAMP }

    @Schema(name = "LetterSigningView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID legalEntityId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String legalEntityName,
            Long version,
            String signerName,
            String signerTitle,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasSignature,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasStamp) {
    }

    /** What the letter needs, with the pictures read. */
    record Signing(String name, String title, byte[] signature, byte[] stamp) {
    }

    private final LetterSigningRepository signing;
    private final OrganizationLookup organization;
    private final FileStorage files;
    private final TransactionTemplate transaction;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    LetterSigningService(LetterSigningRepository signing, OrganizationLookup organization, FileStorage files,
            TransactionTemplate transaction, JdbcTemplate jdbc, Clock clock) {
        this.signing = signing;
        this.organization = organization;
        this.files = files;
        this.transaction = transaction;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** One line for every legal company of the company, with what has been set so far. */
    public List<View> list(List<UUID> legalEntityIds) {
        TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        return transaction.execute(tx -> {
            var names = organization.legalEntityNames(legalEntityIds);
            return legalEntityIds.stream().filter(names::containsKey).map(id -> {
                var row = signing.findByLegalEntityId(id);
                return new View(id, names.get(id), row.map(LetterSigning::getVersion).orElse(null),
                        row.map(LetterSigning::getSignerName).orElse(null),
                        row.map(LetterSigning::getSignerTitle).orElse(null),
                        row.map(r -> r.getSignatureFileId() != null).orElse(false),
                        row.map(r -> r.getStampFileId() != null).orElse(false));
            }).toList();
        });
    }

    public void save(UUID legalEntityId, Long version, String signerName, String signerTitle) {
        var scope = TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        var name = clean(signerName);
        var title = clean(signerTitle);
        try {
            transaction.executeWithoutResult(tx -> {
                var row = row(legalEntityId);
                if (row.getVersion() != null && version != null && !row.getVersion().equals(version)) {
                    throw new LetterException("record.changed");
                }
                row.setSignerName(name);
                row.setSignerTitle(title);
                row.touch(scope.userId(), clock.instant());
                signing.saveAndFlush(row);
            });
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new LetterException("record.changed");
        }
    }

    public void savePicture(UUID legalEntityId, Picture which, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        var saved = files.save(PURPOSE, fileName, bytes, PICTURES, PICTURE_MAX_BYTES);
        UUID old;
        try {
            old = transaction.execute(tx -> {
                var row = row(legalEntityId);
                var before = which == Picture.SIGNATURE ? row.getSignatureFileId() : row.getStampFileId();
                if (which == Picture.SIGNATURE) {
                    row.setSignatureFileId(saved.id());
                } else {
                    row.setStampFileId(saved.id());
                }
                row.touch(scope.userId(), clock.instant());
                signing.saveAndFlush(row);
                return before;
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
        if (old != null) {
            files.delete(old);
        }
    }

    public void removePicture(UUID legalEntityId, Picture which) {
        var scope = TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        var old = transaction.execute(tx -> {
            oneAtATime(legalEntityId);
            return signing.findByLegalEntityId(legalEntityId).map(row -> {
                var before = which == Picture.SIGNATURE ? row.getSignatureFileId() : row.getStampFileId();
                if (which == Picture.SIGNATURE) {
                    row.setSignatureFileId(null);
                } else {
                    row.setStampFileId(null);
                }
                row.touch(scope.userId(), clock.instant());
                signing.saveAndFlush(row);
                return before;
            }).orElse(null);
        });
        if (old != null) {
            files.delete(old);
        }
    }

    public Optional<FileStorage.Content> picture(UUID legalEntityId, Picture which) {
        TenantContext.require(Permission.LETTERS_TEMPLATES_MANAGE);
        var id = transaction.execute(tx -> signing.findByLegalEntityId(legalEntityId)
                .map(r -> which == Picture.SIGNATURE ? r.getSignatureFileId() : r.getStampFileId()).orElse(null));
        return id == null ? Optional.empty() : files.read(id);
    }

    /** For the letter being made: the name, title and pictures of the legal company's signer. */
    Signing signingFor(UUID legalEntityId) {
        var row = transaction.execute(tx -> signing.findByLegalEntityId(legalEntityId).orElse(null));
        if (row == null) {
            return new Signing(null, null, null, null);
        }
        return new Signing(row.getSignerName(), row.getSignerTitle(), read(row.getSignatureFileId()),
                read(row.getStampFileId()));
    }

    private byte[] read(UUID id) {
        return id == null ? null : files.read(id).map(FileStorage.Content::bytes).orElse(null);
    }

    private LetterSigning row(UUID legalEntityId) {
        if (!organization.hasAllLegalEntities(List.of(legalEntityId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        oneAtATime(legalEntityId);
        return signing.findByLegalEntityId(legalEntityId).orElseGet(() -> new LetterSigning(legalEntityId));
    }

    /**
     * The name, the signature and the stamp share one row but are saved by separate requests. Until this transaction
     * ends, the next change for the same legal company waits, so two together neither both add the row nor clash on it.
     */
    private void oneAtATime(UUID legalEntityId) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "letter-signing:" + legalEntityId);
    }

    private static String clean(String value) {
        var text = value == null ? "" : value.strip();
        if (text.length() > 120) {
            throw new LetterException("letter.signer");
        }
        return text.isEmpty() ? null : text;
    }
}

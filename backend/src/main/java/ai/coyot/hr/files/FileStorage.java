package ai.coyot.hr.files;

import ai.coyot.hr.tenancy.application.TenantContext;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.id.uuid.UuidVersion7Strategy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The file engine. Every file belongs to one company, is never public, and is read back only through the
 * application by someone signed in to that company. The caller decides who may upload or read.
 */
@Service
public class FileStorage {

    /** Largest file accepted unless the caller asks for less. */
    public static final long DEFAULT_MAX_BYTES = 10L * 1024 * 1024;

    /** What a caller gets back after saving. */
    public record Saved(UUID id, String fileName, String contentType, long sizeBytes) {
    }

    /** A file read back. */
    public record Content(UUID id, String fileName, String contentType, byte[] bytes) {
    }

    private final StoredFileRepository files;
    private final ObjectStore store;
    private final TransactionTemplate transaction;
    private final Clock clock;

    FileStorage(StoredFileRepository files, ObjectStore store, TransactionTemplate transaction, Clock clock) {
        this.files = files;
        this.store = store;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * Saves a file for the current company. Refused ("file.empty", "file.too-large", "file.type") before
     * anything is stored. Must run inside the company's scope.
     */
    public Saved save(String purpose, String fileName, byte[] bytes, Set<FileKind> allowed, long maxBytes) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new IllegalStateException("A file needs an active company");
        }
        if (bytes == null || bytes.length == 0) {
            throw new FileException("file.empty");
        }
        if (bytes.length > maxBytes) {
            throw new FileException("file.too-large");
        }
        var kind = FileKind.detect(bytes);
        if (kind == null || !allowed.contains(kind)) {
            throw new FileException("file.type");
        }
        var id = UuidVersion7Strategy.INSTANCE.generateUuid(null);
        var key = "tenants/" + scope.tenantId() + "/" + purpose + "/" + id;
        var safeName = cleanName(fileName, kind);
        // Bytes first: a row that points at nothing is worse than bytes that nobody points at.
        store.put(key, bytes, kind.contentType());
        try {
            return transaction.execute(tx -> {
                var row = new StoredFile(purpose, safeName, kind.contentType(), bytes.length, sha256(bytes),
                        scope.userId(), clock.instant());
                row.markStorageKey(key);
                var saved = files.saveAndFlush(row);
                return new Saved(saved.getId(), saved.getFileName(), saved.getContentType(), saved.getSizeBytes());
            });
        } catch (RuntimeException e) {
            store.delete(key);
            throw e;
        }
    }

    /** The file, or empty when it does not exist, was removed, or belongs to another company. */
    public Optional<Content> read(UUID id) {
        TenantContext.current();
        return transaction.execute(tx -> files.findByIdAndDeletedAtIsNull(id)
                .flatMap(row -> store.get(row.getStorageKey())
                        .map(bytes -> new Content(row.getId(), row.getFileName(), row.getContentType(), bytes))));
    }

    /** Removes a file: the list entry is kept (marked removed) for the record, the bytes are erased. */
    public void delete(UUID id) {
        var scope = TenantContext.current();
        var key = transaction.execute(tx -> files.findByIdAndDeletedAtIsNull(id).map(row -> {
            row.markDeleted(scope.userId(), clock.instant());
            files.saveAndFlush(row);
            return row.getStorageKey();
        }).orElse(null));
        if (key != null) {
            store.delete(key);
        }
    }

    private static String cleanName(String name, FileKind kind) {
        var base = name == null ? "" : name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"<>:|?*]", "").strip();
        if (base.isEmpty()) {
            base = "file." + kind.extension();
        }
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

package com.company.hrerp.shared.document;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.configuration.SettingsService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Company documents such as policies and forms. Administrators manage them; employees can read the ones
 * marked for employees. Files are never deleted, only archived.
 */
@Service
public class CompanyDocumentService {
    public record Item(UUID id, String title, String category, String visibility, String status, long version,
            String filename, String mediaType, int sizeBytes, Instant createdAt) {}
    public record Listing(List<Item> items, String dateFormat, int maxFileKb, List<String> allowedTypes) {}
    public record Upload(@NotBlank @Size(max = 150) String title, @NotBlank @Size(max = 60) String category,
            @NotNull @Pattern(regexp = "ADMINS|EMPLOYEES") String visibility,
            @NotBlank @Size(max = 200) String filename, @NotBlank @Size(max = 2796204) String base64) {}
    public record Change(@NotBlank @Size(max = 150) String title, @NotBlank @Size(max = 60) String category,
            @NotNull @Pattern(regexp = "ADMINS|EMPLOYEES") String visibility,
            @NotNull @Pattern(regexp = "ACTIVE|ARCHIVED") String status, @NotNull @PositiveOrZero Long version) {}
    public record File(String filename, String mediaType, byte[] bytes) {}

    private static final String ITEMS = """
        SELECT d.id,d.title,d.category,d.visibility,d.status,d.version,f.filename,f.media_type,octet_length(f.content),d.created_at
        FROM company_documents d JOIN private_generated_documents f ON f.tenant_id=d.tenant_id AND f.id=d.document_id
        WHERE d.tenant_id=?""";
    private static final String SHARED = " AND d.visibility='EMPLOYEES' AND d.status='ACTIVE'";

    private final TenantTransactions tenants;
    private final JdbcTemplate jdbc;
    private final AccessService access;
    private final AuditService audit;
    private final SettingsService settings;
    private final GeneratedDocumentStore store;
    public CompanyDocumentService(TenantTransactions tenants, JdbcTemplate jdbc, AccessService access, AuditService audit,
            SettingsService settings, GeneratedDocumentStore store) {
        this.tenants = tenants; this.jdbc = jdbc; this.access = access; this.audit = audit;
        this.settings = settings; this.store = store;
    }

    public Listing list(UUID tenant) {
        return tenants.inTenant(tenant, actor -> {
            requireViewer(tenant);
            return listing(tenant, "");
        });
    }

    /** What an employee sees: active documents shared with employees. */
    public Listing shared(UUID tenant) {
        return tenants.inScopedTenant(tenant, actor -> {
            access.require(tenant, "ess.document.view");
            return listing(tenant, SHARED);
        });
    }

    public Item upload(UUID tenant, Upload input) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(input.base64());
        } catch (IllegalArgumentException e) {
            throw invalid("The file could not be read.");
        }
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "document.manage");
            int maxKb = Integer.parseInt(settings.value(tenant, SettingsService.MAX_FILE_KB));
            if (bytes.length == 0 || bytes.length > maxKb * 1024) throw invalid("Use a file of at most " + maxKb + " KB.");
            String mediaType = mediaType(input.filename(), bytes);
            String type = mediaType.equals("application/pdf") ? "pdf" : mediaType.equals("image/png") ? "png" : "jpg";
            if (!List.of(settings.value(tenant, SettingsService.FILE_TYPES).split(",")).contains(type))
                throw invalid("This company does not allow " + type + " files.");
            UUID file = store.saveCompany(actor, mediaType, input.filename(), bytes);
            UUID id = UUID.randomUUID();
            jdbc.update("INSERT INTO company_documents(id,tenant_id,document_id,title,category,visibility,created_by) VALUES(?,?,?,?,?,?,?)",
                    id, tenant, file, input.title().trim(), input.category().trim(), input.visibility(), actor.userId());
            audit.record(actor, "document.uploaded", id, input.title().trim() + " (" + input.visibility() + ")");
            return item(tenant, id, "");
        });
    }

    public Item update(UUID tenant, UUID id, Change input) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "document.manage");
            item(tenant, id, "");
            if (jdbc.update("""
                    UPDATE company_documents SET title=?,category=?,visibility=?,status=?,version=version+1,updated_at=now()
                    WHERE tenant_id=? AND id=? AND version=?""",
                    input.title().trim(), input.category().trim(), input.visibility(), input.status(), tenant, id, input.version()) != 1)
                throw new ApiException(HttpStatus.CONFLICT, "STALE_RECORD", "Reload the document before saving.");
            audit.record(actor, "document.updated", id, input.title().trim() + " (" + input.visibility() + ", " + input.status() + ")");
            return item(tenant, id, "");
        });
    }

    public File download(UUID tenant, UUID id) {
        return tenants.inTenant(tenant, actor -> {
            requireViewer(tenant);
            return file(tenant, id, "");
        });
    }

    public File downloadShared(UUID tenant, UUID id) {
        return tenants.inScopedTenant(tenant, actor -> {
            access.require(tenant, "ess.document.view");
            return file(tenant, id, SHARED);
        });
    }

    private void requireViewer(UUID tenant) {
        if (!access.has(tenant, "document.manage")) access.require(tenant, "document.view");
    }
    private Listing listing(UUID tenant, String filter) {
        return new Listing(jdbc.query(ITEMS + filter + " ORDER BY d.status,lower(d.category),lower(d.title),d.id", this::map, tenant),
                settings.value(tenant, SettingsService.DATE_FORMAT),
                Integer.parseInt(settings.value(tenant, SettingsService.MAX_FILE_KB)),
                List.of(settings.value(tenant, SettingsService.FILE_TYPES).split(",")));
    }
    private Item item(UUID tenant, UUID id, String filter) {
        var rows = jdbc.query(ITEMS + filter + " AND d.id=?", this::map, tenant, id);
        if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Document unavailable in your authorized scope.");
        return rows.getFirst();
    }
    private File file(UUID tenant, UUID id, String filter) {
        Item item = item(tenant, id, filter);
        UUID file = jdbc.queryForObject("SELECT document_id FROM company_documents WHERE tenant_id=? AND id=?", UUID.class, tenant, id);
        var download = store.download(tenant, file);
        return new File(download.filename(), item.mediaType(), download.bytes());
    }
    private Item map(java.sql.ResultSet r, int n) throws java.sql.SQLException {
        return new Item(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
                r.getLong(6), r.getString(7), r.getString(8), r.getInt(9), r.getTimestamp(10).toInstant());
    }
    /** The content decides the type; the file name must agree with it. */
    private static String mediaType(String filename, byte[] bytes) {
        try {
            String lower = filename.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".pdf")) {
                PdfUploadValidation.validate(filename, bytes);
                return "application/pdf";
            }
            if (!filename.matches("[A-Za-z0-9][A-Za-z0-9 _().-]{0,179}\\.(?i:png|jpg|jpeg)") || filename.contains(".."))
                throw invalid("Use a simple file name ending in .pdf, .png or .jpg.");
            String detected = ImageUploadValidation.mediaType(bytes);
            if (lower.endsWith(".png") != detected.equals("image/png")) throw invalid("The file content does not match its name.");
            return detected;
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        }
    }
    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "DOCUMENT_INVALID", message);
    }
}

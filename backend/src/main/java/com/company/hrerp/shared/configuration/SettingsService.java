package com.company.hrerp.shared.configuration;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Company settings: platform default, overridden per company. Only settings the application really obeys
 * are listed here; a setting that changes nothing does not belong in the list.
 */
@Service
public class SettingsService {
    public enum Type { INTEGER, CHOICE, MULTI }
    public record Definition(String key, String category, String label, String description, Type type, String defaultValue,
            List<String> allowed, Integer min, Integer max) {}
    public record Setting(Definition definition, String value, boolean overridden) {}

    public static final String DATE_FORMAT = "general.date_format";
    public static final String MAX_FILE_KB = "documents.max_file_kb";
    public static final String FILE_TYPES = "documents.allowed_types";
    private static final List<Definition> DEFINITIONS = List.of(
            new Definition(DATE_FORMAT, "General", "Date format",
                    "How dates are shown on the audit log and company documents screens.", Type.CHOICE, "DD MMM YYYY",
                    List.of("DD MMM YYYY", "DD/MM/YYYY", "MM/DD/YYYY", "YYYY-MM-DD"), null, null),
            new Definition(MAX_FILE_KB, "Documents", "Largest upload (KB)",
                    "Largest company document that can be uploaded. The system limit is 2048 KB.", Type.INTEGER, "2048",
                    List.of(), 100, 2048),
            new Definition(FILE_TYPES, "Documents", "Allowed file types",
                    "File types that can be uploaded as company documents.", Type.MULTI, "pdf,png,jpg",
                    List.of("pdf", "png", "jpg"), null, null));

    private final TenantTransactions tenants;
    private final JdbcTemplate jdbc;
    private final AccessService access;
    private final AuditService audit;
    public SettingsService(TenantTransactions tenants, JdbcTemplate jdbc, AccessService access, AuditService audit) {
        this.tenants = tenants; this.jdbc = jdbc; this.access = access; this.audit = audit;
    }

    public List<Setting> list(UUID tenant) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "configuration.manage");
            return load(tenant);
        });
    }

    /** Values by key; a null value goes back to the default. */
    public List<Setting> save(UUID tenant, Map<String, String> values) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "configuration.manage");
            List<String> changed = new ArrayList<>();
            for (var entry : values.entrySet()) {
                Definition definition = definition(entry.getKey());
                String before = value(tenant, definition.key());
                if (entry.getValue() == null) {
                    jdbc.update("DELETE FROM tenant_settings WHERE tenant_id=? AND setting_key=?", tenant, definition.key());
                } else {
                    jdbc.update("""
                        INSERT INTO tenant_settings(tenant_id,setting_key,value,updated_by) VALUES(?,?,?,?)
                        ON CONFLICT(tenant_id,setting_key) DO UPDATE SET value=excluded.value,updated_by=excluded.updated_by,updated_at=now()""",
                            tenant, definition.key(), valid(definition, entry.getValue()), actor.userId());
                }
                String after = value(tenant, definition.key());
                if (!before.equals(after)) changed.add(definition.key() + ": " + before + " -> " + after);
            }
            if (!changed.isEmpty()) audit.record(actor, "configuration.updated", tenant, String.join("; ", changed));
            return load(tenant);
        });
    }

    /** The effective value, for use inside a transaction that is already bound to the company. */
    public String value(UUID tenant, String key) {
        var rows = jdbc.queryForList("SELECT value FROM tenant_settings WHERE tenant_id=? AND setting_key=?", String.class, tenant, key);
        return rows.isEmpty() ? definition(key).defaultValue() : rows.getFirst();
    }

    private List<Setting> load(UUID tenant) {
        Map<String, String> stored = new HashMap<>();
        jdbc.query("SELECT setting_key,value FROM tenant_settings WHERE tenant_id=?",
                r -> { stored.put(r.getString(1), r.getString(2)); }, tenant);
        return DEFINITIONS.stream().map(d -> new Setting(d, stored.getOrDefault(d.key(), d.defaultValue()),
                stored.containsKey(d.key()))).toList();
    }
    private static Definition definition(String key) {
        return DEFINITIONS.stream().filter(d -> d.key().equals(key)).findFirst().orElseThrow(() -> invalid("Unknown setting: " + key));
    }
    private static String valid(Definition d, String value) {
        switch (d.type()) {
            case INTEGER -> {
                try {
                    int number = Integer.parseInt(value.trim());
                    if (number >= d.min() && number <= d.max()) return Integer.toString(number);
                } catch (NumberFormatException ignored) {
                    // reported below
                }
                throw invalid(d.label() + " must be a whole number from " + d.min() + " to " + d.max() + ".");
            }
            case CHOICE -> {
                if (d.allowed().contains(value)) return value;
                throw invalid("Choose " + d.label().toLowerCase(Locale.ROOT) + " from the list.");
            }
            default -> {
                Set<String> chosen = new LinkedHashSet<>(List.of(value.split(",")));
                if (!value.isBlank() && d.allowed().containsAll(chosen))
                    return String.join(",", d.allowed().stream().filter(chosen::contains).toList());
                throw invalid("Choose at least one of " + String.join(", ", d.allowed()) + ".");
            }
        }
    }
    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "SETTING_VALIDATION_FAILED", message);
    }
}

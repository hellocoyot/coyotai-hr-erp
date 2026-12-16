package com.company.hrerp.organization.profile;

import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.document.ImageUploadValidation;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The company's own profile. The company code and the name in the company list belong to the platform
 * administrator (tenants table); everything here belongs to the company.
 */
@Service
public class OrganizationProfileService {
    public record Profile(UUID id, UUID tenantId, String name, String country, String currency, String timeZone, long version,
            String industry, String state, String address, String email, String phone, String website, String defaultLanguage,
            String logoType, String logoBase64) {}
    public record Input(@NotBlank @Size(max = 200) String name, @NotBlank @Size(min = 2, max = 2) String country,
            @NotBlank @Size(min = 3, max = 3) String currency, @NotBlank @Size(max = 100) String timeZone,
            @Size(max = 100) String industry, @Size(max = 100) String state, @Size(max = 500) String address,
            @Email @Size(max = 254) String email, @Pattern(regexp = "^$|^[0-9+() .-]{5,30}$") String phone,
            @Pattern(regexp = "^$|^https?://[^\\s]{3,190}$") String website,
            @NotBlank @Pattern(regexp = "[a-z]{2}(-[A-Z]{2})?") String defaultLanguage, @NotNull @PositiveOrZero Long version) {}
    public record Logo(@NotBlank @Size(max = 273100) String base64, @NotNull @PositiveOrZero Long version) {}
    private static final int MAX_LOGO_BYTES = 204800;

    private final TenantTransactions tenants;
    private final JdbcTemplate jdbc;
    private final AccessService access;
    private final AuditService audit;
    public OrganizationProfileService(TenantTransactions tenants, JdbcTemplate jdbc, AccessService access, AuditService audit) {
        this.tenants = tenants; this.jdbc = jdbc; this.access = access; this.audit = audit;
    }

    public Profile get(UUID tenantId) {
        return tenants.inTenant(tenantId, member -> load(tenantId));
    }

    public Profile update(UUID tenant, Input input) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "organization.manage");
            Profile before = load(tenant);
            String country = input.country().toUpperCase(Locale.ROOT), currency = input.currency().toUpperCase(Locale.ROOT);
            if (!Set.of(Locale.getISOCountries()).contains(country)) throw invalid("Use a two-letter country code, such as IN.");
            if (Currency.getAvailableCurrencies().stream().noneMatch(c -> c.getCurrencyCode().equals(currency)))
                throw invalid("Use a three-letter currency code, such as INR.");
            if (!ZoneId.getAvailableZoneIds().contains(input.timeZone())) throw invalid("Use a time zone name, such as Asia/Kolkata.");
            Object[][] changes = {
                {"name", before.name(), input.name().trim()}, {"country", before.country(), country},
                {"currency", before.currency(), currency}, {"time zone", before.timeZone(), input.timeZone()},
                {"industry", before.industry(), blank(input.industry())}, {"state", before.state(), blank(input.state())},
                {"address", before.address(), blank(input.address())}, {"email", before.email(), blank(input.email())},
                {"phone", before.phone(), blank(input.phone())}, {"website", before.website(), blank(input.website())},
                {"language", before.defaultLanguage(), input.defaultLanguage()}};
            List<String> changed = new ArrayList<>();
            for (Object[] c : changes) if (!Objects.equals(c[1], c[2])) changed.add((String) c[0]);
            updated(jdbc.update("""
                UPDATE organization_profiles SET name=?,country=?,currency=?,time_zone=?,industry=?,state=?,address=?,email=?,
                  phone=?,website=?,default_language=?,version=version+1,updated_at=now() WHERE tenant_id=? AND version=?""",
                    changes[0][2], changes[1][2], changes[2][2], changes[3][2], changes[4][2], changes[5][2], changes[6][2],
                    changes[7][2], changes[8][2], changes[9][2], changes[10][2], tenant, input.version()));
            audit.record(actor, "organization.profile.updated", tenant,
                    changed.isEmpty() ? "no fields changed" : "changed: " + String.join(", ", changed));
            return load(tenant);
        });
    }

    public Profile logo(UUID tenant, Logo input) {
        byte[] bytes;
        String type;
        try {
            bytes = Base64.getDecoder().decode(input.base64());
            if (bytes.length > MAX_LOGO_BYTES) throw invalid("Use a logo of at most 200 KB.");
            type = ImageUploadValidation.mediaType(bytes);
        } catch (IllegalArgumentException e) {
            throw invalid("Use a PNG or JPEG logo of at most 200 KB.");
        }
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "organization.manage");
            updated(jdbc.update("UPDATE organization_profiles SET logo=?,logo_type=?,version=version+1,updated_at=now() WHERE tenant_id=? AND version=?",
                    bytes, type, tenant, input.version()));
            audit.record(actor, "organization.logo.updated", tenant);
            return load(tenant);
        });
    }

    public Profile removeLogo(UUID tenant, long version) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "organization.manage");
            updated(jdbc.update("UPDATE organization_profiles SET logo=NULL,logo_type=NULL,version=version+1,updated_at=now() WHERE tenant_id=? AND version=?",
                    tenant, version));
            audit.record(actor, "organization.logo.removed", tenant);
            return load(tenant);
        });
    }

    private Profile load(UUID tenant) {
        var rows = jdbc.query("SELECT * FROM organization_profiles WHERE tenant_id=?", (r, n) -> {
            byte[] logo = r.getBytes("logo");
            return new Profile(r.getObject("id", UUID.class), tenant, r.getString("name"), r.getString("country"),
                    r.getString("currency"), r.getString("time_zone"), r.getLong("version"), r.getString("industry"),
                    r.getString("state"), r.getString("address"), r.getString("email"), r.getString("phone"),
                    r.getString("website"), r.getString("default_language"), r.getString("logo_type"),
                    logo == null ? null : Base64.getEncoder().encodeToString(logo));
        }, tenant);
        if (rows.isEmpty()) throw new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "Organization profile is not configured.");
        return rows.getFirst();
    }
    private static String blank(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private static void updated(int rows) {
        if (rows != 1) throw new ApiException(HttpStatus.CONFLICT, "STALE_RECORD", "Reload the profile before saving.");
    }
    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "PROFILE_VALIDATION_FAILED", message);
    }
}

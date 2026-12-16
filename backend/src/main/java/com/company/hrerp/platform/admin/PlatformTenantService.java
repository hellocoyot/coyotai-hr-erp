package com.company.hrerp.platform.admin;

import com.company.hrerp.identity.provisioning.LoginProvider;
import com.company.hrerp.identity.provisioning.TemporaryPasswords;
import com.company.hrerp.infrastructure.tenancy.PlatformTransactions;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Creates and manages client companies on behalf of a platform administrator.
 *
 * Creating a company cannot be one transaction (the first administrator's login lives in the sign-in system),
 * so the order is: validate, create the login, then write every database row in ONE all-or-nothing function.
 * If that fails the login is removed again. The temporary password is returned once and never stored or logged.
 */
@Service
public class PlatformTenantService {
    private static final Logger log = LoggerFactory.getLogger(PlatformTenantService.class);
    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());

    private static final String CODE_PATTERN = "[A-Z][A-Z0-9_]{1,39}";
    private static final String CODE_MESSAGE = "must be 2-40 capital letters, digits or underscores, starting with a letter";

    /** adminLogin NEW creates a login (names required); EXISTING makes a person who already signs in the first administrator. */
    public record CreateInput(
            @NotBlank @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code,
            @NotBlank @Size(min = 2, max = 200) String name,
            @NotBlank @Pattern(regexp = "TRIAL|ACTIVE") String status,
            @NotBlank @Pattern(regexp = "[A-Z]{2}") String country,
            @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
            @NotBlank @Size(max = 100) String timeZone,
            @NotBlank @Pattern(regexp = "NEW|EXISTING") String adminLogin,
            @NotBlank @Email @Size(max = 254) String adminEmail,
            @Size(max = 100) String adminFirstName,
            @Size(max = 100) String adminLastName) {}
    public record UpdateInput(
            @NotBlank @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code,
            @NotBlank @Size(min = 2, max = 200) String name,
            @NotBlank @Pattern(regexp = "ACTIVE|TRIAL|SUSPENDED") String status,
            @Size(max = 300) String reason,
            @NotNull Long version) {}
    public record Tenant(UUID id, String code, String name, String status, String deploymentType, long version,
            Instant createdAt, Instant updatedAt, String country, String currency, String timeZone) {}
    public record Event(String action, String detail, String actorName, Instant occurredAt) {}
    public record Detail(Tenant tenant, List<Event> history) {}
    /** temporaryPassword is null when the first administrator already had a login (nothing new was created). */
    public record Created(Tenant tenant, String adminLoginName, String adminDisplayName, String temporaryPassword,
            boolean adminLoginExisted) {}

    private final PlatformTransactions platform;
    private final JdbcTemplate jdbc;
    private final LoginProvider provider;

    public PlatformTenantService(PlatformTransactions platform, JdbcTemplate jdbc, LoginProvider provider) {
        this.platform = platform; this.jdbc = jdbc; this.provider = provider;
    }

    public boolean isPlatformAdmin() { return platform.isPlatformAdmin(); }

    public List<Tenant> list() { return platform.run(() -> query(null)); }

    public Detail get(UUID id) {
        return platform.run(() -> {
            var tenant = query(id).stream().findFirst().orElseThrow(PlatformTenantService::notFound);
            return new Detail(tenant, history(id));
        });
    }

    public Created create(CreateInput in) {
        validate(in);
        boolean existing = in.adminLogin().equals("EXISTING");
        String code = in.code();
        String username = in.adminEmail().trim().toLowerCase(Locale.ROOT);
        String first = blank(in.adminFirstName()), last = blank(in.adminLastName());
        if (!existing && (first.isEmpty() || last.isEmpty())) throw invalid("Enter the first administrator's first and last name.");
        platform.run(() -> {
            if (query(null).stream().anyMatch(t -> t.code().equals(code))) throw codeTaken();
            return null;
        });
        if (!provider.enabled()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LOGIN_PROVIDER_NOT_CONFIGURED",
                "Creating logins is not set up on this server yet. Ask the system administrator.");

        String subject, displayName, password = null;
        if (existing) {
            LoginProvider.ExistingLogin found;
            try {
                found = provider.find(username).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "LOGIN_NOT_FOUND",
                        "No existing login has this email. Choose \"New login\" to create one."));
            } catch (LoginProvider.ProviderException e) {
                log.error("Login provider lookup failed: {}", e.getMessage());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LOGIN_PROVIDER_ERROR",
                        "The sign-in system could not be reached. Nothing was changed. Try again later.");
            }
            if (!found.enabled()) throw loginDisabled();
            subject = found.subject();
            String fromProvider = (blank(found.firstName()) + " " + blank(found.lastName())).trim();
            displayName = !first.isEmpty() && !last.isEmpty() ? first + " " + last : fromProvider.isEmpty() ? username : fromProvider;
        } else {
            password = TemporaryPasswords.generate();
            displayName = first + " " + last;
            try {
                subject = provider.create(new LoginProvider.NewLogin(username, first, last, password));
            } catch (LoginProvider.LoginExistsException e) {
                throw new ApiException(HttpStatus.CONFLICT, "LOGIN_EXISTS",
                        "A login with this email already exists. Choose \"Existing login\" to make that person the first administrator.");
            } catch (LoginProvider.ProviderException e) {
                log.error("Login provider refused creation: {}", e.getMessage());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "LOGIN_PROVIDER_ERROR",
                        "The sign-in system could not create the login. Nothing was changed. Try again later.");
            }
        }
        try {
            String name = displayName, sub = subject;
            Tenant created = platform.run(() -> {
                UUID id = jdbc.queryForObject("SELECT platform_create_tenant(?,?,?,?,?,?,?,?,?,?)", UUID.class,
                        code, in.name().trim(), in.status(), in.country(), in.currency(), in.timeZone(),
                        sub, name, existing, correlation());
                return query(id).getFirst();
            });
            return new Created(created, username, displayName, password, existing);
        } catch (RuntimeException failure) {
            // Only a login created for this company is removed; a person who already had a login keeps it.
            if (!existing) undo(subject);
            // Only the company code can realistically collide; any other duplicate is unexpected and is reported as a failure.
            if (failure instanceof DuplicateKeyException && String.valueOf(failure.getMessage()).contains("tenants_code_key")) throw codeTaken();
            if ("55000".equals(sqlState(failure))) throw loginDisabled();
            if ("23514".equals(sqlState(failure))) throw new ApiException(HttpStatus.CONFLICT, "LOGIN_IS_PLATFORM_ADMIN",
                    "This login belongs to a platform administrator. A platform administrator cannot also administer a company; choose another person.");
            throw failure;
        }
    }

    public Detail update(UUID id, UpdateInput in) {
        return platform.run(() -> {
            Long version;
            try {
                version = jdbc.queryForObject("SELECT platform_update_tenant(?,?,?,?,?,?,?)", Long.class,
                        id, in.code(), in.name().trim(), in.status(), in.reason(), in.version(), correlation());
            } catch (DuplicateKeyException e) {
                if (String.valueOf(e.getMessage()).contains("tenants_code_key")) throw codeTaken();
                throw e;
            } catch (org.springframework.dao.DataAccessException e) {
                String state = sqlState(e);
                if ("P0002".equals(state)) throw notFound();
                if ("22023".equals(state)) throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COMPANY_CHANGE",
                        in.status().equals("SUSPENDED") ? "Give a reason to suspend a company." : "These company details are not valid.");
                throw e;
            }
            if (version == null) throw new ApiException(HttpStatus.CONFLICT, "STALE_RECORD",
                    "This company changed. Reload before saving.");
            return new Detail(query(id).getFirst(), history(id));
        });
    }

    private List<Tenant> query(UUID id) {
        return jdbc.query("SELECT * FROM platform_tenants(?)", (rs, n) -> new Tenant(rs.getObject("id", UUID.class),
                rs.getString("code"), rs.getString("name"), rs.getString("status"), rs.getString("deployment_type"),
                rs.getLong("version"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(),
                rs.getString("country"), rs.getString("currency"), rs.getString("time_zone")), id);
    }
    private List<Event> history(UUID id) {
        return jdbc.query("SELECT * FROM platform_tenant_history(?,50)", (rs, n) -> new Event(rs.getString("action"),
                rs.getString("detail"), rs.getString("actor_name"), rs.getTimestamp("occurred_at").toInstant()), id);
    }

    private static void validate(CreateInput in) {
        if (!COUNTRIES.contains(in.country())) throw invalid("Choose a valid two-letter country code.");
        try { Currency.getInstance(in.currency()); } catch (IllegalArgumentException e) { throw invalid("Choose a valid three-letter currency code."); }
        if (!ZoneId.getAvailableZoneIds().contains(in.timeZone())) throw invalid("Choose a valid time zone, for example Asia/Kolkata.");
    }
    private static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COMPANY", message); }
    private static ApiException loginDisabled() {
        return new ApiException(HttpStatus.CONFLICT, "LOGIN_DISABLED", "This person's login is disabled, so they cannot be made an administrator.");
    }
    private static String blank(String value) { return value == null ? "" : value.trim(); }
    private static ApiException notFound() { return new ApiException(HttpStatus.NOT_FOUND, "COMPANY_NOT_FOUND", "Company not found."); }
    private static ApiException codeTaken() {
        return new ApiException(HttpStatus.CONFLICT, "TENANT_CODE_EXISTS", "A company with this code already exists. Choose another code.");
    }
    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof java.sql.SQLException s && s.getSQLState() != null) return s.getSQLState();
        return "";
    }
    private static UUID correlation() {
        String id = MDC.get("correlationId");
        return id == null ? UUID.randomUUID() : UUID.fromString(id);
    }
    /** Removes the login after a database failure. A login left behind belongs to no company, so it can reach nothing. */
    private void undo(String subject) {
        try { provider.delete(subject); }
        catch (RuntimeException e) { log.error("Could not remove login {} after a failed company creation: {}", subject, e.getMessage()); }
    }
}

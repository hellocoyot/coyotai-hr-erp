package ai.coyot.hr.tenancy.application;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.security.access.AccessDeniedException;

/**
 * Who the current thread is working for. Read when a transaction starts, so set it
 * <em>before</em> the transaction.
 */
public final class TenantContext {

    /**
     * {@code platform} lets the transaction cross company lines. Only the platform module
     * creates such a scope, for platform admins.
     */
    public record Scope(UUID userId, UUID tenantId, Set<Permission> permissions, boolean companyAdmin,
            boolean platform, Map<Permission, Reach> limits) {
        static final Scope NONE = new Scope(null, null);

        public Scope(UUID userId, UUID tenantId, Set<Permission> permissions, boolean companyAdmin,
                boolean platform) {
            this(userId, tenantId, permissions, companyAdmin, platform, Map.of());
        }

        /** Where a permission held only through limited roles reaches; empty means the whole company. */
        public Optional<Reach> limit(Permission permission) {
            return Optional.ofNullable(limits.get(permission));
        }

        public Scope(UUID userId, UUID tenantId, Set<Permission> permissions, boolean companyAdmin) {
            this(userId, tenantId, permissions, companyAdmin, false);
        }

        /** A person and company with no permissions of their own. */
        public Scope(UUID userId, UUID tenantId) {
            this(userId, tenantId, Set.of(), false, false);
        }

        /** Work across all companies, for a platform admin. */
        public static Scope forPlatform(UUID userId) {
            return new Scope(userId, null, Set.of(), false, true);
        }
    }

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Scope current() {
        var scope = CURRENT.get();
        return scope == null ? Scope.NONE : scope;
    }

    public static Scope require(Permission permission) {
        var scope = current();
        if (scope.tenantId() == null || !scope.permissions().contains(permission)) {
            throw new AccessDeniedException("Missing permission " + permission.code());
        }
        return scope;
    }

    public static void set(Scope scope) {
        CURRENT.set(scope);
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static <T> T runAs(Scope scope, Supplier<T> work) {
        var previous = CURRENT.get();
        CURRENT.set(scope);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}

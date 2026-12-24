package ai.coyot.hr.tenancy.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.PermissionLookup;
import ai.coyot.hr.tenancy.application.SupportAccess;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Picks the company for each request, checking membership every time. */
@Configuration
class ActiveCompanyInterceptor implements WebMvcConfigurer, HandlerInterceptor {

    static final String SESSION_KEY = "activeCompanyId";

    private final CompanyService companies;

    private final PermissionLookup permissions;

    private final SupportAccess support;

    private final ModuleInterceptor modules;

    ActiveCompanyInterceptor(CompanyService companies, PermissionLookup permissions, SupportAccess support,
            ModuleInterceptor modules) {
        this.modules = modules;
        this.companies = companies;
        this.permissions = permissions;
        this.support = support;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
        registry.addInterceptor(modules).addPathPatterns("/api/**"); // needs the company chosen above
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        TenantContext.clear();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AppPrincipal user) {
            var viewing = user.platformUser() ? support.activeFor(user.id()) : java.util.Optional.<SupportAccess.ViewAs>empty();
            if (viewing.isPresent()) {
                return viewAs(user, viewing.get(), request, response);
            }
            var mine = companies.companiesOf(user.id());
            var wanted = request.getSession(false) == null ? null
                    : request.getSession(false).getAttribute(SESSION_KEY);
            // The session only says which one is preferred; membership decides.
            var active = mine.stream().filter(c -> c.id().equals(wanted)).findFirst()
                    .or(() -> mine.stream().findFirst());
            var scope = new TenantContext.Scope(user.id(), active.map(CompanyService.MyCompany::id).orElse(null));
            TenantContext.set(scope);
            if (scope.tenantId() != null) {
                var granted = permissions.grantedTo(user.id());
                TenantContext.set(new TenantContext.Scope(user.id(), scope.tenantId(), granted.permissions(),
                        granted.companyAdmin(), false, granted.limits()));
            }
        }
        return true;
    }

    /** Support looks inside a company, with every view permission and no way to change anything. */
    private boolean viewAs(AppPrincipal user, SupportAccess.ViewAs viewing, HttpServletRequest request,
            HttpServletResponse response) {
        var path = request.getRequestURI();
        var safe = List.of("GET", "HEAD", "OPTIONS").contains(request.getMethod());
        if (!safe && !path.startsWith("/api/platform/") && !path.equals("/api/v1/auth/logout")) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/problem+json");
            try {
                response.getWriter().write("{\"status\":403,\"code\":\"view-as.read-only\"}");
            } catch (java.io.IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
            return false;
        }
        TenantContext.set(new TenantContext.Scope(user.id(), viewing.companyId(),
                java.util.EnumSet.allOf(Permission.class), false));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception error) {
        TenantContext.clear();
    }
}

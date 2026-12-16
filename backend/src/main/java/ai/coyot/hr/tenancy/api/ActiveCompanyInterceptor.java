package ai.coyot.hr.tenancy.api;

import ai.coyot.hr.identity.application.AppPrincipal;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.PermissionLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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

    ActiveCompanyInterceptor(CompanyService companies, PermissionLookup permissions) {
        this.companies = companies;
        this.permissions = permissions;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        TenantContext.clear();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AppPrincipal user) {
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
                        granted.companyAdmin()));
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception error) {
        TenantContext.clear();
    }
}

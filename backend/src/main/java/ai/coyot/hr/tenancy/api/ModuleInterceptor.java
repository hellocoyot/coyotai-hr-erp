package ai.coyot.hr.tenancy.api;

import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.ModuleOffException;
import ai.coyot.hr.tenancy.application.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Refuses requests to a module that is off for the company. Runs after the company is chosen, and in addition to the
 * permission checks. It looks at the path the controller declares, so other spellings of an address change nothing.
 */
@Component
class ModuleInterceptor implements HandlerInterceptor {

    private final ModuleLookup modules;

    ModuleInterceptor(ModuleLookup modules) {
        this.modules = modules;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var company = TenantContext.current().tenantId();
        var pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (company == null || pattern == null) {
            return true; // without a company there is nothing to reach: the services refuse
        }
        ModulePaths.needOf(pattern.toString()).filter(need -> !need.groups().isEmpty()).ifPresent(need -> {
            if (!need.metBy(modules.enabledFor(company))) {
                throw new ModuleOffException();
            }
        });
        return true;
    }
}

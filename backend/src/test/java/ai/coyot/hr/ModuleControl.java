package ai.coyot.hr;

import ai.coyot.hr.platform.application.PlatformCompanyService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/** Switches modules for a company in tests, the way the platform admin's screen does. */
final class ModuleControl {

    private ModuleControl() {
    }

    /** Everything on except these. */
    static void off(PlatformCompanyService platform, UUID company, String... modules) {
        var wanted = new LinkedHashSet<>(platform.moduleCodes(null));
        List.of(modules).forEach(wanted::remove);
        var now = platform.detail(null, company).company();
        platform.update(null, company, now.name(), now.planId(), now.employeeLimit(), wanted, now.version());
    }

    static void allOn(PlatformCompanyService platform, UUID company) {
        off(platform, company);
    }
}

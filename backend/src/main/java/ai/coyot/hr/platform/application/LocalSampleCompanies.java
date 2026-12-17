package ai.coyot.hr.platform.application;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Two made-up companies for the sample admin, on a developer's computer only. */
@Component
@Profile("local")
class LocalSampleCompanies {

    private final CompanyService companies;
    private final UserDirectory users;
    private final AppProperties app;

    LocalSampleCompanies(CompanyService companies, UserDirectory users,
            AppProperties app) {
        this.companies = companies;
        this.users = users;
        this.app = app;
    }

    @EventListener(ApplicationReadyEvent.class)
    void create() {
        users.findId(app.bootstrapAdminEmail())
                .filter(adminId -> companies.companiesOf(adminId).isEmpty())
                .ifPresent(adminId -> {
                    for (var name : new String[] {"Sample Clinic", "Sample Traders"}) {
                        var id = companies.createCompany(name, adminId);
                        companies.addMember(id, adminId, true, adminId);
                    }
                });
    }
}

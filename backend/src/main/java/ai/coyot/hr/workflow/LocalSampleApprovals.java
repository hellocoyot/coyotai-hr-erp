package ai.coyot.hr.workflow;

import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.tenancy.application.CompanyService;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** One sample request waiting for the sample admins, on a developer's computer only. */
@Component
@Profile("local")
class LocalSampleApprovals {

    private final CompanyService companies;
    private final UserDirectory users;
    private final Approvals approvals;

    LocalSampleApprovals(CompanyService companies, UserDirectory users, Approvals approvals) {
        this.companies = companies;
        this.users = users;
        this.approvals = approvals;
    }

    @EventListener(ApplicationReadyEvent.class)
    void sample() {
        users.findId("arun@example.test").ifPresent(arun -> {
            for (var company : companies.companiesOf(arun)) {
                TenantContext.runAs(new TenantContext.Scope(arun, company.id(), Set.<Permission>of(), false), () -> {
                    if (approvals.mine(0, 1).total() == 0) {
                        approvals.submit(new Approvals.Submission("general.request",
                                "Replace the waiting room chairs",
                                "Three chairs in the waiting room are broken. Please approve buying new ones.", null,
                                Map.of()));
                    }
                    return null;
                });
            }
        });
    }
}

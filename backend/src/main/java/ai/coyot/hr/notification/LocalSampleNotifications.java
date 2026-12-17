package ai.coyot.hr.notification;

import ai.coyot.hr.config.AppProperties;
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
import org.springframework.transaction.support.TransactionTemplate;

/** A welcome message for the sample admin in each sample company, on a developer's computer only. */
@Component
@Profile("local")
class LocalSampleNotifications {

    private final CompanyService companies;
    private final UserDirectory users;
    private final Notifications notifications;
    private final TransactionTemplate transaction;
    private final AppProperties app;

    LocalSampleNotifications(CompanyService companies, UserDirectory users, Notifications notifications,
            TransactionTemplate transaction, AppProperties app) {
        this.companies = companies;
        this.users = users;
        this.notifications = notifications;
        this.transaction = transaction;
        this.app = app;
    }

    @EventListener(ApplicationReadyEvent.class)
    void welcome() {
        users.findId(app.bootstrapAdminEmail()).ifPresent(adminId -> {
            for (var company : companies.companiesOf(adminId)) {
                TenantContext.runAs(new TenantContext.Scope(adminId, company.id(), Set.<Permission>of(), false), () -> {
                    if (notifications.unreadCount() == 0 && notifications.mine(false, 0, 1).total() == 0) {
                        transaction.executeWithoutResult(tx -> notifications.send(new Notice(adminId,
                                "general.message", Map.of("title", "Welcome to " + app.name(),
                                        "message", "This is how messages from your company arrive. Click the bell any time."),
                                "/")));
                    }
                    return null;
                });
            }
        });
    }
}

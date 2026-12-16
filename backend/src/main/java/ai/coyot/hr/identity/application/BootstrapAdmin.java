package ai.coyot.hr.identity.application;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Invites the first platform admin when there is none. */
@Component
class BootstrapAdmin implements ApplicationRunner {

    private final UserRepository users;
    private final AccountService accounts;
    private final AppProperties app;

    BootstrapAdmin(UserRepository users, AccountService accounts, AppProperties app) {
        this.users = users;
        this.accounts = accounts;
        this.app = app;
    }

    @Override
    public void run(ApplicationArguments args) {
        var email = app.bootstrapAdminEmail();
        if (email != null && !email.isBlank() && !users.existsByPlatformAdminTrue()) {
            accounts.invite(email, "Platform admin", true);
        }
    }
}

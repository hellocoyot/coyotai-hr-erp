package ai.coyot.hr.platform.application;

import ai.coyot.hr.identity.application.AccountService;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.identity.domain.PlatformRole;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The people who work in the platform area: platform admins and support. */
@Service
public class PlatformTeamService {

    private final AccountService accounts;
    private final UserDirectory directory;
    private final PlatformLog log;
    private final TransactionTemplate transaction;

    PlatformTeamService(AccountService accounts, UserDirectory directory, PlatformLog log,
            TransactionTemplate transaction) {
        this.accounts = accounts;
        this.directory = directory;
        this.log = log;
        this.transaction = transaction;
    }

    public List<UserDirectory.PlatformPerson> list() {
        return directory.platformPeople();
    }

    public UUID add(UUID admin, String email, String fullName, PlatformRole role) {
        var id = accounts.grantPlatformRole(email, fullName, role);
        record(admin, "team.added", email.strip().toLowerCase() + " as " + label(role));
        return id;
    }

    public void change(UUID admin, UUID id, PlatformRole role) {
        var email = emailOf(id);
        accounts.changePlatformRole(admin, id, role);
        record(admin, "team.changed", email + " to " + label(role));
    }

    public void remove(UUID admin, UUID id) {
        var email = emailOf(id);
        accounts.changePlatformRole(admin, id, null);
        record(admin, "team.removed", email);
    }

    private String emailOf(UUID id) {
        return directory.platformPeople().stream().filter(person -> person.id().equals(id))
                .map(UserDirectory.PlatformPerson::email).findFirst().orElse(id.toString());
    }

    private static String label(PlatformRole role) {
        return role == PlatformRole.ADMIN ? "platform admin" : "support";
    }

    private void record(UUID admin, String action, String detail) {
        asPlatform(admin, () -> transaction.execute(tx -> {
            log.record(admin, action, null, detail, null);
            return null;
        }));
    }

    private <T> T asPlatform(UUID admin, Supplier<T> work) {
        return TenantContext.runAs(TenantContext.Scope.forPlatform(admin), work);
    }
}

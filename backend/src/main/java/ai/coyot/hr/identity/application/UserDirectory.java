package ai.coyot.hr.identity.application;

import ai.coyot.hr.identity.domain.PlatformRole;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may know about people. */
@Service
@Transactional
public class UserDirectory {

    public record Person(String email, String fullName) {
    }

    private final UserRepository users;
    private final AccountService accounts;

    UserDirectory(UserRepository users, AccountService accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    @Transactional(readOnly = true)
    public Map<UUID, Person> byId(Collection<UUID> ids) {
        return users.findAllById(ids).stream().collect(Collectors.toMap(
                User::getId, user -> new Person(user.getEmail(), user.getFullName())));
    }

    public record PlatformPerson(UUID id, String email, String fullName, PlatformRole role, String status) {
    }

    @Transactional(readOnly = true)
    public java.util.List<PlatformPerson> platformPeople() {
        return users.findByPlatformAdminTrueOrPlatformSupportTrueOrderByEmail().stream()
                .map(user -> new PlatformPerson(user.getId(), user.getEmail(), user.getFullName(),
                        user.getPlatformRole(), user.getStatus().name()))
                .toList();
    }

    /** The existing person with this email, or a new invitation. */
    public UUID findOrInvite(String email, String fullName) {
        return users.findByEmail(AccountService.normalise(email))
                .map(User::getId)
                .orElseGet(() -> accounts.invite(email, fullName, false));
    }

    /** Where each of these people stands: invited (no password yet), active or suspended. */
    @Transactional(readOnly = true)
    public Map<UUID, ai.coyot.hr.identity.domain.UserStatus> statuses(Collection<UUID> ids) {
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getStatus));
    }

    /** A fresh invitation link for someone who has not set a password yet. */
    public void resendInvitation(UUID userId) {
        accounts.resendInvite(userId);
    }

    public java.util.Optional<UUID> findId(String email) {
        return users.findByEmail(AccountService.normalise(email)).map(User::getId);
    }
}

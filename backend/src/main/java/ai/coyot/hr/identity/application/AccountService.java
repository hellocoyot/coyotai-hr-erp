package ai.coyot.hr.identity.application;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.identity.domain.PasswordPolicy;
import ai.coyot.hr.identity.domain.PlatformRole;
import ai.coyot.hr.identity.domain.TokenPurpose;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.domain.UserStatus;
import ai.coyot.hr.identity.domain.UserToken;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import ai.coyot.hr.identity.infrastructure.UserTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Invitations and passwords. */
@Service
@Transactional
public class AccountService {

    private static final Duration RESET_EMAIL_GAP = Duration.ofMinutes(2);

    private final UserRepository users;
    private final UserTokenRepository tokens;
    private final PasswordPolicy policy;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher events;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;
    private final AppProperties app;
    private final Clock clock;

    AccountService(UserRepository users, UserTokenRepository tokens, PasswordPolicy policy, PasswordEncoder encoder,
            ApplicationEventPublisher events, FindByIndexNameSessionRepository<? extends Session> sessions,
            AppProperties app, Clock clock) {
        this.users = users;
        this.tokens = tokens;
        this.policy = policy;
        this.encoder = encoder;
        this.events = events;
        this.sessions = sessions;
        this.app = app;
        this.clock = clock;
    }

    public static String normalise(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    /** Invites a new person, or sends a fresh link to someone who has not accepted yet. */
    public UUID invite(String email, String fullName, boolean platformAdmin) {
        var address = normalise(email);
        var user = users.findByEmail(address).orElseGet(() ->
                users.saveAndFlush(User.invited(address, fullName.strip(), platformAdmin, clock.instant())));
        if (user.getStatus() != UserStatus.INVITED) {
            throw new AccountException("user.exists");
        }
        sendLink(user, TokenPurpose.INVITE, AccountMail.Kind.INVITE);
        return user.getId();
    }

    /** Sends a fresh invitation link to someone who has not set a password yet (the old link stops working). */
    public void resendInvite(UUID userId) {
        var user = users.findById(userId).orElseThrow(() -> new AccountException("user.missing"));
        if (user.getStatus() != UserStatus.INVITED) {
            throw new AccountException("user.exists");
        }
        sendLink(user, TokenPurpose.INVITE, AccountMail.Kind.INVITE);
    }

    /**
     * Gives someone platform access. A new person is invited by email; an existing person simply gains the
     * role (and is signed out, so the new role applies when they sign in again).
     */
    public UUID grantPlatformRole(String email, String fullName, PlatformRole role) {
        var address = normalise(email);
        var existing = users.findByEmail(address);
        if (existing.isPresent() && existing.get().getPlatformRole() != null) {
            throw new AccountException("user.exists");
        }
        var user = existing.orElseGet(() ->
                users.saveAndFlush(User.invited(address, fullName.strip(), role, clock.instant())));
        user.setPlatformRole(role, clock.instant());
        if (user.getStatus() == UserStatus.INVITED) {
            sendLink(user, TokenPurpose.INVITE, AccountMail.Kind.INVITE);
        }
        endSessions(user.getId());
        return user.getId();
    }

    /** Changes someone's platform role; null takes platform access away. People cannot change their own. */
    public void changePlatformRole(UUID actor, UUID id, PlatformRole role) {
        if (actor.equals(id)) {
            throw new AccountException("platform.self");
        }
        var user = users.findById(id).filter(found -> found.getPlatformRole() != null)
                .orElseThrow(() -> new AccountException("user.missing"));
        user.setPlatformRole(role, clock.instant());
        endSessions(id);
    }

    private void endSessions(UUID userId) {
        sessions.findByPrincipalName(userId.toString()).keySet().forEach(sessions::deleteById);
    }

    /** Does nothing, silently, for unknown or suspended addresses. */
    public void forgotPassword(String email) {
        users.findByEmail(normalise(email))
                .filter(user -> user.getStatus() != UserStatus.SUSPENDED)
                .ifPresent(user -> {
                    var purpose = user.getStatus() == UserStatus.INVITED ? TokenPurpose.INVITE : TokenPurpose.RESET;
                    var recently = clock.instant().minus(RESET_EMAIL_GAP);
                    if (!tokens.existsByUserIdAndPurposeAndCreatedAtAfter(user.getId(), purpose, recently)) {
                        sendLink(user, purpose, AccountMail.Kind.valueOf(purpose.name()));
                    }
                });
    }

    public void setPassword(String secret, String password) {
        var now = clock.instant();
        var token = tokens.findForUse(Tokens.hash(secret))
                .filter(found -> found.isUsable(now))
                .orElseThrow(() -> new AccountException("link.invalid"));
        var user = users.findById(token.getUserId()).orElseThrow();
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AccountException("link.invalid");
        }
        policy.check(password, user.getEmail()).ifPresent(problem -> {
            throw new AccountException("password." + problem.name().toLowerCase(Locale.ROOT));
        });
        user.setPassword(encoder.encode(password), now);
        token.use(now);
        tokens.retireAll(user.getId(), now);
        sessions.findByPrincipalName(user.getId().toString()).keySet().forEach(sessions::deleteById);
    }

    private void sendLink(User user, TokenPurpose purpose, AccountMail.Kind kind) {
        var now = clock.instant();
        tokens.retireAll(user.getId(), now);
        var secret = Tokens.newSecret();
        tokens.save(new UserToken(user.getId(), purpose, Tokens.hash(secret), now));
        // The secret sits after "#", which browsers never send to a server, so it stays out of logs.
        events.publishEvent(new AccountMail(kind, user.getEmail(), user.getFullName(),
                app.baseUrl() + "/set-password#token=" + secret));
    }
}

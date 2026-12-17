package ai.coyot.hr.identity.application;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.identity.domain.LoginEvent;
import ai.coyot.hr.identity.domain.LoginOutcome;
import ai.coyot.hr.identity.domain.User;
import ai.coyot.hr.identity.domain.UserStatus;
import ai.coyot.hr.identity.infrastructure.LoginEventRepository;
import ai.coyot.hr.identity.infrastructure.UserRepository;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginService {

    public record SignIn(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LoginOutcome outcome,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant at,
            String ipAddress,
            String userAgent) {
    }

    private final UserRepository users;
    private final LoginEventRepository history;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher events;
    private final AppProperties app;
    private final Clock clock;
    private final String dummyHash;

    LoginService(UserRepository users, LoginEventRepository history, PasswordEncoder encoder,
            ApplicationEventPublisher events, AppProperties app, Clock clock) {
        this.users = users;
        this.history = history;
        this.encoder = encoder;
        this.events = events;
        this.app = app;
        this.clock = clock;
        this.dummyHash = encoder.encode(Tokens.newSecret());
    }

    /**
     * Returns empty for every kind of failure. It must not throw on failure, or the attempt
     * count would be rolled back.
     */
    @Transactional
    public Optional<AppPrincipal> login(String email, String password, String ipAddress, String userAgent) {
        var address = AccountService.normalise(email);
        var user = users.findForLogin(address).orElse(null);
        // Always do one hash check, so timing does not reveal whether the email exists.
        boolean matches = encoder.matches(password,
                user == null || user.getPasswordHash() == null ? dummyHash : user.getPasswordHash());
        var now = clock.instant();
        LoginOutcome outcome;
        if (user == null) {
            outcome = LoginOutcome.UNKNOWN_EMAIL;
        } else if (user.getStatus() != UserStatus.ACTIVE) {
            outcome = LoginOutcome.NOT_ACTIVE;
        } else if (user.isLocked(now)) {
            outcome = LoginOutcome.LOCKED;
        } else if (!matches) {
            outcome = LoginOutcome.WRONG_PASSWORD;
            if (user.recordFailedAttempt(now)) {
                events.publishEvent(new AccountMail(AccountMail.Kind.LOCKED, user.getEmail(), user.getFullName(),
                        app.baseUrl() + "/forgot-password"));
            }
        } else {
            outcome = LoginOutcome.SUCCESS;
            user.recordSuccessfulLogin(now);
        }
        history.save(new LoginEvent(user == null ? null : user.getId(), address, outcome, ipAddress, userAgent, now));
        return outcome == LoginOutcome.SUCCESS ? Optional.of(principal(user)) : Optional.empty();
    }

    @Transactional(readOnly = true)
    public List<SignIn> recentSignIns(UUID userId) {
        return history.findTop10ByUserIdOrderByOccurredAtDesc(userId).stream()
                .map(e -> new SignIn(e.getOutcome(), e.getOccurredAt(), e.getIpAddress(), e.getUserAgent()))
                .toList();
    }

    private static AppPrincipal principal(User user) {
        return new AppPrincipal(user.getId(), user.getEmail(), user.getFullName(), user.isPlatformAdmin(),
                user.isPlatformSupport());
    }
}

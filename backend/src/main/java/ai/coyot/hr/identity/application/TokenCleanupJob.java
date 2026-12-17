package ai.coyot.hr.identity.application;

import ai.coyot.hr.identity.infrastructure.UserTokenRepository;
import ai.coyot.hr.jobs.Job;
import ai.coyot.hr.jobs.JobContext;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Removes sign-in, invitation and reset links that expired more than 30 days ago. */
@Component
class TokenCleanupJob implements Job {

    private final UserTokenRepository tokens;
    private final TransactionTemplate transaction;
    private final Clock clock;

    TokenCleanupJob(UserTokenRepository tokens, TransactionTemplate transaction, Clock clock) {
        this.tokens = tokens;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "identity.token-cleanup";
    }

    @Override
    public String description() {
        return "Removes invitation and password-reset links that expired more than 30 days ago.";
    }

    @Override
    public String cron() {
        return "0 10 2 * * *";
    }

    @Override
    public void run(JobContext context) {
        var removed = transaction.execute(tx -> tokens.deleteExpiredBefore(clock.instant().minus(Duration.ofDays(30))));
        context.note("Removed " + removed + " expired links");
    }
}

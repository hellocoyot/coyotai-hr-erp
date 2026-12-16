package ai.coyot.hr.identity;

import static ai.coyot.hr.identity.domain.PasswordPolicy.Problem.COMMON;
import static ai.coyot.hr.identity.domain.PasswordPolicy.Problem.CONTAINS_PERSONAL_WORD;
import static ai.coyot.hr.identity.domain.PasswordPolicy.Problem.TOO_LONG;
import static ai.coyot.hr.identity.domain.PasswordPolicy.Problem.TOO_SHORT;
import static org.assertj.core.api.Assertions.assertThat;

import ai.coyot.hr.identity.domain.PasswordPolicy;
import ai.coyot.hr.identity.domain.User;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AccountRulesTest {

    static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void passwordRules() {
        var policy = new PasswordPolicy(Set.of("password123"), "Jolimate");
        var email = "meera@example.test";
        assertThat(policy.check("abc1234", email)).contains(TOO_SHORT);
        assertThat(policy.check("a".repeat(129), email)).contains(TOO_LONG);
        assertThat(policy.check("PassWord123", email)).contains(COMMON);
        assertThat(policy.check("meera-2026-ok", email)).contains(CONTAINS_PERSONAL_WORD);
        assertThat(policy.check("jolimate-rocks", email)).contains(CONTAINS_PERSONAL_WORD);
        assertThat(policy.check("quiet-river-stone", email)).isEmpty();
    }

    @Test
    void lockLastsFifteenMinutesAndTheCountStartsAgain() {
        var user = User.invited("a@example.test", "A", false, NOW);
        for (int i = 0; i < 4; i++) {
            assertThat(user.recordFailedAttempt(NOW)).isFalse();
        }
        assertThat(user.recordFailedAttempt(NOW)).isTrue();
        assertThat(user.isLocked(NOW.plus(Duration.ofMinutes(14)))).isTrue();
        var later = NOW.plus(Duration.ofMinutes(15));
        assertThat(user.isLocked(later)).isFalse();
        assertThat(user.recordFailedAttempt(later)).isFalse();
    }
}

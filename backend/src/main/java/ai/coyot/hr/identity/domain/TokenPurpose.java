package ai.coyot.hr.identity.domain;

import java.time.Duration;

public enum TokenPurpose {
    INVITE(Duration.ofDays(7)),
    RESET(Duration.ofHours(1));

    private final Duration validFor;

    TokenPurpose(Duration validFor) {
        this.validFor = validFor;
    }

    public Duration validFor() {
        return validFor;
    }
}

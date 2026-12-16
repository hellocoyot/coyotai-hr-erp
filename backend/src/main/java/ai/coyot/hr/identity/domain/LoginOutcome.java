package ai.coyot.hr.identity.domain;

public enum LoginOutcome {
    SUCCESS, WRONG_PASSWORD, LOCKED, NOT_ACTIVE, UNKNOWN_EMAIL
}

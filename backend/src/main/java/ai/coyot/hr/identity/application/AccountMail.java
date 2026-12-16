package ai.coyot.hr.identity.application;

/** An email to send once the database change is saved. */
record AccountMail(Kind kind, String email, String fullName, String link) {

    enum Kind {
        INVITE, RESET, LOCKED
    }
}

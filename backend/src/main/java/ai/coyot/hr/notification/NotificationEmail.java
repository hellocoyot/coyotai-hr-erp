package ai.coyot.hr.notification;

/** Sent after the transaction that created the message has committed. */
record NotificationEmail(String to, String subject, String text) {
}

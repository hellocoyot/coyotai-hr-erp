package ai.coyot.hr.notification;

import java.util.List;

/**
 * A kind of message a module can send. A module makes one of these a Spring bean to register it. The wording
 * uses {placeholders}; a company admin may replace it.
 *
 * @param code         for example {@code approval.requested}
 * @param label        what people see in their notification settings
 * @param placeholders the {names} the wording may use
 * @param emailByDefault whether people get an email too until they choose otherwise (in-app is always on)
 */
public record NotificationType(String code, String label, String defaultSubject, String defaultBody,
        List<String> placeholders, boolean emailByDefault) {

    /** A kind that is sent by email as well as in-app until a person chooses otherwise. */
    public NotificationType(String code, String label, String defaultSubject, String defaultBody,
            List<String> placeholders) {
        this(code, label, defaultSubject, defaultBody, placeholders, true);
    }

    /** The subject and body of one wording. */
    record Wording(String subject, String body) {
    }
}

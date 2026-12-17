package ai.coyot.hr.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class NotificationEmailSender {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationEmailSender.class);

    private final MailService mail;

    NotificationEmailSender(MailService mail) {
        this.mail = mail;
    }

    @Async
    @TransactionalEventListener
    void send(NotificationEmail email) {
        try {
            mail.send(email.to(), email.subject(), email.text());
        } catch (RuntimeException e) {
            // A mail problem must never undo or hide the in-app message.
            LOG.warn("A notification email could not be sent", e);
        }
    }
}

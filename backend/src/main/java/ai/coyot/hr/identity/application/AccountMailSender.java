package ai.coyot.hr.identity.application;

import ai.coyot.hr.config.AppProperties;
import ai.coyot.hr.notification.MailService;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends in the background, so response times do not reveal whether an email exists. */
@Component
class AccountMailSender {

    private final MailService mail;
    private final MessageSource messages;
    private final AppProperties app;

    AccountMailSender(MailService mail, MessageSource messages, AppProperties app) {
        this.mail = mail;
        this.messages = messages;
        this.app = app;
    }

    @Async
    @TransactionalEventListener
    void send(AccountMail event) {
        var key = "mail." + event.kind().name().toLowerCase(Locale.ROOT);
        Object[] args = {app.name(), event.fullName(), event.link()};
        mail.send(event.email(),
                messages.getMessage(key + ".subject", args, Locale.ENGLISH),
                messages.getMessage(key + ".text", args, Locale.ENGLISH));
    }
}

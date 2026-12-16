package ai.coyot.hr.notification;

import ai.coyot.hr.config.AppProperties;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Sends plain-text email. The full notification engine arrives in step 0.8. */
@Service
public class MailService {

    private final JavaMailSender sender;
    private final AppProperties app;

    MailService(JavaMailSender sender, AppProperties app) {
        this.sender = sender;
        this.app = app;
    }

    public void send(String to, String subject, String text) {
        var message = new SimpleMailMessage();
        message.setFrom(app.mailFrom());
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        sender.send(message);
    }
}

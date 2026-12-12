package com.company.hrerp.shared.notification;

import jakarta.mail.internet.InternetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.*;
import org.springframework.stereotype.Service;

/** SMTP acceptance is not a claim of inbox delivery. Ambiguous sends are never automatically retried. */
@Service
public class EmailTransport {
    public record Result(String state,String error) {}
    private final ObjectProvider<JavaMailSender> senders;private final boolean enabled,insecureLocal;private final String from;
    public EmailTransport(ObjectProvider<JavaMailSender> senders,@Value("${erp.mail.enabled:false}") boolean enabled,@Value("${erp.mail.from:}") String from,@Value("${erp.mail.allow-insecure-local:false}") boolean insecureLocal){this.senders=senders;this.enabled=enabled;this.from=from;this.insecureLocal=insecureLocal;}
    public Result send(String messageId,String recipient,String subject,String body){
        JavaMailSender sender=senders.getIfAvailable();if(!enabled||sender==null||from.isBlank())return new Result("FAILED","MAIL_TRANSPORT_NOT_CONFIGURED");
        if(!(sender instanceof JavaMailSenderImpl smtp))return new Result("FAILED","MAIL_TRANSPORT_UNVERIFIED");
        boolean local=insecureLocal&&Set.of("127.0.0.1","localhost","::1","mailpit").contains(smtp.getHost());
        if(!local&&(!Boolean.parseBoolean(smtp.getJavaMailProperties().getProperty("mail.smtp.starttls.enable","false"))||!Boolean.parseBoolean(smtp.getJavaMailProperties().getProperty("mail.smtp.starttls.required","false"))))return new Result("FAILED","MAIL_TLS_REQUIRED");
        try{
            if(subject.contains("\r")||subject.contains("\n")||from.contains("\r")||from.contains("\n")||recipient.contains("\r")||recipient.contains("\n"))return new Result("FAILED","MAIL_ADDRESS_INVALID");
            var origin=new InternetAddress(from,true);origin.validate();var destination=new InternetAddress(recipient,true);destination.validate();
            var mime=sender.createMimeMessage();var helper=new MimeMessageHelper(mime,StandardCharsets.UTF_8.name());helper.setFrom(origin);helper.setTo(destination);helper.setSubject(subject);helper.setText(body,false);mime.setHeader("Message-ID","<"+messageId+"@hrerp.local>");
            sender.send(mime);return new Result("SMTP_ACCEPTED",null);
        }catch(jakarta.mail.MessagingException ex){return new Result("FAILED","MAIL_CONTENT_INVALID");}
        catch(org.springframework.mail.MailException ex){return new Result("UNCERTAIN","SMTP_OUTCOME_UNCERTAIN");}
    }
}

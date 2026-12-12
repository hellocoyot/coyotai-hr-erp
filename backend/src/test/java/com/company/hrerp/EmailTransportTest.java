package com.company.hrerp;
import com.company.hrerp.shared.notification.EmailTransport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mail.javamail.*;
import static org.assertj.core.api.Assertions.*;
class EmailTransportTest {
    @Test void missingTransportFailsBeforeSending(){var beans=new StaticListableBeanFactory();var result=new EmailTransport(beans.getBeanProvider(JavaMailSender.class),false,"",false).send("test","recipient@example.test","Subject","Body");assertThat(result.state()).isEqualTo("FAILED");assertThat(result.error()).isEqualTo("MAIL_TRANSPORT_NOT_CONFIGURED");}
    @Test void insecureRemoteSmtpIsRejectedBeforeConnecting(){var sender=new JavaMailSenderImpl();sender.setHost("smtp.example.test");var beans=new StaticListableBeanFactory();beans.addBean("mail",sender);var result=new EmailTransport(beans.getBeanProvider(JavaMailSender.class),true,"sender@example.test",true).send("test","recipient@example.test","Subject","Body");assertThat(result.state()).isEqualTo("FAILED");assertThat(result.error()).isEqualTo("MAIL_TLS_REQUIRED");}
}

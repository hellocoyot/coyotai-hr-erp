package ai.coyot.hr.notification;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The kinds of message the engine itself knows. Other modules register their own the same way. */
@Configuration
class NotificationTypes {

    @Bean
    NotificationType generalMessage() {
        return new NotificationType("general.message", "General messages from your company",
                "{title}", "{message}", List.of("title", "message"));
    }
}

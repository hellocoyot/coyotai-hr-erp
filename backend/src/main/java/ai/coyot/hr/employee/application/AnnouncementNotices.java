package ai.coyot.hr.employee.application;

import ai.coyot.hr.notification.NotificationType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The messages people get when HR posts an announcement: in-app, or in-app plus email when HR ticks "also email". */
@Configuration
class AnnouncementNotices {

    @Bean
    NotificationType announcementPosted() {
        return new NotificationType("announcement.posted", "A new company announcement",
                "New announcement: {title}", "HR posted a new announcement: {title}. Open Announcements to read it.",
                List.of("title"), false);
    }

    @Bean
    NotificationType announcementPostedByEmail() {
        return new NotificationType("announcement.posted.email", "A new company announcement (also by email)",
                "New announcement: {title}", "HR posted a new announcement: {title}. Open Announcements to read it.",
                List.of("title"), true);
    }
}

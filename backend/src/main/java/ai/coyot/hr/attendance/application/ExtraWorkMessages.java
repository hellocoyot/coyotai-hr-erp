package ai.coyot.hr.attendance.application;

import ai.coyot.hr.notification.NotificationType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The wordings about extra work and about people without a shift. */
@Configuration
class ExtraWorkMessages {

    private static final List<String> WORDS = List.of("work", "time", "reason", "asker", "answer");

    @Bean
    NotificationType extraWorkAsked() {
        return new NotificationType("attendance.extra-asked", "I am asked to do extra work",
                "You are asked to work extra: {time}",
                "{asker} asks you for {work} on {time}. Reason: {reason}. {answer}", WORDS);
    }

    @Bean
    NotificationType extraWorkChanged() {
        return new NotificationType("attendance.extra-changed", "Extra work I was asked to do is changed",
                "Your extra work is changed: {time}",
                "{asker} changed the request for {work}. It is now {time}. Reason: {reason}. {answer}", WORDS);
    }

    @Bean
    NotificationType extraWorkCancelled() {
        return new NotificationType("attendance.extra-cancelled", "Extra work is cancelled",
                "Extra work is cancelled: {time}",
                "The request for {work} on {time} is cancelled. {reason}", List.of("work", "time", "reason", "name"));
    }

    @Bean
    NotificationType extraWorkAnswered() {
        return new NotificationType("attendance.extra-answered", "Somebody answered my request for extra work",
                "{name} {answer} extra work",
                "{name} {answer} the request for {work} on {time}. {reason}", List.of("name", "answer", "work", "time", "reason"));
    }

    @Bean
    NotificationType extraWorkNoAnswer() {
        return new NotificationType("attendance.extra-no-answer", "Nobody answered my request for extra work",
                "{name} did not answer",
                "{name} did not answer your request for {work} on {time}. Hours worked then do not count as extra work.",
                List.of("name", "work", "time"));
    }

    @Bean
    NotificationType peopleWithoutShift() {
        return new NotificationType("attendance.no-shift", "People have no shift",
                "{count} without a shift",
                "These people have no shift, so their days cannot be worked out: {names}. Give them a shift before the month is locked.",
                List.of("count", "names"));
    }
}

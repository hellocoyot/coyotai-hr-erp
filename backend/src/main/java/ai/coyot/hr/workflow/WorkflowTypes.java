package ai.coyot.hr.workflow;

import ai.coyot.hr.notification.NotificationType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The engine's own message kinds, and the one kind of request it offers by itself. */
@Configuration
class WorkflowTypes {

    /** A free-text request, so the engine is usable before the other modules exist. */
    @Bean
    ApprovalType generalRequest() {
        return new ApprovalType("general.request", "General request", true, List.of(),
                List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
    }

    @Bean
    NotificationType approvalRequested() {
        return new NotificationType("approval.requested", "A request is waiting for my decision",
                "Approval needed: {title}",
                "{requester} sent a request: {title}\n{summary}\nOpen Approvals to approve, reject or send it back.",
                List.of("requester", "title", "summary"));
    }

    @Bean
    NotificationType approvalDecided() {
        return new NotificationType("approval.decided", "My request was decided",
                "Your request was {decision}: {title}",
                "{by} {decision} your request “{title}”. {note}",
                List.of("by", "decision", "title", "note"));
    }

    @Bean
    NotificationType approvalReminder() {
        return new NotificationType("approval.reminder", "A request has been waiting for my decision",
                "Reminder: waiting for your decision: {title}",
                "{requester}'s request “{title}” has been waiting for {days} days. Open Approvals to decide.",
                List.of("requester", "title", "days"));
    }

    @Bean
    NotificationType approvalEscalated() {
        return new NotificationType("approval.escalated", "A request has waited too long (Company admins)",
                "Waiting too long: {title}",
                "{requester}'s request “{title}” has waited {days} days. You can now decide it.",
                List.of("requester", "title", "days"));
    }

    @Bean
    NotificationType approvalComment() {
        return new NotificationType("approval.comment", "Someone commented on a request",
                "New comment on: {title}", "{by} wrote: {note}", List.of("by", "title", "note"));
    }
}

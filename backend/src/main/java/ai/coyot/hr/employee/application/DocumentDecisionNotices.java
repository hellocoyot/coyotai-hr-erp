package ai.coyot.hr.employee.application;

import ai.coyot.hr.notification.NotificationType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The messages a person gets when HR checks a document they uploaded. */
@Configuration
class DocumentDecisionNotices {

    @Bean
    NotificationType documentVerifiedForEmployee() {
        return new NotificationType("document.verified.employee", "HR accepted a document I uploaded",
                "Document accepted: {document}", "HR checked your {document} and accepted it.",
                List.of("document"), false);
    }

    @Bean
    NotificationType documentRejectedForEmployee() {
        return new NotificationType("document.rejected.employee", "HR did not accept a document I uploaded",
                "Document not accepted: {document}",
                "HR did not accept your {document}. Reason: {reason}. Please upload a new one.",
                List.of("document", "reason"));
    }
}

package ai.coyot.hr.employee.application;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.PersonDocument;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.employee.infrastructure.PersonDocumentRepository;
import ai.coyot.hr.notification.NotificationType;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Tells people when documents are about to expire: 30 days before, 7 days before and on the expiry date, never the
 * same one twice. HR gets the message; the employee gets an in-app note at 30 days (not for confidential types).
 * Runs once a day for each company.
 */
@Service
public class DocumentReminders {

    private final PersonDocumentRepository documents;
    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final DocumentTypeService types;
    private final Notifications notifications;
    private final RoleLookup roles;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DocumentReminders(PersonDocumentRepository documents, EmployeeRepository employees, EmployeeAccess access,
            DocumentTypeService types, Notifications notifications, RoleLookup roles, JdbcTemplate jdbc,
            TransactionTemplate transaction, Clock clock) {
        this.documents = documents;
        this.employees = employees;
        this.access = access;
        this.types = types;
        this.notifications = notifications;
        this.roles = roles;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Sends today's reminders in the current company. Returns how many documents were reminded about. */
    public int remind() {
        return remind(LocalDate.now(clock.withZone(ZoneOffset.UTC)));
    }

    /** The same for a given day (the job passes today; tests pass later days to let time go by). */
    public int remind(LocalDate today) {
        // People who see everything, and the HR executives who see everything but the confidential types.
        var wide = new HashSet<UUID>(roles.companyAdmins());
        wide.addAll(roles.companyWideHolders(BuiltinRole.HR_MANAGER.name()));
        var executives = new HashSet<UUID>(roles.companyWideHolders(BuiltinRole.HR_EXECUTIVE.name()));
        executives.removeAll(wide);
        return transaction.execute(tx -> {
            var allTypes = types.all();
            var count = 0;
            for (var document : documents.expiringBy(today.plusDays(30))) {
                var type = allTypes.get(document.getDocumentTypeId());
                var milestone = DocumentRules.dueMilestone(document.getExpiryDate(), today);
                if (type == null || milestone < 0 || alreadySent(document, milestone)) {
                    continue;
                }
                var employee = employees.findById(document.getEmployeeId()).orElse(null);
                var job = employee == null ? java.util.Optional.<EmployeeJob>empty() : access.currentJob(employee.getId());
                if (employee == null || job.map(j -> j.getEmploymentStatus() == EmployeeJob.Status.EXITED).orElse(false)) {
                    continue; // nobody is reminded about someone who has left
                }
                var params = Map.of("employee", employee.getName(), "document", describe(document, type.getName()),
                        "date", document.getExpiryDate().toString(),
                        "days", String.valueOf(DocumentRules.daysLeft(document.getExpiryDate(), today)));
                var link = "/people/employees/" + employee.getId() + "?tab=documents";
                var recipients = new HashSet<>(wide);
                if (!type.isConfidential()) {
                    recipients.addAll(executives);
                }
                var typeCode = milestone == 0 ? "document.expired" : "document.expiring";
                recipients.forEach(user -> notifications.send(new Notice(user, typeCode, params, link)));
                if (milestone == 30 && !type.isConfidential() && employee.getUserId() != null) {
                    notifications.send(new Notice(employee.getUserId(), "document.expiring.employee", params, null));
                }
                markSent(document, DocumentRules.reached(document.getExpiryDate(), today));
                count++;
            }
            return count;
        });
    }

    private boolean alreadySent(PersonDocument document, int milestone) {
        var found = jdbc.queryForObject("""
                select count(*) from employee_document_reminders
                where document_id = ? and expiry_date = ? and milestone = ?
                """, Integer.class, document.getId(), document.getExpiryDate(), milestone);
        return found != null && found > 0;
    }

    private void markSent(PersonDocument document, List<Integer> milestones) {
        for (var milestone : milestones) {
            jdbc.update("""
                    insert into employee_document_reminders (document_id, expiry_date, milestone, sent_at)
                    values (?, ?, ?, ?) on conflict do nothing
                    """, document.getId(), document.getExpiryDate(), milestone, Timestamp.from(clock.instant()));
        }
    }

    private static String describe(PersonDocument document, String typeName) {
        return document.getTitle() == null || document.getTitle().isBlank() ? typeName : typeName + " (" + document.getTitle() + ")";
    }

    /** The kinds of message this sends. */
    @Configuration
    static class Types {

        @Bean
        NotificationType documentExpiring() {
            return new NotificationType("document.expiring", "A document of an employee is about to expire (HR)",
                    "Document expiring: {document} of {employee}",
                    "{document} of {employee} expires on {date} ({days} days left). Please ask for a new one.",
                    List.of("employee", "document", "date", "days"));
        }

        @Bean
        NotificationType documentExpired() {
            return new NotificationType("document.expired", "A document of an employee reaches its expiry date (HR)",
                    "Document expiry date reached: {document} of {employee}",
                    "{document} of {employee} reaches its expiry date ({date}). Please ask for a new one.",
                    List.of("employee", "document", "date", "days"));
        }

        @Bean
        NotificationType documentExpiringForEmployee() {
            return new NotificationType("document.expiring.employee", "One of my documents is about to expire",
                    "Please send a new {document}",
                    "Your {document} expires on {date}. Please give HR a new one.",
                    List.of("employee", "document", "date", "days"), false);
        }
    }
}

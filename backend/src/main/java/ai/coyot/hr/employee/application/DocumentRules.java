package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.DocumentType;
import ai.coyot.hr.employee.domain.PersonDocument;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The rules about documents that are plain calculations, kept apart so they can be tested with known answers. */
final class DocumentRules {

    /** Reminders go out this many days before the expiry date, and on the day. The most urgent one is sent. */
    static final List<Integer> MILESTONES = List.of(30, 7, 0);

    private DocumentRules() {
    }

    /**
     * Whether a document counts as "present" for a mandatory type: not withdrawn, not rejected, and not past its
     * expiry date (it is still valid on the expiry date itself). A document waiting for verification counts.
     */
    static boolean counts(PersonDocument document, LocalDate today) {
        return document.isActive() && document.getStatus() != PersonDocument.Status.REJECTED
                && (document.getExpiryDate() == null || !document.getExpiryDate().isBefore(today));
    }

    /**
     * The active types that are mandatory for this employment type and have no document that counts.
     * A person with no job (no employment type) has nothing mandatory.
     */
    static List<DocumentType> missing(UUID employmentTypeId, Collection<PersonDocument> documents,
            Map<UUID, DocumentType> types, Map<UUID, Set<UUID>> mandatory, LocalDate today) {
        if (employmentTypeId == null) {
            return List.of();
        }
        return types.values().stream()
                .filter(DocumentType::isActive)
                .filter(t -> mandatory.getOrDefault(t.getId(), Set.of()).contains(employmentTypeId))
                .filter(t -> documents.stream().noneMatch(d -> d.getDocumentTypeId().equals(t.getId()) && counts(d, today)))
                .sorted(java.util.Comparator.comparingInt(DocumentType::getSortOrder)
                        .thenComparing(t -> t.getName().toLowerCase()))
                .toList();
    }

    /**
     * Which reminder to send today for a document that expires on {@code expiry}: the smallest milestone (30, 7 or 0
     * days) that has been reached, or {@code -1} when none has. A document already past its date gets the 0 reminder.
     */
    static int dueMilestone(LocalDate expiry, LocalDate today) {
        var days = ChronoUnit.DAYS.between(today, expiry);
        var due = -1;
        for (var milestone : MILESTONES) {
            if (days <= milestone && (due == -1 || milestone < due)) {
                due = milestone;
            }
        }
        return due;
    }

    /** Every milestone that has been reached (all of them count as handled once the most urgent one is sent). */
    static List<Integer> reached(LocalDate expiry, LocalDate today) {
        var days = ChronoUnit.DAYS.between(today, expiry);
        return MILESTONES.stream().filter(m -> days <= m).toList();
    }

    /** "Expires in 12 days" style information for tests and messages: whole days from today to the expiry date. */
    static long daysLeft(LocalDate expiry, LocalDate today) {
        return ChronoUnit.DAYS.between(today, expiry);
    }
}

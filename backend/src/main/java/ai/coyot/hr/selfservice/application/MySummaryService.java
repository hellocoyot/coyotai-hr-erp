package ai.coyot.hr.selfservice.application;

import ai.coyot.hr.employee.application.AnnouncementService;
import ai.coyot.hr.employee.application.DocumentService;
import ai.coyot.hr.employee.application.EmployeeService;
import ai.coyot.hr.employee.domain.PersonDocument.Status;
import ai.coyot.hr.letters.application.LetterService;
import ai.coyot.hr.tenancy.application.ModuleLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.Approvals;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/** The short summary on an employee's home page: open requests, documents that need attention, newest letters. */
@Service
public class MySummaryService {

    /** Documents that expire within this many days are listed. */
    static final int EXPIRING_DAYS = 30;

    @Schema(name = "MyExpiringDocument")
    public record Expiring(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate expiryDate,
            /** Negative once expired. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long daysLeft) {
    }

    @Schema(name = "MySummary")
    public record Summary(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long openRequests,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Expiring> expiringDocuments,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long documentsWaiting,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long documentsRejected,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long unreadAnnouncements,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<LetterService.View> recentLetters) {
    }

    private final EmployeeService employees;
    private final DocumentService documents;
    private final LetterService letters;
    private final AnnouncementService announcements;
    private final Approvals approvals;
    private final Clock clock;
    private final ModuleLookup modules;

    MySummaryService(EmployeeService employees, DocumentService documents, LetterService letters,
            AnnouncementService announcements, Approvals approvals, Clock clock,
            ModuleLookup modules) {
        this.modules = modules;
        this.employees = employees;
        this.documents = documents;
        this.letters = letters;
        this.announcements = announcements;
        this.approvals = approvals;
        this.clock = clock;
    }

    public Summary get() {
        if (TenantContext.current().tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var me = employees.me();
        var today = LocalDate.now(clock);
        // A module that is off leaves its part out.
        var on = modules.enabledFor(TenantContext.current().tenantId());
        var own = !on.contains("documents") ? List.<DocumentService.View>of()
                : documents.list(me.id()).documents().stream().filter(DocumentService.View::active).toList();
        var expiring = own.stream()
                .filter(d -> d.expiryDate() != null && d.status() != Status.REJECTED
                        && !d.expiryDate().isAfter(today.plusDays(EXPIRING_DAYS)))
                .sorted(java.util.Comparator.comparing(DocumentService.View::expiryDate))
                .limit(5)
                .map(d -> new Expiring(d.id(), d.title() == null || d.title().isBlank() ? d.typeName()
                        : d.typeName() + ": " + d.title(), d.expiryDate(), ChronoUnit.DAYS.between(today, d.expiryDate())))
                .toList();
        var open = approvals.mine(0, 100).items().stream()
                .filter(r -> r.status().equals("PENDING") || r.status().equals("SENT_BACK")).count();
        return new Summary(me.id(), me.name(), open, expiring,
                own.stream().filter(d -> d.status() == Status.PENDING).count(),
                own.stream().filter(d -> d.status() == Status.REJECTED).count(),
                announcements.unreadCount(),
                on.contains("letters") ? letters.mine(0, 3).items() : List.of());
    }
}

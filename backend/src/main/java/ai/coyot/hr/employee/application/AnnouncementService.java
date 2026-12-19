package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.Announcement;
import ai.coyot.hr.employee.domain.AnnouncementRead;
import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.EmployeeJob;
import ai.coyot.hr.employee.domain.Policy.Scope;
import ai.coyot.hr.employee.infrastructure.AnnouncementReadRepository;
import ai.coyot.hr.employee.infrastructure.AnnouncementRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeJobRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Company announcements. HR (announcements.manage) posts, changes and switches them off and sees who has read each;
 * every employee reads the ones meant for their company, legal company, branch or department. Opening one marks it
 * read. Nothing is deleted. Plain text only, with at most one attached file.
 */
@Service
public class AnnouncementService {

    static final long MAX_BYTES = 10L * 1024 * 1024;
    static final Set<FileKind> ALLOWED = Set.of(FileKind.PDF, FileKind.PNG, FileKind.JPEG, FileKind.WEBP);
    static final String PURPOSE = "announcement";
    static final String LINK = "/me/announcements";

    /** What HR types about an announcement (the file comes separately). */
    public record Fields(String title, String body, Scope scopeType, UUID scopeId, LocalDate expiresOn) {
    }

    /** One announcement as HR sees it in Setup. */
    @Schema(name = "AnnouncementView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Scope scopeType,
            UUID scopeId,
            LocalDate expiresOn,
            String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant postedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long recipients,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long readCount) {
    }

    @Schema(name = "AnnouncementPerson")
    public record Person(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            Instant readAt) {
    }

    @Schema(name = "AnnouncementReaders")
    public record Readers(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Person> read,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Person> notRead) {
    }

    /** One announcement as an employee sees it. */
    @Schema(name = "MyAnnouncement")
    public record Mine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String body,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant postedAt,
            LocalDate expiresOn,
            String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean read) {
    }

    private final AnnouncementRepository announcements;
    private final AnnouncementReadRepository reads;
    private final EmployeeRepository employees;
    private final EmployeeJobRepository jobs;
    private final OrganizationLookup organization;
    private final FileStorage files;
    private final AuditLog audit;
    private final Notifications notifications;
    private final TransactionTemplate transaction;
    private final Clock clock;

    AnnouncementService(AnnouncementRepository announcements, AnnouncementReadRepository reads,
            EmployeeRepository employees, EmployeeJobRepository jobs, OrganizationLookup organization,
            FileStorage files, AuditLog audit, Notifications notifications, TransactionTemplate transaction,
            Clock clock) {
        this.announcements = announcements;
        this.reads = reads;
        this.employees = employees;
        this.jobs = jobs;
        this.organization = organization;
        this.files = files;
        this.audit = audit;
        this.notifications = notifications;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- HR: Setup → Announcements -----

    public List<View> list() {
        TenantContext.require(Permission.ANNOUNCEMENTS_MANAGE);
        return transaction.execute(tx -> {
            var all = announcements.findAllByOrderByCreatedAtDescIdDesc();
            var people = people();
            var readBy = readsOf(all);
            return all.stream().map(a -> {
                var meant = people.stream().filter(p -> meantFor(a, p.job())).map(Who::employeeId)
                        .collect(Collectors.toSet());
                var seen = readBy.getOrDefault(a.getId(), Set.of());
                return new View(a.getId(), a.getVersion(), a.getTitle(), a.getBody(), a.getScopeType(), a.getScopeId(),
                        a.getExpiresOn(), a.getFileName(), a.isActive(), a.getCreatedAt(), meant.size(),
                        seen.stream().filter(meant::contains).count());
            }).toList();
        });
    }

    /** Posts an announcement and sends everyone it is meant for an in-app message (and an email if asked). */
    public UUID add(Fields in, boolean alsoEmail, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.ANNOUNCEMENTS_MANAGE);
        check(in);
        var hasFile = bytes != null && bytes.length > 0;
        var saved = hasFile ? files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES) : null;
        try {
            return transaction.execute(tx -> {
                var a = new Announcement();
                fill(a, in);
                if (saved != null) {
                    a.setFileId(saved.id());
                    a.setFileName(saved.fileName());
                }
                a.touch(scope.userId(), clock.instant());
                var id = announcements.saveAndFlush(a).getId();
                var type = alsoEmail ? "announcement.posted.email" : "announcement.posted";
                people().stream().filter(p -> meantFor(a, p.job())).forEach(p -> notifications
                        .send(new Notice(p.userId(), type, Map.of("title", a.getTitle()), LINK)));
                return id;
            });
        } catch (RuntimeException e) {
            if (saved != null) {
                files.delete(saved.id());
            }
            throw e;
        }
    }

    /** Changes the text, who it is for or the end date. Read marks are kept; nobody is messaged again. */
    public void update(UUID id, long version, Fields in) {
        var scope = TenantContext.require(Permission.ANNOUNCEMENTS_MANAGE);
        check(in);
        try {
            transaction.executeWithoutResult(tx -> {
                var a = announcements.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                if (a.getVersion() != version) {
                    throw new EmployeeException("record.changed");
                }
                fill(a, in);
                a.touch(scope.userId(), clock.instant());
                announcements.saveAndFlush(a);
            });
        } catch (OptimisticLockingFailureException e) {
            throw new EmployeeException("record.changed");
        }
    }

    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.ANNOUNCEMENTS_MANAGE);
        transaction.executeWithoutResult(tx -> {
            var a = announcements.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (a.isActive() != active) {
                a.setActive(active);
                a.touch(scope.userId(), clock.instant());
                announcements.saveAndFlush(a);
            }
        });
    }

    /** Who it is meant for and whether each has opened it. */
    public Readers readers(UUID id) {
        TenantContext.require(Permission.ANNOUNCEMENTS_MANAGE);
        return transaction.execute(tx -> {
            var a = announcements.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var when = reads.findByAnnouncementIdIn(List.of(id)).stream()
                    .collect(Collectors.toMap(AnnouncementRead::getEmployeeId, AnnouncementRead::getReadAt, (x, y) -> x));
            var meant = people().stream().filter(p -> meantFor(a, p.job()))
                    .sorted(Comparator.comparing(Who::name, String.CASE_INSENSITIVE_ORDER)).toList();
            return new Readers(
                    meant.stream().filter(p -> when.containsKey(p.employeeId()))
                            .map(p -> new Person(p.employeeId(), p.name(), p.number(), when.get(p.employeeId()))).toList(),
                    meant.stream().filter(p -> !when.containsKey(p.employeeId()))
                            .map(p -> new Person(p.employeeId(), p.name(), p.number(), null)).toList());
        });
    }

    // ----- everyone: Me → Announcements -----

    /** The live announcements meant for the signed-in person, newest first. */
    public List<Mine> mine() {
        requireCompany();
        return transaction.execute(tx -> {
            var me = employees.findByUserId(TenantContext.current().userId());
            var read = me.map(e -> reads.findByEmployeeId(e.getId()).stream().map(AnnouncementRead::getAnnouncementId)
                    .collect(Collectors.toSet())).orElse(Set.of());
            return visible(me).stream().map(a -> new Mine(a.getId(), a.getTitle(), a.getBody(), a.getCreatedAt(),
                    a.getExpiresOn(), a.getFileName(), read.contains(a.getId()))).toList();
        });
    }

    public long unreadCount() {
        return mine().stream().filter(m -> !m.read()).count();
    }

    /** Marks one as read for the signed-in person. Asking twice does nothing; one not meant for them is "not found". */
    public void markRead(UUID id) {
        requireCompany();
        try {
            transaction.executeWithoutResult(tx -> {
                var me = employees.findByUserId(TenantContext.current().userId());
                if (me.isEmpty() || visible(me).stream().noneMatch(a -> a.getId().equals(id))) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                }
                if (!reads.existsByAnnouncementIdAndEmployeeId(id, me.get().getId())) {
                    reads.saveAndFlush(new AnnouncementRead(id, me.get().getId(), clock.instant()));
                }
            });
        } catch (DataIntegrityViolationException alreadyRead) {
            // Two taps at once: the second one finds it already marked.
        }
    }

    /** The attached file. HR may fetch any; others only one that is live and meant for them. Audit-logged. */
    public FileStorage.Content download(UUID id) {
        var scope = TenantContext.current();
        requireCompany();
        var manager = scope.permissions().contains(Permission.ANNOUNCEMENTS_MANAGE);
        var fileId = transaction.execute(tx -> {
            var a = announcements.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!manager && visible(employees.findByUserId(scope.userId())).stream()
                    .noneMatch(v -> v.getId().equals(id))) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (a.getFileId() == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            audit.recordAccess("Announcement", id, "announcement “" + a.getTitle() + "”");
            return a.getFileId();
        });
        return files.read(fileId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // ----- inside -----

    /** An employee who can sign in, with the job that applies today. */
    private record Who(UUID employeeId, UUID userId, String name, String number, EmployeeJob job) {
    }

    private List<Who> people() {
        var signedUp = employees.findAll().stream().filter(e -> e.getUserId() != null).toList();
        var today = LocalDate.now(clock);
        var job = jobs.applying(signedUp.stream().map(Employee::getId).toList(), today).stream()
                .collect(Collectors.toMap(EmployeeJob::getEmployeeId, j -> j, (x, y) -> x));
        return signedUp.stream()
                .filter(e -> job.containsKey(e.getId())
                        && job.get(e.getId()).getEmploymentStatus() != EmployeeJob.Status.EXITED)
                .map(e -> new Who(e.getId(), e.getUserId(), e.getName(), e.getEmployeeNumber(), job.get(e.getId())))
                .toList();
    }

    private Map<UUID, Set<UUID>> readsOf(List<Announcement> all) {
        if (all.isEmpty()) {
            return Map.of();
        }
        return reads.findByAnnouncementIdIn(all.stream().map(Announcement::getId).toList()).stream()
                .collect(Collectors.groupingBy(AnnouncementRead::getAnnouncementId,
                        Collectors.mapping(AnnouncementRead::getEmployeeId, Collectors.toCollection(HashSet::new))));
    }

    /** Live (switched on, not past its end date) and meant for this person, newest first. */
    private List<Announcement> visible(Optional<Employee> me) {
        var today = LocalDate.now(clock);
        Optional<EmployeeJob> job = me.flatMap(e -> jobs.applying(List.of(e.getId()), today).stream().findFirst());
        Predicate<Announcement> live = a -> a.getExpiresOn() == null || !a.getExpiresOn().isBefore(today);
        return announcements.findByActiveTrueOrderByCreatedAtDescIdDesc().stream().filter(live)
                .filter(a -> a.getScopeType() == Scope.COMPANY ? me.isPresent() : job.map(j -> meantFor(a, j)).orElse(false))
                .toList();
    }

    private static boolean meantFor(Announcement a, EmployeeJob job) {
        return switch (a.getScopeType()) {
            case COMPANY -> true;
            case LEGAL_ENTITY -> a.getScopeId().equals(job.getLegalEntityId());
            case BRANCH -> a.getScopeId().equals(job.getLocationId());
            case DEPARTMENT -> a.getScopeId().equals(job.getDepartmentId());
        };
    }

    private static void requireCompany() {
        if (TenantContext.current().tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
    }

    private void check(Fields in) {
        if (in.title() == null || in.title().isBlank() || in.title().strip().length() > 200) {
            throw new EmployeeException("announcement.title");
        }
        if (in.body() == null || in.body().isBlank() || in.body().strip().length() > 4000) {
            throw new EmployeeException("announcement.body");
        }
        if (in.scopeType() == null || (in.scopeType() == Scope.COMPANY) != (in.scopeId() == null)) {
            throw new EmployeeException("announcement.scope");
        }
        if (in.scopeId() != null) {
            var known = switch (in.scopeType()) {
                case LEGAL_ENTITY -> organization.hasAllLegalEntities(List.of(in.scopeId()));
                case BRANCH -> organization.hasAllBranches(List.of(in.scopeId()));
                case DEPARTMENT -> organization.hasAllDepartments(List.of(in.scopeId()));
                case COMPANY -> true;
            };
            if (!known) {
                throw new EmployeeException("announcement.scope");
            }
        }
        if (in.expiresOn() != null && in.expiresOn().isBefore(LocalDate.now(clock))) {
            throw new EmployeeException("announcement.expires");
        }
    }

    private static void fill(Announcement a, Fields in) {
        a.setTitle(in.title().strip());
        a.setBody(in.body().strip());
        a.setScopeType(in.scopeType());
        a.setScopeId(in.scopeId());
        a.setExpiresOn(in.expiresOn());
    }
}

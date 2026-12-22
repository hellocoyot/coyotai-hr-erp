package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.DocumentType;
import ai.coyot.hr.employee.domain.DocumentVersion;
import ai.coyot.hr.employee.domain.Employee;
import ai.coyot.hr.employee.domain.PersonDocument;
import ai.coyot.hr.employee.domain.PersonDocument.Status;
import ai.coyot.hr.employee.infrastructure.DocumentVersionRepository;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.employee.infrastructure.PersonDocumentRepository;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The documents on a person's file. HR adds, replaces, checks and withdraws them; the person sees their own
 * non-confidential ones. Nothing is deleted: a replaced file stays in the document's older versions and a withdrawn
 * document stays in the list. Every download is written to the audit log.
 */
@Service
public class DocumentService {

    static final long MAX_BYTES = 10L * 1024 * 1024;
    static final Set<FileKind> ALLOWED = Set.of(FileKind.PDF, FileKind.PNG, FileKind.JPEG, FileKind.WEBP);
    static final String PURPOSE = "employee-document";

    /** What HR types about a document (the file comes separately). */
    public record Fields(UUID typeId, String title, LocalDate issueDate, LocalDate expiryDate, String remark) {
    }

    @Schema(name = "DocumentFileVersion")
    public record OlderFile(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant uploadedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant replacedAt) {
    }

    @Schema(name = "EmployeeDocumentView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID typeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String typeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean confidential,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean typeHasExpiry,
            String title,
            LocalDate issueDate,
            LocalDate expiryDate,
            String remark,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant uploadedAt,
            String uploadedBy,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Status status,
            String statusReason,
            String statusBy,
            Instant statusAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            Instant withdrawnAt,
            String withdrawnBy,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OlderFile> olderFiles) {
    }

    @Schema(name = "MissingDocument")
    public record Missing(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID typeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String typeName) {
    }

    @Schema(name = "EmployeeDocuments")
    public record Overview(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<View> documents,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Missing> missing,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canManage,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canVerify) {
    }

    /** What the signed-in person may do with one employee's documents. */
    private record Rights(boolean own, boolean view, boolean manage, boolean verify, boolean confidential) {
    }

    private final PersonDocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final DocumentTypeService types;
    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final UserDirectory users;
    private final FileStorage files;
    private final AuditLog audit;
    private final Notifications notifications;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DocumentService(PersonDocumentRepository documents, DocumentVersionRepository versions, DocumentTypeService types,
            EmployeeRepository employees, EmployeeAccess access, UserDirectory users, FileStorage files,
            AuditLog audit, Notifications notifications, TransactionTemplate transaction, Clock clock) {
        this.notifications = notifications;
        this.documents = documents;
        this.versions = versions;
        this.types = types;
        this.employees = employees;
        this.access = access;
        this.users = users;
        this.files = files;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- looking -----

    public Overview list(UUID employeeId) {
        return transaction.execute(tx -> {
            var employee = find(employeeId);
            var rights = rights(employee);
            if (!rights.view()) {
                throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_DOCUMENTS_VIEW.code());
            }
            var allTypes = types.all();
            var visible = documents.findByEmployeeIdOrderByCreatedAtDesc(employeeId).stream()
                    .filter(d -> rights.confidential() || !allTypes.get(d.getDocumentTypeId()).isConfidential())
                    // A person who is only looking at their own file does not see withdrawn documents.
                    .filter(d -> d.isActive() || !onlyOwn(rights))
                    .toList();
            var ids = visible.stream().map(PersonDocument::getId).toList();
            var older = ids.isEmpty() || onlyOwn(rights) ? List.<DocumentVersion>of()
                    : versions.findByDocumentIdInOrderByReplacedAtDesc(ids);
            var people = names(visible);
            var today = LocalDate.now(clock);
            var job = access.currentJob(employeeId);
            var missing = DocumentRules.missing(job.map(j -> j.getEmploymentTypeId()).orElse(null),
                    documents.findByEmployeeIdOrderByCreatedAtDesc(employeeId), allTypes, types.mandatory(), today)
                    .stream().filter(t -> rights.confidential() || !t.isConfidential())
                    .map(t -> new Missing(t.getId(), t.getName())).toList();
            return new Overview(visible.stream().map(d -> view(d, allTypes.get(d.getDocumentTypeId()),
                    older.stream().filter(v -> v.getDocumentId().equals(d.getId())).toList(), people)).toList(),
                    missing, rights.manage(), rights.verify());
        });
    }

    /** The current file, or an older one of the document. Written to the audit log. */
    public FileStorage.Content download(UUID employeeId, UUID documentId, UUID olderFileId) {
        var found = transaction.execute(tx -> {
            var employee = find(employeeId);
            var rights = rights(employee);
            var document = documents.findById(documentId).filter(d -> d.getEmployeeId().equals(employeeId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var type = types.all().get(document.getDocumentTypeId());
            if (!rights.view() || (type.isConfidential() && !rights.confidential())
                    || (!document.isActive() && onlyOwn(rights))) {
                throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_DOCUMENTS_VIEW.code());
            }
            var fileId = document.getFileId();
            if (olderFileId != null) {
                if (onlyOwn(rights)) {
                    throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_DOCUMENTS_VIEW.code());
                }
                fileId = versions.findByDocumentIdInOrderByReplacedAtDesc(List.of(documentId)).stream()
                        .filter(v -> v.getId().equals(olderFileId)).findFirst()
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)).getFileId();
            }
            audit.recordAccess("Employee", employeeId, "document “" + label(document, type) + "” of " + employee.getName());
            return fileId;
        });
        return files.read(found).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // ----- changing -----

    public UUID add(UUID employeeId, Fields in, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.EMPLOYEE_DOCUMENTS_MANAGE);
        var saved = files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES);
        try {
            return transaction.execute(tx -> {
                var employee = find(employeeId);
                var rights = writeRights(employee);
                var type = usableType(in.typeId(), rights);
                check(in, type);
                var document = new PersonDocument(employeeId, type.getId());
                fill(document, in);
                setFile(document, saved, scope.userId());
                decide(document, rights.verify(), scope.userId());
                document.touch(scope.userId(), clock.instant());
                return documents.saveAndFlush(document).getId();
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
    }

    /** A document type an employee may add to their own file. */
    @Schema(name = "OwnDocumentType")
    public record UploadType(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasExpiry) {
    }

    /** The types the signed-in person may upload to their own file: active and not confidential. */
    public List<UploadType> uploadTypes() {
        ownEmployeeId();
        return transaction.execute(tx -> types.all().values().stream()
                .filter(t -> t.isActive() && !t.isConfidential())
                .sorted(java.util.Comparator.comparingInt(DocumentType::getSortOrder).thenComparing(DocumentType::getName))
                .map(t -> new UploadType(t.getId(), t.getName(), t.isHasExpiry())).toList());
    }

    /** The signed-in person's own file. HR checks it later; until then it waits for verification. */
    public UUID addOwn(Fields in, String fileName, byte[] bytes) {
        var scope = TenantContext.current();
        var employeeId = ownEmployeeId();
        var saved = files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES);
        try {
            return transaction.execute(tx -> {
                var type = in.typeId() == null ? null : types.all().get(in.typeId());
                if (type == null || !type.isActive() || type.isConfidential()) {
                    throw new EmployeeException("document.type");
                }
                check(in, type);
                var document = new PersonDocument(employeeId, type.getId());
                fill(document, in);
                setFile(document, saved, scope.userId());
                decide(document, false, scope.userId());
                document.touch(scope.userId(), clock.instant());
                return documents.saveAndFlush(document).getId();
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
    }

    /** A person may take back a file they uploaded themselves while HR has not checked it yet. */
    public void withdrawOwn(UUID id) {
        var scope = TenantContext.current();
        var employeeId = ownEmployeeId();
        transaction.executeWithoutResult(tx -> {
            var document = documents.findById(id).filter(d -> d.getEmployeeId().equals(employeeId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!document.isActive() || document.getStatus() != Status.PENDING
                    || !scope.userId().equals(document.getFileUploadedBy())) {
                throw new EmployeeException("document.cannot-withdraw");
            }
            document.setActive(false);
            document.setWithdrawnAt(clock.instant());
            document.setWithdrawnBy(scope.userId());
            document.touch(scope.userId(), clock.instant());
            documents.saveAndFlush(document);
        });
    }

    private UUID ownEmployeeId() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        return transaction.execute(tx -> employees.findByUserId(scope.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)).getId());
    }

    /** A stored document made by the letter engine. */
    public record Generated(UUID documentId, UUID fileId) {
    }

    /**
     * A letter made by the letter engine: kept as a verified document of the type with this name (made when the
     * company has none). The caller has already checked the right to make letters; the person must be in reach.
     */
    public Generated addGenerated(UUID employeeId, String typeName, String title, LocalDate issued, String fileName,
            byte[] bytes) {
        var scope = TenantContext.current();
        var saved = files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES);
        try {
            return transaction.execute(tx -> {
                find(employeeId);
                access.viewable(employeeId);
                var type = types.ensure(typeName);
                if (!type.isActive()) {
                    throw new EmployeeException("document.type");
                }
                var document = new PersonDocument(employeeId, type.getId());
                fill(document, new Fields(type.getId(), title, issued, null, null));
                setFile(document, saved, scope.userId());
                decide(document, true, scope.userId());
                document.touch(scope.userId(), clock.instant());
                return new Generated(documents.saveAndFlush(document).getId(), saved.id());
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
    }

    /** Changes the dates, title and remark. The file and its status stay as they are. */
    public void update(UUID employeeId, UUID id, long version, Fields in) {
        var scope = TenantContext.require(Permission.EMPLOYEE_DOCUMENTS_MANAGE);
        run(() -> transaction.executeWithoutResult(tx -> {
            var employee = find(employeeId);
            var rights = writeRights(employee);
            var document = findActive(employeeId, id, version);
            var type = types.all().get(document.getDocumentTypeId());
            requireConfidentialAccess(type, rights);
            check(new Fields(document.getDocumentTypeId(), in.title(), in.issueDate(), in.expiryDate(), in.remark()), type);
            fill(document, in);
            document.touch(scope.userId(), clock.instant());
            documents.saveAndFlush(document);
        }));
    }

    /** Puts a new file on the document. The old one is kept in the older versions. */
    public void replace(UUID employeeId, UUID id, long version, Fields in, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.EMPLOYEE_DOCUMENTS_MANAGE);
        var saved = files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES);
        try {
            run(() -> transaction.executeWithoutResult(tx -> {
                var employee = find(employeeId);
                var rights = writeRights(employee);
                var document = findActive(employeeId, id, version);
                var type = types.all().get(document.getDocumentTypeId());
                requireConfidentialAccess(type, rights);
                check(new Fields(document.getDocumentTypeId(), in.title(), in.issueDate(), in.expiryDate(), in.remark()), type);
                var now = clock.instant();
                versions.saveAndFlush(new DocumentVersion(document.getId(), document.getFileId(), document.getFileName(),
                        document.getFileUploadedAt(), document.getFileUploadedBy(), now, scope.userId()));
                fill(document, in);
                setFile(document, saved, scope.userId());
                decide(document, rights.verify(), scope.userId());
                document.touch(scope.userId(), now);
                documents.saveAndFlush(document);
            }));
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
    }

    public void verify(UUID employeeId, UUID id) {
        decideLater(employeeId, id, Status.VERIFIED, null);
    }

    public void reject(UUID employeeId, UUID id, String reason) {
        if (reason == null || reason.isBlank() || reason.strip().length() > 300) {
            throw new EmployeeException("document.reason");
        }
        decideLater(employeeId, id, Status.REJECTED, reason.strip());
    }

    /** Switches the document off. It stays in the list, greyed, with who withdrew it and when. */
    public void withdraw(UUID employeeId, UUID id) {
        var scope = TenantContext.require(Permission.EMPLOYEE_DOCUMENTS_MANAGE);
        transaction.executeWithoutResult(tx -> {
            var employee = find(employeeId);
            var rights = writeRights(employee);
            var document = documents.findById(id).filter(d -> d.getEmployeeId().equals(employeeId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            requireConfidentialAccess(types.all().get(document.getDocumentTypeId()), rights);
            if (!rights.manage()) {
                throw denied(rights, Permission.EMPLOYEE_DOCUMENTS_MANAGE);
            }
            if (!document.isActive()) {
                return;
            }
            document.setActive(false);
            document.setWithdrawnAt(clock.instant());
            document.setWithdrawnBy(scope.userId());
            document.touch(scope.userId(), clock.instant());
            documents.saveAndFlush(document);
        });
    }

    // ----- inside -----

    private void decideLater(UUID employeeId, UUID id, Status status, String reason) {
        var scope = TenantContext.require(Permission.EMPLOYEE_DOCUMENTS_VERIFY);
        transaction.executeWithoutResult(tx -> {
            var employee = find(employeeId);
            var rights = writeRights(employee);
            var document = documents.findById(id).filter(d -> d.getEmployeeId().equals(employeeId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            requireConfidentialAccess(types.all().get(document.getDocumentTypeId()), rights);
            if (!rights.verify()) {
                throw denied(rights, Permission.EMPLOYEE_DOCUMENTS_VERIFY);
            }
            if (!document.isActive()) {
                throw new EmployeeException("document.withdrawn");
            }
            document.setStatus(status);
            document.setStatusReason(reason);
            document.setStatusBy(scope.userId());
            document.setStatusAt(clock.instant());
            document.touch(scope.userId(), clock.instant());
            documents.saveAndFlush(document);
            tellEmployee(employee, document, status, reason);
        });
    }

    /** The person is told in the app (and, for a rejection, by email) what HR decided about their document. */
    private void tellEmployee(Employee employee, PersonDocument document, Status status, String reason) {
        if (employee.getUserId() == null || employee.getUserId().equals(TenantContext.current().userId())) {
            return;
        }
        var type = types.all().get(document.getDocumentTypeId());
        var params = new java.util.HashMap<String, String>();
        params.put("document", label(document, type));
        params.put("reason", reason == null ? "" : reason);
        notifications.send(new Notice(employee.getUserId(),
                status == Status.VERIFIED ? "document.verified.employee" : "document.rejected.employee", params,
                "/me/documents"));
    }

    private void run(Runnable work) {
        try {
            work.run();
        } catch (OptimisticLockingFailureException e) {
            throw new EmployeeException("record.changed");
        }
    }

    private Employee find(UUID employeeId) {
        return employees.findById(employeeId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** For changes: a Company admin changing their own documents is allowed, and the audit log says so. */
    private Rights writeRights(Employee employee) {
        access.noteOwnChange(employee);
        return rights(employee);
    }

    /** On their own record everyone except a Company admin is an ordinary employee: no HR rights over the files. */
    private Rights rights(Employee employee) {
        var own = access.isOwn(employee);
        var blocked = access.ownBlocked(employee);
        return new Rights(own, own || access.reaches(Permission.EMPLOYEE_DOCUMENTS_VIEW, employee),
                !blocked && access.reaches(Permission.EMPLOYEE_DOCUMENTS_MANAGE, employee),
                !blocked && access.reaches(Permission.EMPLOYEE_DOCUMENTS_VERIFY, employee),
                !blocked && access.reaches(Permission.EMPLOYEE_DOCUMENTS_CONFIDENTIAL, employee));
    }

    /** A person who may see this file only because it is their own: no older files, no withdrawn documents. */
    private boolean onlyOwn(Rights rights) {
        return rights.own() && !rights.manage() && !rights.verify() && !rights.confidential()
                && !TenantContext.current().permissions().contains(Permission.EMPLOYEE_DOCUMENTS_VIEW);
    }

    private PersonDocument findActive(UUID employeeId, UUID id, long version) {
        var document = documents.findById(id).filter(d -> d.getEmployeeId().equals(employeeId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (document.getVersion() != version) {
            throw new EmployeeException("record.changed");
        }
        if (!document.isActive()) {
            throw new EmployeeException("document.withdrawn");
        }
        return document;
    }

    private DocumentType usableType(UUID typeId, Rights rights) {
        if (!rights.manage()) {
            throw denied(rights, Permission.EMPLOYEE_DOCUMENTS_MANAGE);
        }
        var type = typeId == null ? null : types.all().get(typeId);
        if (type == null || !type.isActive()) {
            throw new EmployeeException("document.type");
        }
        requireConfidentialAccess(type, rights);
        return type;
    }

    /** The refusal: the own-record message when the person is on their own record, otherwise the missing permission. */
    private static AccessDeniedException denied(Rights rights, Permission permission) {
        return rights.own() ? new OwnRecordException()
                : new AccessDeniedException("Missing permission " + permission.code());
    }

    private static void requireConfidentialAccess(DocumentType type, Rights rights) {
        if (type.isConfidential() && !rights.confidential()) {
            throw new AccessDeniedException("Missing permission " + Permission.EMPLOYEE_DOCUMENTS_CONFIDENTIAL.code());
        }
    }

    private void check(Fields in, DocumentType type) {
        if (in.title() != null && in.title().strip().length() > 200) {
            throw new EmployeeException("document.title");
        }
        if (in.remark() != null && in.remark().strip().length() > 500) {
            throw new EmployeeException("document.remark");
        }
        for (var date : new LocalDate[] {in.issueDate(), in.expiryDate()}) {
            if (date != null && (date.isBefore(JobService.EARLIEST)
                    || date.isAfter(LocalDate.now(clock).plusYears(JobService.MAX_YEARS_AHEAD * 4L)))) {
                throw new EmployeeException("document.date");
            }
        }
        if (in.expiryDate() != null && !type.isHasExpiry()) {
            throw new EmployeeException("document.no-expiry");
        }
        if (in.expiryDate() != null && in.issueDate() != null && in.expiryDate().isBefore(in.issueDate())) {
            throw new EmployeeException("document.expiry-before-issue");
        }
    }

    private static void fill(PersonDocument document, Fields in) {
        document.setTitle(blank(in.title()) ? null : in.title().strip());
        document.setIssueDate(in.issueDate());
        document.setExpiryDate(in.expiryDate());
        document.setRemark(blank(in.remark()) ? null : in.remark().strip());
    }

    private void setFile(PersonDocument document, FileStorage.Saved saved, UUID by) {
        document.setFileId(saved.id());
        document.setFileName(saved.fileName());
        document.setFileUploadedAt(clock.instant());
        document.setFileUploadedBy(by);
    }

    /** A file added by someone who may verify counts as checked; anyone else's waits for verification. */
    private void decide(PersonDocument document, boolean verifiedByUploader, UUID by) {
        document.setStatusReason(null);
        if (verifiedByUploader) {
            document.setStatus(Status.VERIFIED);
            document.setStatusBy(by);
            document.setStatusAt(clock.instant());
        } else {
            document.setStatus(Status.PENDING);
            document.setStatusBy(null);
            document.setStatusAt(null);
        }
    }

    private Map<UUID, UserDirectory.Person> names(Collection<PersonDocument> docs) {
        var ids = new java.util.HashSet<UUID>();
        for (var d : docs) {
            ids.add(d.getFileUploadedBy());
            ids.add(d.getStatusBy());
            ids.add(d.getWithdrawnBy());
        }
        ids.remove(null);
        return ids.isEmpty() ? Map.of() : users.byId(ids);
    }

    private static View view(PersonDocument d, DocumentType type, List<DocumentVersion> older,
            Map<UUID, UserDirectory.Person> people) {
        return new View(d.getId(), d.getVersion(), type.getId(), type.getName(), type.isConfidential(),
                type.isHasExpiry(), d.getTitle(), d.getIssueDate(), d.getExpiryDate(), d.getRemark(), d.getFileName(),
                d.getFileUploadedAt(), name(people, d.getFileUploadedBy()), d.getStatus(), d.getStatusReason(),
                name(people, d.getStatusBy()), d.getStatusAt(), d.isActive(), d.getWithdrawnAt(),
                name(people, d.getWithdrawnBy()),
                older.stream().map(v -> new OlderFile(v.getId(), v.getFileName(), v.getUploadedAt(), v.getReplacedAt())).toList());
    }

    private static String label(PersonDocument document, DocumentType type) {
        return blank(document.getTitle()) ? type.getName() : type.getName() + ": " + document.getTitle();
    }

    private static String name(Map<UUID, UserDirectory.Person> people, UUID id) {
        return id == null || !people.containsKey(id) ? null : people.get(id).fullName();
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}

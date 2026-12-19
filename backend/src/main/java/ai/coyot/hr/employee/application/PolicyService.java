package ai.coyot.hr.employee.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.domain.Policy;
import ai.coyot.hr.employee.domain.Policy.Scope;
import ai.coyot.hr.employee.domain.PolicyVersion;
import ai.coyot.hr.employee.infrastructure.EmployeeRepository;
import ai.coyot.hr.employee.infrastructure.PolicyRepository;
import ai.coyot.hr.employee.infrastructure.PolicyVersionRepository;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The company policy library. HR (policies.manage) adds, changes, replaces and switches off policy files and chooses
 * who sees each one; every employee reads the ones meant for their company, legal company, branch or department.
 * Nothing is deleted: a replaced file is kept for HR. Every download is written to the audit log.
 */
@Service
public class PolicyService {

    static final long MAX_BYTES = 10L * 1024 * 1024;
    static final Set<FileKind> ALLOWED = Set.of(FileKind.PDF, FileKind.PNG, FileKind.JPEG, FileKind.WEBP);
    static final String PURPOSE = "company-policy";

    /** What HR types about a policy (the file comes separately). */
    public record Fields(String title, String note, Scope scopeType, UUID scopeId) {
    }

    @Schema(name = "PolicyOlderFile")
    public record OlderFile(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant replacedAt) {
    }

    /** One policy as HR sees it in Setup. */
    @Schema(name = "PolicyView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            String note,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Scope scopeType,
            UUID scopeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant fileUploadedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OlderFile> olderFiles) {
    }

    /** One policy as an employee sees it. */
    @Schema(name = "MyPolicy")
    public record Mine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
            String note,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fileName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant fileUploadedAt) {
    }

    private final PolicyRepository policies;
    private final PolicyVersionRepository versions;
    private final EmployeeRepository employees;
    private final EmployeeAccess access;
    private final OrganizationLookup organization;
    private final FileStorage files;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    PolicyService(PolicyRepository policies, PolicyVersionRepository versions, EmployeeRepository employees,
            EmployeeAccess access, OrganizationLookup organization, FileStorage files, AuditLog audit,
            TransactionTemplate transaction, Clock clock) {
        this.policies = policies;
        this.versions = versions;
        this.employees = employees;
        this.access = access;
        this.organization = organization;
        this.files = files;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- HR: Setup → Policies -----

    public List<View> list() {
        TenantContext.require(Permission.POLICIES_MANAGE);
        return transaction.execute(tx -> {
            var all = policies.findAllByOrderByTitleAscIdAsc();
            var older = all.isEmpty() ? List.<PolicyVersion>of()
                    : versions.findByPolicyIdInOrderByReplacedAtDesc(all.stream().map(Policy::getId).toList());
            return all.stream().map(p -> view(p, older)).toList();
        });
    }

    public UUID add(Fields in, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.POLICIES_MANAGE);
        check(in);
        var saved = files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES);
        try {
            return transaction.execute(tx -> {
                var policy = new Policy();
                fill(policy, in);
                policy.setFileId(saved.id());
                policy.setFileName(saved.fileName());
                policy.setFileUploadedAt(clock.instant());
                policy.touch(scope.userId(), clock.instant());
                return policies.saveAndFlush(policy).getId();
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
    }

    public void update(UUID id, long version, Fields in) {
        var scope = TenantContext.require(Permission.POLICIES_MANAGE);
        check(in);
        run(() -> transaction.executeWithoutResult(tx -> {
            var policy = find(id, version);
            fill(policy, in);
            policy.touch(scope.userId(), clock.instant());
            policies.saveAndFlush(policy);
        }));
    }

    /** Puts a new file on the policy; the old one is kept in the older files. */
    public void replace(UUID id, long version, String fileName, byte[] bytes) {
        var scope = TenantContext.require(Permission.POLICIES_MANAGE);
        var saved = files.save(PURPOSE, fileName, bytes, ALLOWED, MAX_BYTES);
        try {
            run(() -> transaction.executeWithoutResult(tx -> {
                var policy = find(id, version);
                var now = clock.instant();
                versions.saveAndFlush(new PolicyVersion(policy.getId(), policy.getFileId(), policy.getFileName(),
                        policy.getFileUploadedAt(), now, scope.userId()));
                policy.setFileId(saved.id());
                policy.setFileName(saved.fileName());
                policy.setFileUploadedAt(now);
                policy.touch(scope.userId(), now);
                policies.saveAndFlush(policy);
            }));
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
    }

    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.POLICIES_MANAGE);
        transaction.executeWithoutResult(tx -> {
            var policy = policies.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (policy.isActive() != active) {
                policy.setActive(active);
                policy.touch(scope.userId(), clock.instant());
                policies.saveAndFlush(policy);
            }
        });
    }

    // ----- everyone: Me → Policies -----

    /** The active policies meant for the signed-in person's company, legal company, branch or department. */
    public List<Mine> mine() {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        return transaction.execute(tx -> policies.findByActiveTrueOrderByTitleAscIdAsc().stream()
                .filter(this::meantForMe)
                .map(p -> new Mine(p.getId(), p.getTitle(), p.getNote(), p.getFileName(), p.getFileUploadedAt()))
                .toList());
    }

    /** The current file, or (HR only) an older one. Written to the audit log. */
    public FileStorage.Content download(UUID id, UUID olderFileId) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var manager = scope.permissions().contains(Permission.POLICIES_MANAGE);
        var fileId = transaction.execute(tx -> {
            var policy = policies.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!manager && !(policy.isActive() && meantForMe(policy))) {
                // To everyone else a policy that is not meant for them simply does not exist.
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            var file = policy.getFileId();
            if (olderFileId != null) {
                if (!manager) {
                    throw new AccessDeniedException("Missing permission " + Permission.POLICIES_MANAGE.code());
                }
                file = versions.findByPolicyIdInOrderByReplacedAtDesc(List.of(id)).stream()
                        .filter(v -> v.getId().equals(olderFileId)).findFirst()
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)).getFileId();
            }
            audit.recordAccess("Policy", id, "policy “" + policy.getTitle() + "”");
            return file;
        });
        return files.read(fileId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // ----- inside -----

    private boolean meantForMe(Policy policy) {
        if (policy.getScopeType() == Scope.COMPANY) {
            return true;
        }
        var me = employees.findByUserId(TenantContext.current().userId());
        if (me.isEmpty()) {
            return false;
        }
        return access.currentJob(me.get().getId()).map(job -> switch (policy.getScopeType()) {
            case LEGAL_ENTITY -> policy.getScopeId().equals(job.getLegalEntityId());
            case BRANCH -> policy.getScopeId().equals(job.getLocationId());
            case DEPARTMENT -> policy.getScopeId().equals(job.getDepartmentId());
            case COMPANY -> true;
        }).orElse(false);
    }

    private Policy find(UUID id, long version) {
        var policy = policies.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (policy.getVersion() != version) {
            throw new EmployeeException("record.changed");
        }
        return policy;
    }

    private void run(Runnable work) {
        try {
            work.run();
        } catch (OptimisticLockingFailureException e) {
            throw new EmployeeException("record.changed");
        }
    }

    private void check(Fields in) {
        if (in.title() == null || in.title().isBlank() || in.title().strip().length() > 200) {
            throw new EmployeeException("policy.title");
        }
        if (in.note() != null && in.note().strip().length() > 500) {
            throw new EmployeeException("policy.note");
        }
        if (in.scopeType() == null || (in.scopeType() == Scope.COMPANY) != (in.scopeId() == null)) {
            throw new EmployeeException("policy.scope");
        }
        if (in.scopeId() != null) {
            var known = switch (in.scopeType()) {
                case LEGAL_ENTITY -> organization.hasAllLegalEntities(List.of(in.scopeId()));
                case BRANCH -> organization.hasAllBranches(List.of(in.scopeId()));
                case DEPARTMENT -> organization.hasAllDepartments(List.of(in.scopeId()));
                case COMPANY -> true;
            };
            if (!known) {
                throw new EmployeeException("policy.scope");
            }
        }
    }

    private static void fill(Policy policy, Fields in) {
        policy.setTitle(in.title().strip());
        policy.setNote(in.note() == null || in.note().isBlank() ? null : in.note().strip());
        policy.setScopeType(in.scopeType());
        policy.setScopeId(in.scopeId());
    }

    private static View view(Policy p, List<PolicyVersion> older) {
        return new View(p.getId(), p.getVersion(), p.getTitle(), p.getNote(), p.getScopeType(), p.getScopeId(),
                p.getFileName(), p.getFileUploadedAt(), p.isActive(),
                older.stream().filter(v -> v.getPolicyId().equals(p.getId()))
                        .map(v -> new OlderFile(v.getId(), v.getFileName(), v.getReplacedAt())).toList());
    }
}

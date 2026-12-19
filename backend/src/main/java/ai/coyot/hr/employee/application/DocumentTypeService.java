package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.DocumentType;
import ai.coyot.hr.employee.infrastructure.DocumentTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.CompanyCreated;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The kinds of document a company keeps: which expire, which are confidential, and which employment types must have
 * them. New companies start with the fourteen kinds from the requirements.
 */
@Service
public class DocumentTypeService {

    static final int MOST_TYPES = 100;

    /** Name, expires, confidential. In the order they are shown. */
    private record Starting(String name, boolean hasExpiry, boolean confidential) {
    }

    private static final List<Starting> STARTING = List.of(
            new Starting("Qualification certificates", true, false),
            new Starting("Identity documents", true, false),
            new Starting("Address proof", false, false),
            new Starting("Employment agreements", true, false),
            new Starting("Appointment letters", false, false),
            new Starting("Promotion letters", false, false),
            new Starting("Salary revision letters", false, false),
            new Starting("Warning letters", false, true),
            new Starting("Experience certificates", false, false),
            new Starting("Relieving letters", false, false),
            new Starting("Resignation letters", false, true),
            new Starting("Performance evaluation records", false, true),
            new Starting("Background verification records", true, true),
            new Starting("Employee policy acknowledgements", false, false));

    @Schema(name = "DocumentTypeView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasExpiry,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean confidential,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int sortOrder,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> mandatoryFor) {
    }

    public record Details(String name, boolean hasExpiry, boolean confidential, int sortOrder,
            List<UUID> mandatoryFor) {
    }

    private final DocumentTypeRepository types;
    private final OrganizationLookup organization;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DocumentTypeService(DocumentTypeRepository types, OrganizationLookup organization, JdbcTemplate jdbc,
            TransactionTemplate transaction, Clock clock) {
        this.types = types;
        this.organization = organization;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
    }

    /**
     * The type with this name (any case); made on the spot when the company has none, so letters such as NOC always
     * have a place. Run inside a transaction.
     */
    DocumentType ensure(String name) {
        return types.findAllByOrderBySortOrderAscNameAscIdAsc().stream()
                .filter(t -> t.getName().equalsIgnoreCase(name)).findFirst().orElseGet(() -> {
                    var type = new DocumentType();
                    type.setName(name);
                    type.setSortOrder(100);
                    type.touch(TenantContext.current().userId(), clock.instant());
                    return types.saveAndFlush(type);
                });
    }

    /** Gives a new company its starting types, in the transaction that creates it. */
    @EventListener
    void addStarting(CompanyCreated event) {
        var order = 1;
        for (var type : STARTING) {
            jdbc.update("""
                    insert into document_types (id, tenant_id, name, has_expiry, confidential, sort_order, created_at,
                                                updated_at, version)
                    values (uuidv7(), ?, ?, ?, ?, ?, now(), now(), 0)
                    """, event.companyId(), type.name(), type.hasExpiry(), type.confidential(), order++);
        }
    }

    /**
     * The types the person may use when adding a document. The manager of types also gets the switched-off ones;
     * confidential types only reach people who may see confidential documents.
     */
    public List<View> list() {
        var scope = TenantContext.current();
        var manager = scope.permissions().contains(Permission.DOCUMENT_TYPES_MANAGE);
        var confidential = manager || scope.permissions().contains(Permission.EMPLOYEE_DOCUMENTS_CONFIDENTIAL);
        if (!manager && !scope.permissions().contains(Permission.EMPLOYEE_DOCUMENTS_VIEW)
                && !scope.permissions().contains(Permission.EMPLOYEE_DOCUMENTS_MANAGE)) {
            TenantContext.require(Permission.DOCUMENT_TYPES_MANAGE);
        }
        return transaction.execute(tx -> {
            var mandatory = mandatory();
            return types.findAllByOrderBySortOrderAscNameAscIdAsc().stream()
                    .filter(t -> manager || t.isActive())
                    .filter(t -> confidential || !t.isConfidential())
                    .map(t -> view(t, mandatory)).toList();
        });
    }

    public UUID save(UUID id, Long version, Details details) {
        var scope = TenantContext.require(Permission.DOCUMENT_TYPES_MANAGE);
        var name = details.name() == null ? "" : details.name().strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new EmployeeException("documenttype.invalid");
        }
        var wanted = details.mandatoryFor() == null ? Set.<UUID>of() : new HashSet<>(details.mandatoryFor());
        try {
            return transaction.execute(tx -> {
                DocumentType type;
                if (id == null) {
                    if (types.count() >= MOST_TYPES) {
                        throw new EmployeeException("documenttype.too-many");
                    }
                    type = new DocumentType();
                } else {
                    type = types.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                    if (!type.getVersion().equals(version)) {
                        throw new EmployeeException("record.changed");
                    }
                }
                var already = id == null ? Set.<UUID>of() : mandatory().getOrDefault(id, Set.of());
                for (var employmentType : wanted) {
                    // A type that is switched off can stay ticked where it already was, but cannot be newly ticked.
                    var active = organization.employmentTypeActive(employmentType);
                    if (active.isEmpty() || (!active.get() && !already.contains(employmentType))) {
                        throw new EmployeeException("documenttype.employment-type");
                    }
                }
                type.setName(name);
                type.setHasExpiry(details.hasExpiry());
                type.setConfidential(details.confidential());
                type.setSortOrder(details.sortOrder());
                type.touch(scope.userId(), clock.instant());
                var saved = types.saveAndFlush(type);
                jdbc.update("delete from document_type_mandatory where document_type_id = ?", saved.getId());
                for (var employmentType : wanted) {
                    jdbc.update("insert into document_type_mandatory (document_type_id, employment_type_id) values (?, ?)",
                            saved.getId(), employmentType);
                }
                return saved.getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new EmployeeException("documenttype.name-taken");
        }
    }

    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.DOCUMENT_TYPES_MANAGE);
        transaction.executeWithoutResult(tx -> {
            var type = types.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            type.setActive(active);
            type.touch(scope.userId(), clock.instant());
        });
    }

    // ----- for the document service -----

    /** For each document type, the employment types it is mandatory for. Run inside a transaction. */
    Map<UUID, Set<UUID>> mandatory() {
        var out = new HashMap<UUID, Set<UUID>>();
        jdbc.query("select document_type_id, employment_type_id from document_type_mandatory", row -> {
            out.computeIfAbsent(row.getObject(1, UUID.class), k -> new HashSet<>()).add(row.getObject(2, UUID.class));
        });
        return out;
    }

    Map<UUID, DocumentType> all() {
        var out = new HashMap<UUID, DocumentType>();
        types.findAll().forEach(t -> out.put(t.getId(), t));
        return out;
    }

    private static View view(DocumentType t, Map<UUID, Set<UUID>> mandatory) {
        return new View(t.getId(), t.getVersion(), t.getName(), t.isHasExpiry(), t.isConfidential(), t.isActive(),
                t.getSortOrder(), List.copyOf(mandatory.getOrDefault(t.getId(), Set.of())));
    }
}

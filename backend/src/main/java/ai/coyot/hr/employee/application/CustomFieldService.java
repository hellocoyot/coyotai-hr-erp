package ai.coyot.hr.employee.application;

import ai.coyot.hr.employee.domain.CustomField;
import ai.coyot.hr.employee.infrastructure.CustomFieldRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** The fields a company adds to employee profiles, and the checking of what is typed into them. */
@Service
public class CustomFieldService {

    static final int MOST_FIELDS = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> VALUES = new TypeReference<>() {
    };

    @Schema(name = "CustomFieldView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) CustomField.Type type,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> choices,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean required,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int sortOrder) {
    }

    public record Details(String name, CustomField.Type type, List<String> choices, boolean required,
            int sortOrder) {
    }

    private final CustomFieldRepository fields;
    private final TransactionTemplate transaction;
    private final Clock clock;

    CustomFieldService(CustomFieldRepository fields, TransactionTemplate transaction, Clock clock) {
        this.fields = fields;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Active fields for the employee form; the manager of fields also gets the switched-off ones. */
    public List<View> list() {
        var scope = TenantContext.current();
        var manager = scope.permissions().contains(Permission.CUSTOM_FIELDS_MANAGE);
        if (!manager && !scope.permissions().contains(Permission.EMPLOYEE_VIEW)
                && !scope.permissions().contains(Permission.EMPLOYEE_CREATE)) {
            TenantContext.require(Permission.CUSTOM_FIELDS_MANAGE);
        }
        return transaction.execute(tx -> fields.findAllByOrderBySortOrderAscNameAscIdAsc().stream()
                .filter(f -> manager || f.isActive()).map(CustomFieldService::view).toList());
    }

    public UUID save(UUID id, Long version, Details details) {
        var scope = TenantContext.require(Permission.CUSTOM_FIELDS_MANAGE);
        var name = details.name() == null ? "" : details.name().strip();
        if (name.isEmpty() || name.length() > 100 || details.type() == null) {
            throw new EmployeeException("customfield.invalid");
        }
        var choices = details.choices() == null ? List.<String>of() : details.choices().stream()
                .map(String::strip).filter(c -> !c.isEmpty()).distinct().toList();
        if (details.type() == CustomField.Type.DROPDOWN && (choices.isEmpty() || choices.size() > 50
                || choices.stream().anyMatch(c -> c.length() > 100))) {
            throw new EmployeeException("customfield.choices");
        }
        try {
            return transaction.execute(tx -> {
                CustomField field;
                if (id == null) {
                    if (fields.count() >= MOST_FIELDS) {
                        throw new EmployeeException("customfield.too-many");
                    }
                    field = new CustomField();
                } else {
                    field = fields.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
                    if (!field.getVersion().equals(version)) {
                        throw new EmployeeException("record.changed");
                    }
                    if (field.getFieldType() != details.type()) {
                        // Values already typed would no longer fit.
                        throw new EmployeeException("customfield.type-fixed");
                    }
                }
                field.setName(name);
                field.setFieldType(details.type());
                field.setOptions(details.type() == CustomField.Type.DROPDOWN ? String.join("\n", choices) : null);
                field.setRequired(details.required());
                field.setSortOrder(details.sortOrder());
                field.touch(scope.userId(), clock.instant());
                return fields.saveAndFlush(field).getId();
            });
        } catch (DataIntegrityViolationException e) {
            throw new EmployeeException("customfield.name-taken");
        }
    }

    public void setActive(UUID id, boolean active) {
        var scope = TenantContext.require(Permission.CUSTOM_FIELDS_MANAGE);
        transaction.executeWithoutResult(tx -> {
            var field = fields.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            field.setActive(active);
            field.touch(scope.userId(), clock.instant());
        });
    }

    /**
     * Checks what was typed and returns the values to store (as JSON text). Only active fields can be changed;
     * values of switched-off fields stay as they were. Run inside the transaction that saves the employee.
     */
    String clean(Map<String, String> submitted, String stored) {
        var result = new LinkedHashMap<String, String>(read(stored));
        var typed = submitted == null ? Map.<String, String>of() : submitted;
        var known = new LinkedHashMap<String, CustomField>();
        fields.findAll().forEach(f -> known.put(f.getId().toString(), f));
        for (var key : typed.keySet()) {
            if (!known.containsKey(key)) {
                throw new EmployeeException("customfield.unknown");
            }
        }
        for (var entry : known.entrySet()) {
            var field = entry.getValue();
            if (!field.isActive()) {
                continue;
            }
            // A field left out of the request keeps its value; to clear it, send an empty value.
            var supplied = typed.containsKey(entry.getKey());
            var value = supplied ? field.clean(typed.get(entry.getKey())) : result.getOrDefault(entry.getKey(), "");
            if (value == null) {
                throw new EmployeeException("customfield.value");
            }
            if (value.isEmpty()) {
                if (field.isRequired()) {
                    throw new EmployeeException("customfield.required");
                }
                result.remove(entry.getKey());
            } else {
                result.put(entry.getKey(), value);
            }
        }
        return JSON.writeValueAsString(result);
    }

    /** Whether the company has a switched-on custom field that must be filled (an import cannot fill it). */
    boolean hasRequiredField() {
        return fields.findAll().stream().anyMatch(f -> f.isActive() && f.isRequired());
    }

    static Map<String, String> read(String stored) {
        return stored == null || stored.isBlank() ? Map.of() : JSON.readValue(stored, VALUES);
    }

    private static View view(CustomField f) {
        return new View(f.getId(), f.getVersion(), f.getName(), f.getFieldType(), f.choices(), f.isRequired(),
                f.isActive(), f.getSortOrder());
    }
}

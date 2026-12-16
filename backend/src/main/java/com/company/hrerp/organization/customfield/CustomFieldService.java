package com.company.hrerp.organization.customfield;

import com.company.hrerp.employee.EmployeeRepository;
import com.company.hrerp.identity.authorization.AccessService;
import com.company.hrerp.infrastructure.tenancy.TenantTransactions;
import com.company.hrerp.platform.tenant.TenantMembershipRepository.Membership;
import com.company.hrerp.shared.audit.AuditService;
import com.company.hrerp.shared.exception.ApiException;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Extra fields a company adds to its employee records. A field is never deleted and its key and type never
 * change, so stored values stay meaningful; an unused field is made inactive.
 */
@Service
public class CustomFieldService {
    public record Field(UUID id, String key, String label, String type, boolean required, String status,
            String defaultValue, List<String> options, int displayOrder, long version) {}
    public record Input(@NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{1,39}") String key, @NotBlank @Size(max = 100) String label,
            @NotNull @Pattern(regexp = "TEXT|TEXTAREA|NUMBER|DATE|DROPDOWN|CHECKBOX") String type, boolean required,
            @NotNull @Pattern(regexp = "ACTIVE|INACTIVE") String status, @Size(max = 2000) String defaultValue,
            @NotNull @Size(max = 50) List<@NotBlank @Size(max = 100) String> options,
            @Min(0) @Max(10000) int displayOrder, @NotNull @PositiveOrZero Long version) {}
    /** {@code values} holds only what was saved for the employee, by field key. */
    public record EmployeeFields(List<Field> fields, Map<String, String> values) {}
    private static final int MAX_FIELDS = 100;

    private final TenantTransactions tenants;
    private final JdbcTemplate jdbc;
    private final AccessService access;
    private final AuditService audit;
    private final EmployeeRepository employees;
    public CustomFieldService(TenantTransactions tenants, JdbcTemplate jdbc, AccessService access, AuditService audit,
            EmployeeRepository employees) {
        this.tenants = tenants; this.jdbc = jdbc; this.access = access; this.audit = audit; this.employees = employees;
    }

    public List<Field> list(UUID tenant) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "configuration.manage");
            return fields(tenant, false);
        });
    }

    public Field save(UUID tenant, UUID id, Input input) {
        return tenants.inTenant(tenant, actor -> {
            access.require(tenant, "configuration.manage");
            List<String> options = input.options().stream().map(String::trim).distinct().toList();
            if (input.type().equals("DROPDOWN") == options.isEmpty())
                throw invalid("A dropdown needs at least one option; other field types have none.");
            String defaultValue = input.defaultValue() == null || input.defaultValue().isBlank() ? null
                    : value(input.label(), input.type(), options, input.defaultValue());
            UUID target = id == null ? UUID.randomUUID() : id;
            String[] array = options.toArray(String[]::new);
            if (id == null) {
                if (jdbc.queryForObject("SELECT count(*) FROM custom_fields WHERE tenant_id=?", Integer.class, tenant) >= MAX_FIELDS)
                    throw invalid("A company can have at most " + MAX_FIELDS + " custom fields.");
                if (Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM custom_fields WHERE tenant_id=? AND entity_type='EMPLOYEE' AND field_key=?)",
                        Boolean.class, tenant, input.key())))
                    throw new ApiException(HttpStatus.CONFLICT, "CUSTOM_FIELD_EXISTS", "A field with this key already exists.");
                jdbc.update("""
                    INSERT INTO custom_fields(id,tenant_id,entity_type,field_key,label,field_type,required,status,default_value,options,display_order)
                    VALUES(?,?,'EMPLOYEE',?,?,?,?,?,?,?,?)""", target, tenant, input.key(), input.label().trim(), input.type(),
                        input.required(), input.status(), defaultValue, array, input.displayOrder());
            } else {
                Field current = fields(tenant, false).stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "CUSTOM_FIELD_NOT_FOUND", "This field is not available."));
                if (!current.key().equals(input.key()) || !current.type().equals(input.type()))
                    throw invalid("A field's key and type cannot be changed. Make it inactive and add a new field.");
                if (jdbc.update("""
                        UPDATE custom_fields SET label=?,required=?,status=?,default_value=?,options=?,display_order=?,version=version+1
                        WHERE tenant_id=? AND id=? AND version=?""", input.label().trim(), input.required(), input.status(),
                        defaultValue, array, input.displayOrder(), tenant, id, input.version()) != 1)
                    throw new ApiException(HttpStatus.CONFLICT, "STALE_RECORD", "Reload the field before saving.");
            }
            audit.record(actor, id == null ? "custom_field.created" : "custom_field.updated", target, "field: " + input.key());
            return fields(tenant, false).stream().filter(f -> f.id().equals(target)).findFirst().orElseThrow();
        });
    }

    public EmployeeFields employee(UUID tenant, UUID employee) {
        return tenants.inScopedTenant(tenant, actor -> {
            access.require(tenant, "employee.profile.view");
            visible(actor, employee);
            return employeeFields(tenant, employee);
        });
    }

    /** Replaces the employee's values for all active fields. Values of inactive fields are left as they are. */
    public EmployeeFields saveEmployee(UUID tenant, UUID employee, Map<String, String> values) {
        return tenants.inScopedTenant(tenant, actor -> {
            access.require(tenant, "employee.profile.view");
            access.require(tenant, "employee.profile.update");
            visible(actor, employee);
            List<Field> active = fields(tenant, true);
            Set<String> unknown = new TreeSet<>(values.keySet());
            active.forEach(f -> unknown.remove(f.key()));
            if (!unknown.isEmpty()) throw invalid("Unknown or inactive field: " + String.join(", ", unknown));
            Map<String, String> before = employeeFields(tenant, employee).values();
            List<String> changed = new ArrayList<>();
            for (Field field : active) {
                String raw = values.get(field.key());
                String clean = raw == null || raw.isBlank() ? null : value(field.label(), field.type(), field.options(), raw);
                // A required checkbox means it has to be ticked.
                if (field.required() && (clean == null || field.type().equals("CHECKBOX") && !clean.equals("true")))
                    throw invalid(field.label() + " is required.");
                if (Objects.equals(before.get(field.key()), clean)) continue;
                changed.add(field.key());
                if (clean == null) jdbc.update("DELETE FROM employee_custom_values WHERE tenant_id=? AND employee_id=? AND field_id=?",
                        tenant, employee, field.id());
                else jdbc.update("""
                    INSERT INTO employee_custom_values(tenant_id,employee_id,field_id,value) VALUES(?,?,?,?)
                    ON CONFLICT(tenant_id,employee_id,field_id) DO UPDATE SET value=excluded.value,updated_at=now()""",
                        tenant, employee, field.id(), clean);
            }
            // Field names only: the values may be personal information.
            if (!changed.isEmpty()) audit.record(actor, "employee.custom_fields.updated", employee, "changed: " + String.join(", ", changed));
            return employeeFields(tenant, employee);
        });
    }

    private void visible(Membership actor, UUID employee) {
        if (employees.find(actor, employee).isEmpty())
            throw new ApiException(HttpStatus.NOT_FOUND, "EMPLOYEE_NOT_FOUND", "Employee not found in your authorized scope.");
    }
    private EmployeeFields employeeFields(UUID tenant, UUID employee) {
        List<Field> active = fields(tenant, true);
        Map<String, String> values = new LinkedHashMap<>();
        jdbc.query("""
            SELECT f.field_key,v.value FROM employee_custom_values v JOIN custom_fields f ON f.tenant_id=v.tenant_id AND f.id=v.field_id
            WHERE v.tenant_id=? AND v.employee_id=? AND f.status='ACTIVE'""",
                r -> { values.put(r.getString(1), r.getString(2)); }, tenant, employee);
        return new EmployeeFields(active, values);
    }
    private List<Field> fields(UUID tenant, boolean activeOnly) {
        return jdbc.query("SELECT * FROM custom_fields WHERE tenant_id=?" + (activeOnly ? " AND status='ACTIVE'" : "")
                + " ORDER BY display_order,lower(label),id", (r, n) -> new Field(r.getObject("id", UUID.class),
                r.getString("field_key"), r.getString("label"), r.getString("field_type"), r.getBoolean("required"),
                r.getString("status"), r.getString("default_value"),
                List.of((String[]) r.getArray("options").getArray()), r.getInt("display_order"), r.getLong("version")), tenant);
    }
    private static String value(String label, String type, List<String> options, String raw) {
        String text = raw.trim();
        switch (type) {
            case "TEXT" -> { if (text.length() <= 200 && !text.contains("\n")) return text; }
            case "TEXTAREA" -> { if (text.length() <= 2000) return text; }
            case "NUMBER" -> { if (text.matches("-?\\d{1,15}(\\.\\d{1,6})?")) return new BigDecimal(text).toPlainString(); }
            case "DATE" -> {
                try {
                    LocalDate date = LocalDate.parse(text);
                    if (date.getYear() >= 1900 && date.getYear() <= 2200) return date.toString();
                } catch (DateTimeParseException ignored) {
                    // reported below
                }
            }
            case "DROPDOWN" -> { if (options.contains(text)) return text; }
            default -> { if (text.equals("true") || text.equals("false")) return text; }
        }
        throw invalid("Enter a valid value for " + label + ".");
    }
    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "CUSTOM_FIELD_VALIDATION_FAILED", message);
    }
}

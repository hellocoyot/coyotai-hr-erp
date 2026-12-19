package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;

/** A field a company adds to employee profiles. */
@Audited("Custom field")
@Entity
@Table(name = "custom_fields")
public class CustomField extends EmployeeRecord {

    public enum Type { TEXT, NUMBER, DATE, DROPDOWN, YES_NO }

    private String entityType = "EMPLOYEE";
    private String name;
    @Enumerated(EnumType.STRING)
    private Type fieldType;
    private String options;
    private boolean required;
    private boolean active = true;
    private int sortOrder;

    /** The cleaned value as it is stored, or null when the value is not allowed for this kind of field. */
    public String clean(String value) {
        var text = value == null ? "" : value.strip();
        try {
            return switch (fieldType) {
                case TEXT -> text.length() <= 500 ? text : null;
                case NUMBER -> text.isEmpty() ? text : new BigDecimal(text).toPlainString();
                case DATE -> text.isEmpty() ? text : LocalDate.parse(text).toString();
                case DROPDOWN -> text.isEmpty() || choices().contains(text) ? text : null;
                case YES_NO -> text.isEmpty() || text.equals("true") || text.equals("false") ? text : null;
            };
        } catch (NumberFormatException | DateTimeParseException e) {
            return null;
        }
    }

    public List<String> choices() {
        return options == null ? List.of() : Arrays.stream(options.split("\\R")).map(String::strip)
                .filter(line -> !line.isEmpty()).distinct().toList();
    }

    public String getName() { return name; }
    public void setName(String value) { name = value.strip(); }
    public Type getFieldType() { return fieldType; }
    public void setFieldType(Type value) { fieldType = value; }
    public String getOptions() { return options; }
    public void setOptions(String value) { options = value; }
    public boolean isRequired() { return required; }
    public void setRequired(boolean value) { required = value; }
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active = value; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int value) { sortOrder = value; }
}

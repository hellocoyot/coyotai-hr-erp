package ai.coyot.hr.selfservice.application;

import ai.coyot.hr.employee.application.EmployeeService;
import ai.coyot.hr.employee.application.EmployeeService.SelfField;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.ApprovalFinished;
import ai.coyot.hr.workflow.ApprovalType;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/**
 * "Ask HR to change my details". The request goes through the approval engine (default: the HR manager decides; the
 * company can set its own chain). When it is approved the changed fields are applied to the person's record.
 */
@Service
public class ProfileChangeService {

    public static final String TYPE = "profile.change";

    /** Payload keys are the words the approver reads; this is how they map back to fields. */
    private static final Map<SelfField, String> LABELS = labels();

    @Schema(name = "SelfChangeField")
    public record FieldView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SelfField field,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String value) {
    }

    @Schema(name = "SelfChangeOptions")
    public record Options(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<FieldView> fields,
            /** A request that is still open (waiting or sent back), if any. */
            UUID openRequestId) {
    }

    private final EmployeeService employees;
    private final Approvals approvals;

    ProfileChangeService(EmployeeService employees, Approvals approvals) {
        this.employees = employees;
        this.approvals = approvals;
    }

    /** The fields a person may ask to change, with what they hold now, and whether a request is already open. */
    public Options options() {
        signedIn();
        var fields = employees.ownSelfValues().entrySet().stream()
                .map(e -> new FieldView(e.getKey(), e.getValue())).toList();
        return new Options(fields, open());
    }

    /** Sends the changes for approval. Only fields that really differ are sent. Returns the request's id. */
    public UUID request(Map<SelfField, String> asked) {
        signedIn();
        if (asked == null || asked.isEmpty()) {
            throw new SelfServiceException("selfservice.no-change");
        }
        if (open() != null) {
            throw new SelfServiceException("selfservice.change-open");
        }
        var now = employees.ownSelfValues();
        var changes = new EnumMap<SelfField, String>(SelfField.class);
        asked.forEach((field, value) -> {
            var wanted = value == null ? "" : value.strip();
            if (!wanted.equals(now.get(field))) {
                changes.put(field, wanted);
            }
        });
        if (changes.isEmpty()) {
            throw new SelfServiceException("selfservice.no-change");
        }
        employees.checkSelfChange(changes); // the same rules as every other save
        var payload = new LinkedHashMap<String, String>();
        var summary = new StringBuilder();
        changes.forEach((field, value) -> {
            payload.put(LABELS.get(field), value);
            summary.append(LABELS.get(field)).append(": ").append(show(now.get(field))).append(" → ")
                    .append(show(value)).append('\n');
        });
        return approvals.submit(new Approvals.Submission(TYPE, "Change of personal details",
                summary.toString().strip(), employeeId().toString(), payload));
    }

    /** When HR approves, the fields are changed on the person's record, in the same step as the approval. */
    @EventListener
    void approved(ApprovalFinished event) {
        if (!TYPE.equals(event.type()) || event.outcome() != ApprovalFinished.Outcome.APPROVED) {
            return;
        }
        var changes = new EnumMap<SelfField, String>(SelfField.class);
        event.payload().forEach((label, value) -> LABELS.entrySet().stream()
                .filter(e -> e.getValue().equals(label)).findFirst().ifPresent(e -> changes.put(e.getKey(), value)));
        if (!changes.isEmpty()) {
            employees.applyApprovedChange(UUID.fromString(event.subjectRef()), changes);
        }
    }

    private UUID open() {
        return approvals.mine(0, 100).items().stream()
                .filter(r -> TYPE.equals(r.type()) && (r.status().equals("PENDING") || r.status().equals("SENT_BACK")))
                .map(Approvals.RequestView::id).findFirst().orElse(null);
    }

    private UUID employeeId() {
        return employees.me().id();
    }

    private static void signedIn() {
        if (TenantContext.current().tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
    }

    private static String show(String value) {
        return value == null || value.isBlank() ? "(empty)" : value;
    }

    private static Map<SelfField, String> labels() {
        var out = new EnumMap<SelfField, String>(SelfField.class);
        out.put(SelfField.CONTACT_NUMBER, "Phone number");
        out.put(SelfField.PERSONAL_EMAIL, "Personal email");
        out.put(SelfField.RESIDENTIAL_ADDRESS, "Current address");
        out.put(SelfField.PERMANENT_ADDRESS, "Permanent address");
        out.put(SelfField.EMERGENCY_CONTACT_NAME, "Emergency contact name");
        out.put(SelfField.EMERGENCY_CONTACT_RELATIONSHIP, "Emergency contact relationship");
        out.put(SelfField.EMERGENCY_CONTACT_PHONE, "Emergency contact phone");
        out.put(SelfField.MARITAL_STATUS, "Marital status");
        out.put(SelfField.BLOOD_GROUP, "Blood group");
        return out;
    }

    /** The kind of request, so the company can set who approves it (default: the HR manager). */
    @Configuration
    static class Types {

        @Bean
        ApprovalType profileChange() {
            return new ApprovalType(TYPE, "Change of personal details", false, List.of(),
                    List.of(new StepDef(StepKind.ROLE, "HR_MANAGER", null, null, null, null, null)));
        }
    }
}

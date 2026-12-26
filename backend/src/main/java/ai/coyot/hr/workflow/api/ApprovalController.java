package ai.coyot.hr.workflow.api;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.ApprovalChains;
import ai.coyot.hr.workflow.ApprovalDelegations;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
import ai.coyot.hr.workflow.WorkflowException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Approvals. Everyone in the company may send requests and decide what is waiting for them; the engine decides
 * who may decide what. Changing the chains needs workflow.manage.
 */
@RestController
@RequestMapping("/api/v1/approvals")
class ApprovalController {

    record NewRequest(@NotBlank @Size(max = 60) String type, @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String summary) {
    }

    record Resend(@NotBlank @Size(max = 200) String title, @Size(max = 2000) String summary) {
    }

    record Note(@Size(max = 2000) String note) {
    }

    /** @param choice what is chosen, for a request that offers a choice */
    record Approve(@Size(max = 2000) String note, @Size(max = 30) String choice) {
    }

    record Created(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    record Count(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count) {
    }

    record TypeView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label) {
    }

    record PersonView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
    }

    record NewStandIn(@NotNull UUID personId, @NotNull LocalDate startsOn, @NotNull LocalDate endsOn) {
    }

    record StepBody(@NotNull StepKind kind, String builtin, UUID roleId, UUID userId, String conditionField,
            String conditionOp, String conditionValue) {
    }

    record ChainBody(@NotNull List<@Valid StepBody> steps) {
    }

    /** Different steps for some requests: an empty list means all, and at least one list must not be empty. */
    record GroupBody(@NotNull @Size(max = 500) List<@NotNull UUID> branchIds,
            @NotNull @Size(max = 500) List<@NotNull UUID> departmentIds,
            @NotNull @Size(max = 100) List<@NotBlank @Size(max = 60) String> kindIds,
            @NotNull List<@Valid StepBody> steps) {
        ApprovalChains.For who() {
            return new ApprovalChains.For(branchIds.stream().distinct().toList(),
                    departmentIds.stream().distinct().toList(), kindIds.stream().distinct().toList());
        }
    }

    record GroupOrder(@NotNull @Size(max = 100) List<@NotNull UUID> ids) {
    }

    private final Approvals approvals;
    private final ApprovalChains chains;
    private final ApprovalDelegations delegations;
    private final RoleLookup roles;

    ApprovalController(Approvals approvals, ApprovalChains chains, ApprovalDelegations delegations,
            RoleLookup roles) {
        this.approvals = approvals;
        this.chains = chains;
        this.delegations = delegations;
        this.roles = roles;
    }

    // ----- lists -----

    @GetMapping("/inbox")
    Approvals.Page inbox(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return approvals.inbox(Math.max(0, page), clamp(size));
    }

    @GetMapping("/inbox/count")
    Count inboxCount() {
        return new Count(approvals.inboxCount());
    }

    @GetMapping("/mine")
    Approvals.Page mine(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return approvals.mine(Math.max(0, page), clamp(size));
    }

    @GetMapping("/decided")
    Approvals.Page decided(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return approvals.decidedByMe(Math.max(0, page), clamp(size));
    }

    @GetMapping("/{id}")
    Approvals.Detail detail(@PathVariable UUID id) {
        return approvals.detail(id);
    }

    // ----- sending and deciding -----

    @GetMapping("/types")
    List<TypeView> types() {
        return chains.startableTypes().stream().map(t -> new TypeView(t.code(), t.label())).toList();
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    Created send(@Valid @RequestBody NewRequest body) {
        if (!chains.type(body.type()).startable()) {
            throw new WorkflowException("approval.type.unknown");
        }
        return new Created(approvals.submit(new Approvals.Submission(body.type(), body.title(), body.summary(), null,
                Map.of())));
    }

    @PostMapping("/{id}/resubmit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resubmit(@PathVariable UUID id, @Valid @RequestBody Resend body) {
        approvals.resubmit(id, body.title(), body.summary(), null);
    }

    @PostMapping("/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approve(@PathVariable UUID id, @Valid @RequestBody(required = false) Approve body) {
        approvals.approve(id, body == null ? null : body.note(), body == null ? null : body.choice());
    }

    @PostMapping("/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reject(@PathVariable UUID id, @Valid @RequestBody(required = false) Note body) {
        approvals.reject(id, body == null ? null : body.note());
    }

    @PostMapping("/{id}/send-back")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void sendBack(@PathVariable UUID id, @Valid @RequestBody(required = false) Note body) {
        approvals.sendBack(id, body == null ? null : body.note());
    }

    @PostMapping("/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable UUID id) {
        approvals.cancel(id);
    }

    @PostMapping("/{id}/comment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void comment(@PathVariable UUID id, @Valid @RequestBody Note body) {
        approvals.comment(id, body.note());
    }

    // ----- stand-ins -----

    @GetMapping("/people")
    List<PersonView> people() {
        return approvals.people().stream().map(p -> new PersonView(p.id(), p.name()))
                .sorted(java.util.Comparator.comparing(p -> p.name().toLowerCase())).toList();
    }

    @GetMapping("/stand-ins")
    ApprovalDelegations.Mine standIns() {
        return delegations.mine();
    }

    @PostMapping("/stand-ins")
    @ResponseStatus(HttpStatus.CREATED)
    Created addStandIn(@Valid @RequestBody NewStandIn body) {
        return new Created(delegations.add(body.personId(), body.startsOn(), body.endsOn()));
    }

    @DeleteMapping("/stand-ins/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeStandIn(@PathVariable UUID id) {
        delegations.remove(id);
    }

    // ----- chains (workflow.manage) -----

    @GetMapping("/chains")
    List<ApprovalChains.ChainSetting> chains() {
        return chains.settings();
    }

    @GetMapping("/chains/roles")
    List<RoleLookup.Choice> chainRoles() {
        TenantContext.require(Permission.WORKFLOW_MANAGE);
        return roles.choices();
    }

    @PutMapping("/chains/{type}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveChain(@PathVariable String type, @Valid @RequestBody ChainBody body) {
        chains.save(type, defs(body.steps()));
    }

    @GetMapping("/chains/places")
    ApprovalChains.PlaceChoices chainPlaces() {
        return chains.places();
    }

    @PostMapping("/chains/{type}/groups")
    @ResponseStatus(HttpStatus.CREATED)
    Created addGroup(@PathVariable String type, @Valid @RequestBody GroupBody body) {
        return new Created(chains.saveGroup(type, null, body.who(), defs(body.steps())));
    }

    @PutMapping("/chains/{type}/groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeGroup(@PathVariable String type, @PathVariable UUID id, @Valid @RequestBody GroupBody body) {
        chains.saveGroup(type, id, body.who(), defs(body.steps()));
    }

    @DeleteMapping("/chains/{type}/groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeGroup(@PathVariable String type, @PathVariable UUID id) {
        chains.removeGroup(type, id);
    }

    @PutMapping("/chains/{type}/group-order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void orderGroups(@PathVariable String type, @Valid @RequestBody GroupOrder body) {
        chains.orderGroups(type, body.ids());
    }

    private static List<StepDef> defs(List<StepBody> steps) {
        return steps.stream().map(s -> new StepDef(s.kind(), s.builtin(), s.roleId(), s.userId(), s.conditionField(),
                s.conditionOp(), s.conditionValue())).toList();
    }

    @DeleteMapping("/chains/{type}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetChain(@PathVariable String type) {
        chains.reset(type);
    }

    private static int clamp(int size) {
        return Math.min(100, Math.max(1, size));
    }
}

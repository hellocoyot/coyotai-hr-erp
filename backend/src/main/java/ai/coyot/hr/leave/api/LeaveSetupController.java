package ai.coyot.hr.leave.api;

import ai.coyot.hr.leave.application.LeaveCheckService;
import ai.coyot.hr.leave.application.LeavePolicyService;
import ai.coyot.hr.leave.application.LeaveSettingsService;
import ai.coyot.hr.leave.application.LeaveTypeService;
import ai.coyot.hr.leave.domain.JoinerRule;
import ai.coyot.hr.leave.domain.LeaveRule;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Setup → Leave types and Setup → Leave policies. Needs {@code leave.setup}; the rules are in the services. */
@RestController
@RequestMapping("/api/v1")
class LeaveSetupController {

    record LeaveTypeRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String shortCode,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean paid,
            Long version) {
    }

    record LeaveTypeSwitchRequest(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active) {
    }

    /** In all requests an empty date means today. */
    record LeaveYearRequest(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int startMonth, LocalDate validFrom) {
    }

    record LeaveJoinerRuleRequest(@NotNull JoinerRule rule, LocalDate validFrom) {
    }

    record LeavePolicyCreateRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @NotNull UUID legalEntityId,
            @NotNull LeavePolicyService.Start start,
            UUID copyFrom,
            LeavePolicyService.People people,
            LocalDate validFrom) {
    }

    record LeavePolicyChangeRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean active,
            @NotNull LeavePolicyService.People people,
            LocalDate validFrom,
            @NotNull Long version) {
    }

    record LeavePolicyOrderRequest(@NotNull UUID legalEntityId, @NotNull List<UUID> policyIds, LocalDate validFrom) {
    }

    /** Not included: the policy no longer gives this kind of leave; no rule is needed then. */
    record LeavePolicyRuleRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean included,
            LeaveRule rule,
            LocalDate validFrom,
            @NotNull Long version) {
    }

    record LeaveSaved(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id) {
    }

    private final LeaveTypeService types;
    private final LeaveSettingsService settings;
    private final LeavePolicyService policies;
    private final LeaveCheckService checks;

    LeaveSetupController(LeaveTypeService types, LeaveSettingsService settings, LeavePolicyService policies,
            LeaveCheckService checks) {
        this.types = types;
        this.settings = settings;
        this.policies = policies;
        this.checks = checks;
    }

    @GetMapping("/leave-types")
    List<LeaveTypeService.View> types() {
        return types.list();
    }

    @PostMapping("/leave-types")
    @ResponseStatus(HttpStatus.CREATED)
    LeaveSaved addType(@RequestBody LeaveTypeRequest body) {
        return new LeaveSaved(types.save(null, null, body.name(), body.shortCode(), body.paid()));
    }

    @PutMapping("/leave-types/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeType(@PathVariable UUID id, @RequestBody LeaveTypeRequest body) {
        types.save(id, body.version(), body.name(), body.shortCode(), body.paid());
    }

    @PutMapping("/leave-types/{id}/active")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void switchType(@PathVariable UUID id, @RequestBody LeaveTypeSwitchRequest body) {
        types.setActive(id, body.active());
    }

    @GetMapping("/leave-settings")
    List<LeaveSettingsService.View> settings() {
        return settings.list();
    }

    @PutMapping("/leave-settings/{legalEntityId}/year")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveYear(@PathVariable UUID legalEntityId, @RequestBody LeaveYearRequest body) {
        settings.saveYear(legalEntityId, body.startMonth(), body.validFrom());
    }

    @PutMapping("/leave-settings/{legalEntityId}/new-joiners")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveJoinerRule(@PathVariable UUID legalEntityId, @Valid @RequestBody LeaveJoinerRuleRequest body) {
        settings.saveJoinerRule(legalEntityId, body.rule(), body.validFrom());
    }

    @GetMapping("/leave-policies")
    List<LeavePolicyService.View> policies() {
        return policies.list();
    }

    @PostMapping("/leave-policies")
    @ResponseStatus(HttpStatus.CREATED)
    LeaveSaved addPolicy(@Valid @RequestBody LeavePolicyCreateRequest body) {
        return new LeaveSaved(policies.create(body.name(), body.legalEntityId(), body.start(), body.copyFrom(),
                body.people(), body.validFrom()));
    }

    @PutMapping("/leave-policies/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void orderPolicies(@Valid @RequestBody LeavePolicyOrderRequest body) {
        policies.order(body.legalEntityId(), body.policyIds(), body.validFrom());
    }

    @GetMapping("/leave-policies/coverage")
    LeaveCheckService.Coverage coverage() {
        return checks.coverage();
    }

    @GetMapping("/leave-policies/check/{employeeId}")
    LeaveCheckService.Check check(@PathVariable UUID employeeId) {
        return checks.check(employeeId);
    }

    @GetMapping("/leave-policies/{id}")
    LeavePolicyService.Detail policy(@PathVariable UUID id) {
        return policies.detail(id);
    }

    @PutMapping("/leave-policies/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePolicy(@PathVariable UUID id, @Valid @RequestBody LeavePolicyChangeRequest body) {
        policies.change(id, body.version(), body.name(), body.active(), body.people(), body.validFrom());
    }

    @PostMapping("/leave-policies/{id}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirmPolicy(@PathVariable UUID id) {
        policies.confirm(id);
    }

    @PutMapping("/leave-policies/{id}/rules/{leaveTypeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void saveRule(@PathVariable UUID id, @PathVariable UUID leaveTypeId,
            @Valid @RequestBody LeavePolicyRuleRequest body) {
        policies.saveRule(id, leaveTypeId, body.version(), body.included(), body.rule(), body.validFrom());
    }
}

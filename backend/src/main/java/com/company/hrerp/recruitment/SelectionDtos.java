package com.company.hrerp.recruitment;
import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
public final class SelectionDtos {
    private SelectionDtos() {}
    public record Compensation(@NotNull @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal monthlyAmount,@NotBlank @Pattern(regexp="[A-Z]{3}") String currency) implements StrictInput {}
    public record Input(@NotNull UUID requestKey,@NotNull UUID applicationId,@NotNull UUID proposedDesignationId,@NotNull LocalDate proposedJoiningDate,@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String targetStage,@NotNull UUID routeVersionId,@NotNull @Valid Compensation compensation,@NotBlank @Size(max=1000) String reason,@NotNull @PositiveOrZero Long version) implements StrictInput {}
    public record Selection(UUID id,UUID applicationId,UUID candidateId,String candidateName,String candidateCode,UUID jobId,String jobTitle,UUID legalEntityId,UUID branchId,UUID proposedDesignationId,LocalDate proposedJoiningDate,String targetStage,UUID routeVersionId,String reason,String status,long version,long applicationVersion,Compensation compensation,UUID workflowId,boolean offerStarted) {}
}

package com.company.hrerp.recruitment;
import com.company.hrerp.shared.api.StrictInput;
import com.company.hrerp.payroll.SalaryCalculator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
public final class OfferDtos {
    private OfferDtos() {}
    public record Terms(@NotNull UUID workLocationId,UUID employeeCategoryId,UUID reportingManagerId,
        @NotBlank @Pattern(regexp="NOT_APPLICABLE|ON_PROBATION") String probationStatus,LocalDate probationEndDate,
        @NotBlank @Size(max=200) String workingArrangement) implements StrictInput {}
    public record Compensation(@NotNull UUID groupVersionId,@NotNull UUID structureVersionId,
        @NotNull @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal monthlyAmount,
        @NotBlank @Pattern(regexp="[A-Z]{3}") String currency,@NotBlank @Pattern(regexp="MONTHLY_GROSS") String basis,
        @NotNull @Size(max=60) Map<@Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String,@NotNull @DecimalMin("0") @Digits(integer=12,fraction=4) BigDecimal> componentValues,
        @Size(max=1000) String remarks,@Size(max=2000) String additionalTerms) implements StrictInput {}
    public record PrivateTerms(Compensation compensation,SalaryCalculator.Result calculation) {}
    public record Input(@NotNull UUID requestKey,@NotNull UUID selectionId,@NotNull LocalDate joiningDate,
        @NotNull LocalDate issueDate,@NotNull LocalDate expiryDate,@NotNull UUID templateVersionId,@NotNull UUID routeVersionId,
        @NotNull @Valid Terms terms,@NotNull @Valid Compensation compensation,@NotBlank @Size(max=1000) String reason,
        @PositiveOrZero long version) implements StrictInput {}
    public record Offer(UUID id,UUID versionId,String code,int version,long rowVersion,UUID selectionId,UUID applicationId,
        UUID candidateId,String candidateName,UUID jobId,String jobTitle,UUID legalEntityId,UUID branchId,String status,
        LocalDate joiningDate,LocalDate issueDate,LocalDate expiryDate,UUID templateVersionId,UUID routeVersionId,
        Terms terms,PrivateTerms privateTerms,UUID documentId,String deliveryStatus,String releasedAt,String responseAt,UUID workflowId,boolean capacityResolved,String approvalStatus) {}
    public record Release(@NotNull UUID requestKey,@PositiveOrZero long version,
        @NotBlank @Pattern(regexp="PDF_DOWNLOAD|MANUAL_DELIVERY|EMAIL") String channel,@NotBlank @Size(max=1000) String evidence) implements StrictInput {}
    public record Response(@NotNull UUID requestKey,@PositiveOrZero long version,@NotBlank @Pattern(regexp="ACCEPTED|DECLINED") String response,
        @NotNull LocalDate responseDate,@NotBlank @Size(max=100) String source,@NotBlank @Size(max=1000) String evidence,@NotNull @Size(max=1000) String remarks) implements StrictInput {}
}


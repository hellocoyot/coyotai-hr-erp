package com.company.hrerp.recruitment;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class RecruitmentDtos {
    private RecruitmentDtos() {}
    public record Stage(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String code,@NotBlank @Size(max=100) String name,
        @NotNull @Pattern(regexp="STANDARD|HOLD|SELECTED|OFFER_RELEASED|OFFER_ACCEPTED|JOINING_CONFIRMED|REJECTED|WITHDRAWN") String kind,
        @NotNull @Size(max=25) List<@NotBlank String> allowedNext,@NotNull Boolean evaluationRequired,@NotNull Boolean assessmentRequired) implements StrictInput {}
    public record Pipeline(@NotBlank String initialStage,@NotNull @Size(min=1,max=25) List<@Valid Stage> stages) implements StrictInput {}
    public record Reason(@NotNull Boolean replacementRequired) implements StrictInput {}
    public record Configuration(@Valid Pipeline pipeline,@Valid Reason hiringReason,@Valid InterviewDtos.Round round,@Valid InterviewDtos.Scorecard scorecard,@Valid AssessmentDtos.Template assessment) implements StrictInput {
        public Configuration(Pipeline pipeline,Reason hiringReason){this(pipeline,hiringReason,null,null,null);}
        public Configuration(Pipeline pipeline,Reason hiringReason,InterviewDtos.Round round,InterviewDtos.Scorecard scorecard){this(pipeline,hiringReason,round,scorecard,null);}
    }
    public record DefinitionInput(@NotNull @Pattern(regexp="SOURCE|HIRING_REASON|PIPELINE|ROUND|SCORECARD|ASSESSMENT") String kind,
        @NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String code,@NotBlank @Size(max=200) String name,
        @NotNull LocalDate effectiveFrom,@NotNull @PositiveOrZero Integer expectedVersion,@NotNull @Valid Configuration configuration) implements StrictInput {}
    public record Definition(UUID id,UUID versionId,String kind,String code,String name,int version,LocalDate effectiveFrom,String status,Configuration configuration,boolean enabled,long availabilityVersion) {}
    public record Availability(@NotNull Boolean enabled,@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=2000) String reason) implements StrictInput {}
    public record RequestStatus(@NotNull @PositiveOrZero Long version,@NotNull @Pattern(regexp="CANCELLED|CLOSED") String status,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Capacity(@NotNull @PositiveOrZero Long version,@Min(1) @Max(1000) int positions,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record JobEdit(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=200) String title,@NotNull UUID workLocationId,
        @NotNull LocalDate openingDate,@NotNull LocalDate closingDate,@NotNull UUID pipelineVersionId,@NotNull UUID recruiterId,@NotNull UUID hiringManagerId,
        @NotBlank @Size(max=10000) String description,@NotNull @Size(max=2000) String skills,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Budget(@NotNull @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal minimum,@NotNull @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal maximum,@NotBlank @Pattern(regexp="[A-Z]{3}") String currency) implements StrictInput {}
    public record RequisitionInput(@NotNull UUID requestKey,@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,
        @NotBlank @Size(max=200) String title,@NotNull UUID legalEntityId,@NotNull UUID branchId,@NotNull UUID departmentId,@NotNull UUID designationId,UUID jobGradeId,@NotNull UUID employmentTypeId,
        @Min(1) @Max(1000) int positions,@NotNull UUID hiringReasonVersionId,UUID replacementEmployeeId,@NotNull LocalDate expectedJoiningDate,
        @NotBlank @Size(max=10000) String description,@NotBlank @Size(max=2000) String qualifications,@Min(0) @Max(1200) int experienceMonths,@NotNull @Size(max=2000) String remarks,
        @NotNull UUID approvalRouteVersionId,@Valid Budget budget,@NotNull @PositiveOrZero Long version) implements StrictInput {}
    public record Requisition(UUID id,String code,String title,UUID legalEntityId,UUID branchId,UUID departmentId,UUID designationId,UUID jobGradeId,UUID employmentTypeId,
        int positions,int assignedPositions,UUID hiringReasonVersionId,UUID replacementEmployeeId,LocalDate expectedJoiningDate,String description,String qualifications,int experienceMonths,String remarks,
        UUID approvalRouteVersionId,Budget budget,String status,long version,UUID workflowId) {}
    public record Command(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=2000) String reason) implements StrictInput {}
    public record StatusCommand(@NotNull @PositiveOrZero Long version,@NotNull @Pattern(regexp="DRAFT|OPEN|ON_HOLD|CLOSED|CANCELLED") String status,@NotBlank @Size(max=2000) String reason) implements StrictInput {}
    public record JobInput(@NotNull UUID requestKey,@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,@NotBlank @Size(max=200) String title,
        @NotNull UUID requisitionId,@NotNull UUID workLocationId,@Min(1) @Max(1000) int positions,@NotNull LocalDate openingDate,@NotNull LocalDate closingDate,
        @NotNull UUID pipelineVersionId,@NotNull UUID recruiterId,@NotNull UUID hiringManagerId,@NotBlank @Size(max=10000) String description,@NotNull @Size(max=2000) String skills) implements StrictInput {}
    public record Job(UUID id,String code,String title,UUID requisitionId,UUID legalEntityId,UUID branchId,UUID departmentId,UUID designationId,UUID employmentTypeId,UUID jobGradeId,UUID workLocationId,
        int positions,int filledPositions,LocalDate openingDate,LocalDate closingDate,UUID pipelineVersionId,UUID recruiterId,UUID hiringManagerId,String description,String skills,String status,long version,int reservedPositions) {}
    public record Page<T>(List<T> items,long total,int page,int size) {}
}

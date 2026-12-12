package com.company.hrerp.recruitment;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class CandidateDtos {
    private CandidateDtos() {}
    public record Expectation(@NotNull @DecimalMin("0") @Digits(integer=12,fraction=2) BigDecimal amount,@NotBlank @Pattern(regexp="[A-Z]{3}") String currency) implements StrictInput {}
    public record Input(@NotNull UUID requestKey,@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,@NotNull UUID legalEntityId,@NotNull UUID branchId,
        @NotBlank @Size(max=100) String firstName,@NotBlank @Size(max=100) String lastName,@NotBlank @Email @Size(max=254) String email,@Size(max=30) @Pattern(regexp="[+0-9 ()-]*") String phone,
        @NotNull @Size(max=200) String currentLocation,@NotNull @Size(max=200) String preferredLocation,@NotNull @Size(max=200) String currentCompany,@NotNull @Size(max=200) String currentDesignation,
        @Min(0) @Max(1200) int experienceMonths,@Min(0) @Max(1200) int relevantExperienceMonths,@NotBlank @Size(max=200) String qualification,@NotNull @Size(max=2000) String skills,
        @Min(0) @Max(730) int noticeDays,@NotNull LocalDate availableJoiningDate,@Valid Expectation expectedSalary,@NotNull @PositiveOrZero Long version) implements StrictInput {}
    public record Candidate(UUID id,String code,UUID legalEntityId,UUID branchId,String firstName,String lastName,String email,String phone,String currentLocation,String preferredLocation,
        String currentCompany,String currentDesignation,int experienceMonths,int relevantExperienceMonths,String qualification,String skills,int noticeDays,LocalDate availableJoiningDate,Expectation expectedSalary,String status,long version,UUID mergedIntoId) {}
    public record Upload(@NotNull UUID requestKey,@NotBlank @Pattern(regexp="RESUME|ATTACHMENT") String kind,@NotBlank @Size(max=200) String filename,@NotBlank @Size(max=2796204) String base64,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record DocumentLink(@NotNull UUID documentVersionId,@NotNull @PositiveOrZero Long version) implements StrictInput {}
    public record Merge(@NotNull UUID secondaryId,@NotNull @PositiveOrZero Long primaryVersion,@NotNull @PositiveOrZero Long secondaryVersion,
        @NotNull @Size(max=7) Set<@Pattern(regexp="currentLocation|preferredLocation|qualification|skills|experience|noticeDays|availableJoiningDate") String> adoptFields,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Note(@NotNull UUID requestKey,@NotBlank @Size(max=2000) String text) implements StrictInput {}
    public record ApplicationInput(@NotNull UUID requestKey,@NotNull UUID candidateId,@NotNull UUID jobId,@NotNull UUID sourceVersionId,@NotNull @Size(max=2000) String remarks) implements StrictInput {}
    public record Application(UUID id,UUID candidateId,String candidateName,String candidateCode,UUID jobId,String jobTitle,UUID sourceVersionId,UUID pipelineVersionId,
        String stageCode,String stageName,String stageKind,String remarks,long version,UUID employeeId,Instant createdAt) {}
    public record Move(@NotNull @PositiveOrZero Long version,@NotBlank String targetStage,@NotBlank @Size(max=2000) String reason) implements StrictInput {}
}

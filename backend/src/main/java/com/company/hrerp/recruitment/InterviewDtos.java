package com.company.hrerp.recruitment;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class InterviewDtos {
    private InterviewDtos() {}
    public record Criterion(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String code,@NotBlank @Size(max=200) String name,@NotNull @DecimalMin("0.0001") @Digits(integer=4,fraction=4) BigDecimal weight,@NotNull Boolean commentRequired) implements StrictInput {}
    public record Scorecard(@NotNull @DecimalMin("0") @Digits(integer=4,fraction=2) BigDecimal minimum,@NotNull @DecimalMin("0.01") @Digits(integer=4,fraction=2) BigDecimal maximum,
        @NotNull Boolean weighted,@NotNull Boolean overallCommentRequired,@NotNull @Size(min=1,max=30) List<@Valid Criterion> criteria,@NotNull @Size(min=1,max=10) List<@NotBlank @Size(max=80) String> recommendations) implements StrictInput {}
    public record Round(@NotNull UUID scorecardVersionId,@NotNull Boolean mandatory) implements StrictInput {}
    public record Schedule(@NotNull UUID requestKey,@NotNull UUID applicationId,@NotNull UUID roundVersionId,@NotBlank @Size(max=200) String title,
        @NotNull LocalDateTime localStart,@NotNull LocalDateTime localEnd,@NotBlank @Size(max=100) String timeZone,@NotBlank @Pattern(regexp="IN_PERSON|ONLINE|PHONE") String mode,
        @NotBlank @Size(max=2000) String location,@NotNull @Size(min=1,max=10) List<@NotNull UUID> interviewers,@NotNull UUID coordinatorId,@NotNull @Size(max=4000) String instructions,UUID supersedesId) implements StrictInput {}
    public record Reschedule(@NotNull @PositiveOrZero Long version,@NotNull LocalDateTime localStart,@NotNull LocalDateTime localEnd,@NotBlank @Size(max=100) String timeZone,@NotBlank @Size(max=2000) String location,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Action(@NotNull @PositiveOrZero Long version,@NotBlank @Pattern(regexp="CANCELLED|HELD|COMPLETED|NO_SHOW|REQUEST_EVALUATION") String action,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Rating(@NotNull @Digits(integer=4,fraction=2) BigDecimal value,@NotNull @Size(max=2000) String comment) implements StrictInput {}
    public record Invitation(@NotNull UUID requestKey,@NotNull UUID templateId,@NotNull @PositiveOrZero Long version) implements StrictInput {}
    public record Evaluation(@NotNull UUID requestKey,@NotNull @PositiveOrZero Long version,@NotNull @Size(min=1,max=30) Map<@NotBlank String,@NotNull @Valid Rating> ratings,@NotBlank @Size(max=80) String recommendation,@NotNull @Size(max=4000) String feedback) implements StrictInput {}
    public record Interview(UUID id,UUID applicationId,UUID candidateId,UUID supersedesId,String candidateName,String candidateCode,String jobTitle,UUID legalEntityId,UUID branchId,UUID roundVersionId,UUID scorecardVersionId,String title,
        Instant startAt,Instant endAt,String timeZone,String mode,String location,UUID coordinatorId,String instructions,boolean mandatory,int panelCount,String status,long version,boolean communicationInProgress) {}
}

package com.company.hrerp.recruitment;
import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
public final class AssessmentDtos {
    private AssessmentDtos() {}
    public record Criterion(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String code,@NotBlank @Size(max=200) String name,@NotNull @DecimalMin("0.01") @Digits(integer=6,fraction=2) BigDecimal maximum,@NotNull Boolean commentRequired) implements StrictInput {}
    public record Template(@NotBlank @Size(max=100) String type,@NotNull @DecimalMin("0.01") @Digits(integer=6,fraction=2) BigDecimal totalMarks,@NotNull @DecimalMin("0") @Digits(integer=6,fraction=2) BigDecimal passingMarks,@Min(1) @Max(480) int durationMinutes,@NotNull @Size(min=1,max=30) List<@Valid Criterion> criteria) implements StrictInput {}
    public record Assignment(@NotNull UUID requestKey,@NotNull UUID applicationId,@NotNull UUID templateVersionId,@NotNull UUID evaluatorId,@NotNull LocalDateTime localStart,@NotNull LocalDateTime localEnd,@NotBlank @Size(max=100) String timeZone,@NotNull Boolean mandatory,@NotNull @Size(max=4000) String instructions,UUID supersedesId) implements StrictInput {}
    public record Mark(@NotNull @DecimalMin("0") @Digits(integer=6,fraction=2) BigDecimal value,@NotNull @Size(max=2000) String comment) implements StrictInput {}
    public record Result(@NotNull UUID requestKey,@NotNull @PositiveOrZero Long version,@NotNull @Size(min=1,max=30) Map<@NotBlank String,@Valid @NotNull Mark> marks,@NotBlank @Size(max=4000) String comments) implements StrictInput {}
    public record Reschedule(@NotNull @PositiveOrZero Long version,@NotNull LocalDateTime localStart,@NotNull LocalDateTime localEnd,@NotBlank @Size(max=100) String timeZone,@NotNull @Size(max=4000) String instructions,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Assessment(UUID id,UUID applicationId,UUID candidateId,String candidateName,String candidateCode,String jobTitle,UUID templateVersionId,UUID evaluatorId,UUID coordinatorId,Instant startAt,Instant endAt,String timeZone,boolean mandatory,String instructions,UUID supersedesId,String status,String outcome,long version) {}
}

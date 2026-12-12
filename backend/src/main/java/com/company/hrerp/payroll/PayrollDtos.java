package com.company.hrerp.payroll;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public final class PayrollDtos {
    private PayrollDtos() {}
    public record Group(@NotNull @Pattern(regexp="MONTHLY") String frequency,@NotBlank String currency,@NotBlank String timeZone,
        @NotNull @Pattern(regexp="CALENDAR_DAYS") String divisor,
        @NotNull @Pattern(regexp="HALF_UP|HALF_EVEN|DOWN") String rounding,
        @NotNull UUID salaryApprovalRouteVersionId,@NotNull UUID runApprovalRouteVersionId,
        @NotNull @Pattern(regexp="UNVERIFIED|NOT_APPLICABLE") String statutoryStatus,@NotBlank @Size(max=1000) String statutoryReason) implements StrictInput {}
    public record Component(@NotNull @Pattern(regexp="EARNING|DEDUCTION|EMPLOYER|INFORMATION") String type,
        @NotNull @Pattern(regexp="FIXED|PERCENTAGE|FORMULA|MANUAL") String method,
        @NotNull Boolean prorate,@Size(max=500) String expression,@Size(max=40) String referenceCode,
        @DecimalMin("0") @DecimalMax("1000") BigDecimal percentage,@NotBlank @Size(max=100) String taxClassification) implements StrictInput {}
    public record Item(@NotNull UUID componentVersionId,@NotNull @DecimalMin("0") @DecimalMax("999999999999") @Digits(integer=12,fraction=4) BigDecimal amount) implements StrictInput {}
    public record Structure(@NotNull @Size(min=1,max=60) List<@Valid Item> items,UUID employeeCategoryId) implements StrictInput {}
    public record Statutory(@NotBlank @Size(max=2) String country,@NotBlank @Size(max=100) String region,
        @NotBlank @Size(max=50) String ruleType,@NotBlank @Size(max=1000) String sourceReference,
        @NotNull @Pattern(regexp="UNVERIFIED") String verificationStatus) implements StrictInput {}
    public record Configuration(@Valid Group group,@Valid Component component,@Valid Structure structure,@Valid Statutory statutory) implements StrictInput {}
    public record DefinitionInput(@NotNull @Pattern(regexp="GROUP|COMPONENT|STRUCTURE|STATUTORY") String kind,
        @NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String code,@NotBlank @Size(max=200) String name,UUID legalEntityId,
        @NotNull LocalDate effectiveFrom,@NotNull @PositiveOrZero Integer expectedVersion,@NotNull @Valid Configuration configuration) implements StrictInput {}
    public record Definition(UUID id,UUID versionId,String kind,String code,String name,UUID legalEntityId,int version,LocalDate effectiveFrom,String status,Configuration configuration) {}
    public record StatusInput(@NotNull @Pattern(regexp="ACTIVE|INACTIVE") String status,@NotNull @Positive Integer expectedVersion,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record PeriodInput(@NotNull UUID groupVersionId,@NotBlank @Size(max=200) String name,@NotNull LocalDate fromDate,@NotNull LocalDate toDate,
        @NotNull LocalDate cutoffDate,@NotNull LocalDate processingDate,@NotNull LocalDate paymentDate) implements StrictInput {}
    public record Period(UUID id,UUID groupVersionId,UUID groupId,UUID legalEntityId,String name,LocalDate fromDate,LocalDate toDate,LocalDate cutoffDate,LocalDate processingDate,LocalDate paymentDate) {}
    public record AssignmentInput(@NotNull UUID requestKey,@NotNull UUID employeeId,@NotNull UUID groupVersionId,@NotNull UUID structureVersionId,
        @NotNull LocalDate fromDate,@NotNull LocalDate toDate,@NotNull @Size(max=60) Map<@Pattern(regexp="[A-Z][A-Z0-9_]{1,39}") String,@NotNull @DecimalMin("0") @DecimalMax("999999999999") @Digits(integer=12,fraction=4) BigDecimal> componentValues,
        @NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Assignment(UUID id,UUID employeeId,String employeeName,UUID groupId,UUID groupVersionId,UUID structureVersionId,UUID legalEntityId,UUID branchId,
        LocalDate fromDate,LocalDate toDate,Map<String,BigDecimal> componentValues,String reason,String status,UUID workflowId) {}
    public record PreviewInput(@NotNull UUID structureVersionId,@NotNull @Size(max=60) Map<String,BigDecimal> componentValues,
        @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal payableFactor,@NotNull @Pattern(regexp="HALF_UP|HALF_EVEN|DOWN") String rounding) implements StrictInput {}
}


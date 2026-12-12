package com.company.hrerp.leave;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class LeaveDtos {
    private LeaveDtos() {}
    public record TypeInput(@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,@NotBlank @Size(max=200) String name,
        @NotNull Boolean paid,@NotNull Boolean balanceTracked,@NotNull Boolean allowHalfDay) implements StrictInput {}
    public record Type(UUID id,String code,String name,boolean paid,boolean balanceTracked,boolean allowHalfDay,String status) {}
    public record Rules(@NotNull @DecimalMin("0") @DecimalMax("366") @Digits(integer=3,fraction=4) BigDecimal monthlyAccrual,
        @NotNull @DecimalMin("0.5") @DecimalMax("366") BigDecimal maximumDays,
        @Min(0) @Max(365) int advanceNoticeDays,@Min(0) @Max(365) int backdatedDays,@Min(1) @Max(100) int maximumPending,
        @NotNull Boolean includeWeeklyOffs,@NotNull Boolean includeHolidays,@NotNull Boolean prorateMonthly,
        @NotNull @DecimalMin("0") @DecimalMax("366") BigDecimal negativeLimit,
        @NotNull UUID approvalRouteVersionId,@NotNull UUID cancellationRouteVersionId,
        UUID legalEntityId,UUID branchId,UUID employeeCategoryId,UUID employmentTypeId) implements StrictInput {}
    public record PolicyInput(@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,@NotBlank @Size(max=200) String name,
        @NotNull UUID leaveTypeId,@NotNull LocalDate effectiveFrom,@NotNull @PositiveOrZero Integer expectedVersion,@NotNull @Valid Rules rules) implements StrictInput {}
    public record Policy(UUID id,String code,String name,UUID leaveTypeId,String status,int version,UUID versionId,LocalDate effectiveFrom,Rules rules) {}
    public record EnrollmentInput(@NotNull UUID employeeId,@NotNull UUID policyVersionId,@NotNull LocalDate fromDate,@NotNull LocalDate toDate) implements StrictInput {}
    public record EnrollmentEnd(@NotNull LocalDate toDate,@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Adjustment(@NotNull UUID requestKey,@NotNull UUID employeeId,@NotNull UUID leaveTypeId,@Min(1900) @Max(2200) int year,
        @NotNull @Digits(integer=6,fraction=4) BigDecimal days,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Accrual(@NotNull YearMonth month) {}
    public record Balance(UUID employeeId,UUID leaveTypeId,String leaveType,int year,BigDecimal credited,BigDecimal used,
        BigDecimal reserved,BigDecimal available,boolean balanceTracked) {}
    public record Application(@NotNull UUID requestKey,@NotNull UUID leaveTypeId,@NotNull LocalDate fromDate,@NotNull LocalDate toDate,
        @NotNull @Pattern(regexp="FULL|AM|PM") String session,@NotBlank @Size(max=1000) String reason,boolean draft) implements StrictInput {}
    public record Command(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=1000) String reason) {}
    public record Request(UUID id,UUID employeeId,String employeeName,UUID leaveTypeId,String leaveType,UUID policyVersionId,
        LocalDate fromDate,LocalDate toDate,BigDecimal units,String reason,String status,long version,UUID workflowId,Instant createdAt) {}
    public record Day(UUID scheduleId,LocalDate date,BigDecimal units,String session,String dayType) {}
    public record Preview(List<Day> days,BigDecimal units,Balance balance,BigDecimal projectedAvailable,UUID policyVersionId) {}
    public record Detail(Request request,List<Day> days,List<Map<String,Object>> ledger,List<Map<String,Object>> cancellations) {}
}

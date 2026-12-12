package com.company.hrerp.payroll;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class PayrollRunDtos {
    private PayrollRunDtos() {}
    public record Create(@NotNull UUID requestKey,@NotNull UUID periodId) implements StrictInput {}
    public record Command(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Run(UUID id,UUID periodId,UUID legalEntityId,String periodName,String status,int currentRevision,long version,Instant finalizedAt) {}
    public record ExceptionItem(String severity,UUID employeeId,LocalDate workDate,String code,String message) {}
    public record EmployeeResult(UUID employeeId,String name,String employeeCode,BigDecimal eligibleDays,BigDecimal payableDays,
        BigDecimal unpaidDays,List<UUID> salaryAssignmentIds,SalaryCalculator.Result calculation) {}
    public record Snapshot(String engineVersion,PayrollDtos.Period period,PayrollDtos.Definition group,List<EmployeeResult> employees,
        List<ExceptionItem> exceptions,Map<String,Object> sources,BigDecimal gross,BigDecimal deductions,BigDecimal net,BigDecimal employerCost) {}
    public record Detail(Run run,UUID revisionId,Snapshot snapshot,UUID workflowId) {}
    public record InputCreate(@NotNull UUID requestKey,@NotNull UUID periodId,@NotNull UUID employeeId,@NotNull UUID componentVersionId,
        @NotNull @DecimalMin("0.0001") @DecimalMax("999999999999") @Digits(integer=12,fraction=4) BigDecimal amount,
        @NotBlank @Size(max=1000) String reason,@NotNull UUID approvalRouteVersionId) implements StrictInput {}
}

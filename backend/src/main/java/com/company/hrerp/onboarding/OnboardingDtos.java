package com.company.hrerp.onboarding;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class OnboardingDtos {
    private OnboardingDtos() {}
    public record TaskInput(@NotBlank @Size(max=200) String title,@Size(max=1000) String description,
        @NotNull @Pattern(regexp="GENERAL|ACKNOWLEDGEMENT|ORIENTATION|IT|HR|DOCUMENT") String category,
        @NotNull @Pattern(regexp="EMPLOYEE|HR|REPORTING_MANAGER|SPECIFIC_USER") String ownerType,UUID specificMembershipId,
        @NotNull Boolean mandatory,@NotNull Boolean verificationRequired,@NotNull Boolean acknowledgementRequired,
        @NotNull @Pattern(regexp="START_DATE|JOINING_DATE") String dueAnchor,@NotNull @Min(-365) @Max(365) Integer dueOffsetDays) {
        @com.fasterxml.jackson.annotation.JsonAnySetter
        public void unsupported(String key,Object value){throw new IllegalArgumentException("Unsupported checklist task property");}
    }
    public record TemplateInput(@NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,
        @NotBlank @Size(max=200) String name,@Size(max=1000) String description,UUID legalEntityId,UUID branchId,UUID departmentId,
        UUID employeeCategoryId,UUID employmentTypeId,@NotNull @PositiveOrZero Integer expectedVersion,
        @NotNull @Size(min=1,max=100) List<@Valid TaskInput> tasks) {
        @com.fasterxml.jackson.annotation.JsonAnySetter
        public void unsupported(String key,Object value){throw new IllegalArgumentException("Unsupported checklist template property");}
    }
    public record Template(UUID id,String code,String name,String status,int version,UUID versionId,String description,
        UUID legalEntityId,UUID branchId,UUID departmentId,UUID employeeCategoryId,UUID employmentTypeId,List<TaskInput> tasks) {}
    public record Start(@NotNull UUID requestKey,@NotNull UUID employeeId,@NotNull UUID templateVersionId,
        @NotNull UUID assignedHrId,@NotNull LocalDate startDate,@NotNull LocalDate expectedCompletionDate) {}
    public record Task(UUID id,UUID instanceId,UUID employeeId,String title,String description,String category,String ownerType,
        UUID ownerMembershipId,boolean mine,boolean mandatory,boolean verificationRequired,boolean acknowledgementRequired,
        Instant acknowledgedAt,LocalDate dueDate,String status,long version) {}
    public record Action(@NotNull @Pattern(regexp="START|COMPLETE|SUBMIT|VERIFY|REJECT|SKIP") String action,
        @Size(max=1000) String comments,@NotNull Boolean acknowledged,@NotNull @PositiveOrZero Long version) {}
    public record Complete(@NotNull @PositiveOrZero Long version,@Size(max=1000) String comments) {}
    public record TemplateStatus(@NotNull @Pattern(regexp="ACTIVE|INACTIVE") String status,@NotNull @PositiveOrZero Integer expectedVersion) {}
    public record Instance(UUID id,UUID employeeId,String employeeName,String employeeCode,String branch,String department,
        UUID templateVersionId,UUID assignedHrId,LocalDate startDate,LocalDate expectedCompletionDate,String status,long version,
        long totalTasks,long completedTasks,long pendingMandatory,int percentage,Instant completedAt) {}
    public record Event(UUID id,UUID taskId,UUID actorMembershipId,String action,String fromStatus,String toStatus,String comments,Instant createdAt) {}
    public record Detail(Instance onboarding,List<Task> tasks,List<Event> history) {}
}

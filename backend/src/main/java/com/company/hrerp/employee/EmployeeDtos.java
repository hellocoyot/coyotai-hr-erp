package com.company.hrerp.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;

public final class EmployeeDtos {
    private EmployeeDtos() {}
    public record Basic(@NotBlank @Size(max=100) String firstName, @Size(max=100) String middleName,
            @NotBlank @Size(max=100) String lastName, @Size(max=250) String displayName,
            @Email @Size(max=254) String workEmail, @Size(max=30) String workPhone) {}
    public record Personal(@Past LocalDate dateOfBirth, @Size(max=50) String gender,
            @Email @Size(max=254) String personalEmail, @Size(max=30) String mobileNumber,
            @Size(max=30) String alternateMobile, @Size(max=10) String bloodGroup,
            @Size(max=30) String maritalStatus, @Size(max=100) String nationality,
            @Size(max=200) String qualification, @PositiveOrZero Integer previousExperienceMonths,
            @Size(max=200) String previousEmployer) {}
    public record Address(@NotNull @Pattern(regexp="CURRENT|PERMANENT") String type,
            @NotBlank @Size(max=250) String line1, @Size(max=250) String line2,
            @Size(max=100) String city,@Size(max=100) String state,
            @Size(max=20) String postalCode,@NotNull @Pattern(regexp="[A-Z]{2}") String country) {}
    public record Contact(@NotBlank @Size(max=200) String name,@NotBlank @Size(max=100) String relationship,
            @NotBlank @Size(max=30) String mobile,@Size(max=30) String alternate,boolean primary) {}
    public record Employment(@NotNull UUID legalEntityId,@NotNull UUID branchId,@NotNull UUID departmentId,
            @NotNull UUID designationId,UUID jobGradeId,@NotNull UUID workLocationId,@NotNull UUID employmentTypeId,
            UUID employeeCategoryId,UUID reportingManagerId,@NotNull LocalDate joiningDate,
            @NotNull @Pattern(regexp="PRE_JOINING|ACTIVE|NOTICE_PERIOD|EXITED|CANCELLED") String status,
            @NotNull @Pattern(regexp="NOT_APPLICABLE|ON_PROBATION|CONFIRMED") String probationStatus,
            LocalDate probationEndDate,LocalDate confirmationDate) {}
    public record Registration(@NotNull UUID requestKey,boolean draft,@NotNull @Valid Basic basic,
            @Valid Personal personal,@Size(max=2) List<@Valid Address> addresses,
            @Size(max=10) List<@Valid Contact> contacts,@Valid Employment employment,
            @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String manualCode,
            @Size(max=20) Map<String,@Size(max=100) String> draftEmployment) {
        public Registration(UUID requestKey,boolean draft,Basic basic,Personal personal,List<Address> addresses,
                List<Contact> contacts,Employment employment,String manualCode) {
            this(requestKey,draft,basic,personal,addresses,contacts,employment,manualCode,null);
        }
    }
    public record BasicChange(@NotNull @Valid Basic basic,@PositiveOrZero long version) {}
    public record PersonalChange(@Valid @NotNull Personal personal,@Size(max=2) List<@Valid Address> addresses,
            @Size(max=10) List<@Valid Contact> contacts,@PositiveOrZero long version) {}
    public record EmploymentChange(@NotNull @Valid Employment employment,@NotNull LocalDate effectiveDate,
            @NotBlank @Size(max=1000) String reason,@PositiveOrZero long version) {}
    public record Publish(@NotNull @Valid Employment employment,@PositiveOrZero long version) {}
    public record RecordStatus(@NotNull @Pattern(regexp="ACTIVE|INACTIVE") String status,
            @NotBlank @Size(max=1000) String reason,@PositiveOrZero long version) {}
    public record CodeSettings(@NotNull @Pattern(regexp="[A-Z][A-Z0-9_-]{0,19}") String prefix,
            @Min(1) @Max(12) int padding,boolean manualAllowed) {}
    public record Employee(UUID id,String employeeCode,String firstName,String middleName,String lastName,
            String displayName,String workEmail,String workPhone,String recordStatus,long version,
            UUID legalEntityId,String legalEntity,UUID branchId,String branch,UUID departmentId,String department,
            UUID designationId,String designation,UUID workLocationId,String workLocation,UUID jobGradeId,
            UUID employmentTypeId,String employmentType,UUID employeeCategoryId,String employeeCategory,
            UUID reportingManagerId,String reportingManager,LocalDate joiningDate,String employmentStatus,
            String probationStatus,LocalDate probationEndDate,LocalDate confirmationDate,LocalDate effectiveFrom) {}
    public record PersonalView(Personal personal,List<Address> addresses,List<Contact> contacts,long version) {}
    public record Page<T>(List<T> items,long total,int page,int size) {}
    public record Summary(long total,long active,long probation,long notice,long inactive,long drafts) {}
    public record History(UUID id,String eventType,String previousValue,String newValue,LocalDate effectiveDate,
                          String reason,UUID changedBy,java.time.Instant changedAt) {}
    public record Filter(String search,UUID legalEntityId,UUID branchId,UUID departmentId,UUID designationId,
            UUID employmentTypeId,String status,String recordStatus,LocalDate joinedFrom,LocalDate joinedTo,
            Integer page,Integer size,String sort,String direction) {}
}

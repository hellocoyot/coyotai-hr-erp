package com.company.hrerp.time;

import com.company.hrerp.shared.api.StrictInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class TimeDtos {
    private TimeDtos() {}
    public record WorkCalendar(@NotNull LocalDate cycleAnchor,@NotNull @Size(min=1,max=56) List<@NotNull Boolean> workingPattern,
        @NotNull @Size(max=366) Map<LocalDate,Boolean> exceptions,UUID branchId,UUID employeeCategoryId) implements StrictInput {}
    public record Holiday(@NotBlank @Size(max=200) String name,@NotNull LocalDate date,
        @NotNull @Pattern(regexp="NATIONAL|REGIONAL|COMPANY|OPTIONAL|SPECIAL") String type,
        @NotNull Boolean halfDay,@NotNull Boolean optional) implements StrictInput {}
    public record HolidayCalendar(@Min(1900) @Max(2200) int year,@NotBlank @Pattern(regexp="[A-Z]{2}") String country,
        @Size(max=100) String region,UUID branchId,@NotNull @Pattern(regexp="WEEKLY_OFF_WINS|HOLIDAY_WINS") String overlapRule,
        @NotNull @Size(max=366) List<@Valid Holiday> holidays) implements StrictInput {}
    public record Shift(@NotNull @Pattern(regexp="FIXED|FLEXIBLE|ROTATIONAL|OVERNIGHT") String type,
        @NotNull LocalTime startTime,@NotNull LocalTime endTime,
        @Min(1) @Max(1440) int expectedMinutes,@Min(0) @Max(480) int unpaidBreakMinutes,
        @Min(0) @Max(720) int clockInBeforeMinutes,@Min(0) @Max(720) int clockOutAfterMinutes,
        @Min(0) @Max(1440) int minimumRestMinutes) implements StrictInput {}
    public record AttendancePolicy(@Min(1) @Max(1440) int fullDayMinutes,@Min(1) @Max(1440) int halfDayMinutes,
        @Min(0) @Max(240) int lateGraceMinutes,@Min(0) @Max(240) int earlyGraceMinutes,
        @Min(0) @Max(3600) int duplicateWindowSeconds,@NotNull Boolean webPunchAllowed,
        @NotNull Boolean inferUnknownDirection,@Min(0) @Max(365) Integer regularizationDeadlineDays,
        UUID regularizationRouteVersionId) implements StrictInput {
        public AttendancePolicy(int full,int half,int late,int early,int duplicate,Boolean web,Boolean infer){this(full,half,late,early,duplicate,web,infer,null,null);}
    }
    public record RegularizationInput(@NotNull UUID requestKey,@NotNull UUID scheduleId,
        @NotNull @Pattern(regexp="IN|OUT") String punchType,@NotNull Instant occurredAt,@NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Configuration(@Valid WorkCalendar workCalendar,@Valid HolidayCalendar holidayCalendar,@Valid Shift shift,
        @Valid AttendancePolicy attendancePolicy) implements StrictInput {}
    public record DefinitionInput(@NotNull @Pattern(regexp="WORK_CALENDAR|HOLIDAY_CALENDAR|SHIFT|ATTENDANCE_POLICY") String kind,
        @NotBlank @Pattern(regexp="[A-Z0-9][A-Z0-9_-]{1,39}") String code,@NotBlank @Size(max=200) String name,
        @NotNull LocalDate effectiveFrom,@NotNull @PositiveOrZero Integer expectedVersion,@NotNull @Valid Configuration configuration) implements StrictInput {}
    public record Definition(UUID id,String kind,String code,String name,String status,int version,UUID versionId,LocalDate effectiveFrom,Configuration configuration) {}
    public record DefinitionStatus(@NotNull @Pattern(regexp="ACTIVE|INACTIVE") String status,@NotNull @Positive Integer expectedVersion) {}
    public record Assignment(@NotNull UUID requestKey,@NotNull @Size(min=1,max=50) List<UUID> employeeIds,
        @NotNull LocalDate fromDate,@NotNull LocalDate toDate,@NotNull UUID shiftVersionId,@NotNull UUID workCalendarVersionId,
        UUID holidayCalendarVersionId,@NotNull UUID policyVersionId,@NotBlank @Size(max=100) String timeZone,
        @NotBlank @Size(max=1000) String reason) implements StrictInput {}
    public record Schedule(UUID id,UUID employeeId,String employeeName,String employeeCode,LocalDate workDate,
        UUID legalEntityId,UUID branchId,UUID departmentId,String timeZone,Instant startAt,Instant endAt,String dayType,
        UUID shiftVersionId,UUID workCalendarVersionId,UUID holidayCalendarVersionId,UUID policyVersionId,String shiftName,String reason,String status) {
        public Schedule(UUID id,UUID employeeId,String employeeName,String employeeCode,LocalDate workDate,UUID legalEntityId,UUID branchId,UUID departmentId,String timeZone,Instant startAt,Instant endAt,String dayType,UUID shiftVersionId,UUID workCalendarVersionId,UUID holidayCalendarVersionId,UUID policyVersionId,String shiftName,String reason){this(id,employeeId,employeeName,employeeCode,workDate,legalEntityId,branchId,departmentId,timeZone,startAt,endAt,dayType,shiftVersionId,workCalendarVersionId,holidayCalendarVersionId,policyVersionId,shiftName,reason,"ACTIVE");}
    }
    public record ScheduleCancel(@NotBlank @Size(max=1000) String reason) {}
    public record PunchInput(@NotNull UUID scheduleId,@NotNull @Pattern(regexp="MANUAL|INTEGRATION|BIOMETRIC|CSV") String source,
        @NotBlank @Size(max=100) String sourceId,@NotBlank @Size(max=100) String eventKey,
        @NotNull @Pattern(regexp="IN|OUT|UNKNOWN") String punchType,@NotNull Instant occurredAt) implements StrictInput {}
    public record WebPunch(@NotNull UUID scheduleId,@NotNull UUID requestKey,@NotNull @Pattern(regexp="IN|OUT") String punchType) implements StrictInput {}
    public record Punch(UUID id,String source,String sourceId,String eventKey,String punchType,Instant occurredAt,Instant recordedAt) {}
    public record Pair(UUID inId,UUID outId,Instant inAt,Instant outAt,long minutes) {}
    public record Normalized(UUID eventId,String direction,String disposition) {}
    public record LeaveLink(UUID requestId,java.math.BigDecimal units,String session) {}
    public record Calculation(List<Normalized> normalized,List<Pair> pairs,int grossMinutes,int breakMinutes,int netMinutes,
        int lateMinutes,int earlyMinutes,Instant firstIn,Instant lastOut,String status,List<String> exceptions,List<LeaveLink> leave) {
        public Calculation(List<Normalized> n,List<Pair> p,int g,int b,int net,int late,int early,Instant first,Instant last,String status,List<String> ex){this(n,p,g,b,net,late,early,first,last,status,ex,List.of());}
    }
    public record Daily(UUID id,UUID scheduleId,UUID employeeId,String employeeName,String employeeCode,LocalDate workDate,
        UUID branchId,UUID departmentId,int revision,UUID policyVersionId,String status,int grossMinutes,int breakMinutes,int netMinutes,
        int lateMinutes,int earlyMinutes,Instant firstIn,Instant lastOut,List<String> exceptions,Instant calculatedAt) {}
    public record Detail(Schedule schedule,List<Punch> punches,List<Daily> revisions,Calculation calculation,List<Map<String,Object>> scheduleHistory) {}
    public record Process(@NotNull @Size(min=1,max=100) List<UUID> scheduleIds) {}
    public record PeriodInput(@NotNull UUID legalEntityId,@NotBlank @Size(max=200) String name,@NotNull LocalDate fromDate,@NotNull LocalDate toDate) {}
    public record PeriodAction(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=1000) String reason) {}
    public record Period(UUID id,UUID legalEntityId,String name,LocalDate fromDate,LocalDate toDate,String status,long version,Instant finalizedAt) {}
}

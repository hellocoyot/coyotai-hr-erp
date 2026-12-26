package ai.coyot.hr.attendance.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.organization.application.WeeklyOffHistory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** A person's own working time: today's shift, the weekly offs (their own, else the branch's) and the holidays of a year. */
@Service
public class MyTimeService {

    @Schema(name = "MyWeeklyOff")
    public record Off(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int dayOfWeek,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Integer> weeks,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean halfDay) {
    }

    @Schema(name = "MyHoliday")
    public record Holiday(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean optional,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean onWeeklyOff,
            /** Only for an optional holiday: the person takes it. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean picked,
            /** It can be picked, or undone, now. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canChange) {
    }

    @Schema(name = "MyTime")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int year,
            String branchName,
            WorkCalendar.ShiftRules shift,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) WorkCalendar.ShiftSource shiftSource,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Off> weeklyOffs,
            String calendarName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int optionalLimit,
            /** How many optional holidays the person picked this year. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int optionalPicked,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Holiday> holidays) {
    }

    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final HolidayService holidays;
    private final WorkCalendar calendar;
    private final PersonalTime personal;
    private final OptionalHolidays optional;
    private final TransactionTemplate transaction;
    private final Clock clock;

    MyTimeService(PeopleLookup people, OrganizationLookup organization, HolidayService holidays, WorkCalendar calendar,
            PersonalTime personal, OptionalHolidays optional, TransactionTemplate transaction, Clock clock) {
        this.optional = optional;
        this.personal = personal;
        this.people = people;
        this.organization = organization;
        this.holidays = holidays;
        this.calendar = calendar;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The signed-in person's own view for {@code year} (this year when empty). */
    public View mine(Integer requestedYear) {
        var employeeId = people.myEmployeeId().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var today = organization.today(clock.instant());
        var year = requestedYear == null ? today.getYear() : requestedYear;
        if (year < 2000 || year > 2100) {
            throw new AttendanceException("calendar.year");
        }
        return transaction.execute(tx -> {
            var now = calendar.day(employeeId, today);
            var branch = now.locationId();
            if (branch == null) {
                return new View(year, null, now.shift(), now.shiftSource(), List.of(), null, 0, 0, List.of());
            }
            var history = organization.weeklyOffs(branch);
            var own = personal.weeklyOffs(employeeId);
            Function<LocalDate, List<WeeklyOffHistory.Rule>> pattern =
                    date -> own.apply(date) != null ? own.apply(date) : history.on(date);
            var offs = pattern.apply(today).stream().map(r -> new Off(r.dayOfWeek(), r.weeks(), r.halfDay())).toList();
            var found = holidays.calendarOf(branch, year);
            var mine = optional.mine(year);
            var choice = mine.days().stream().collect(java.util.stream.Collectors.toMap(OptionalHolidays.Day::date, d -> d));
            var list = found.isEmpty() ? List.<Holiday>of()
                    : holidays.forBranch(branch, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)).entrySet().stream()
                            .sorted(java.util.Map.Entry.comparingByKey())
                            .map(e -> new Holiday(e.getKey(), e.getValue().name(), e.getValue().optional(),
                                    WeeklyOffHistory
                                            .ruleFor(pattern.apply(e.getKey()), e.getKey()).filter(r -> !r.halfDay()).isPresent(),
                                    choice.containsKey(e.getKey()) && choice.get(e.getKey()).picked(),
                                    choice.containsKey(e.getKey()) && choice.get(e.getKey()).canChange())).toList();
            var names = organization.branchNames(List.of(branch));
            return new View(year, names.get(branch), now.shift(), now.shiftSource(), offs,
                    found.map(c -> c.getName()).orElse(null), found.map(c -> c.getOptionalLimit()).orElse(0), mine.picked(), list);
        });
    }
}

package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.HolidayCalendar;
import ai.coyot.hr.attendance.domain.OptionalHolidayPick;
import ai.coyot.hr.attendance.infrastructure.OptionalHolidayPickRepository;
import ai.coyot.hr.employee.application.JobChanged;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.NotificationType;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.organization.application.WeeklyOffsChanged;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The optional holidays people pick, up to the limit of their branch's holiday calendar in a year. A picked day is a
 * holiday for that person. They choose until the day before; HR also afterwards, until the month is locked. When the
 * holiday, the branch, the weekly offs or the job changes so that the day is no optional holiday any more, the pick
 * falls away.
 */
@Service
public class OptionalHolidays {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);

    @Schema(name = "OptionalHolidayDay")
    public record Day(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean picked,
            /** It falls on a weekly off, so there is nothing to pick. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean onWeeklyOff,
            /** The person looking may pick it, or undo it, now. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canChange) {
    }

    @Schema(name = "OptionalHolidayYear")
    public record Year(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int year,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int limit,
            /** Everything picked this year, also at a branch where the person worked before. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int picked,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Day> days) {
    }

    public record Pick(UUID employeeId, LocalDate date) {
    }

    private final OptionalHolidayPickRepository picks;
    private final HolidayService holidays;
    private final WorkCalendar calendar;
    private final AttendanceLocks locks;
    private final DailyAttendance daily;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final Notifications notifications;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    OptionalHolidays(OptionalHolidayPickRepository picks, HolidayService holidays, WorkCalendar calendar, AttendanceLocks locks,
            DailyAttendance daily, PeopleLookup people, OrganizationLookup organization, Notifications notifications,
            ApplicationEventPublisher events, TransactionTemplate transaction, Clock clock) {
        this.picks = picks;
        this.holidays = holidays;
        this.calendar = calendar;
        this.locks = locks;
        this.daily = daily;
        this.people = people;
        this.organization = organization;
        this.notifications = notifications;
        this.events = events;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- the person -----

    public void pickMine(LocalDate date) {
        change(me(), date, true, false);
    }

    public void undoMine(LocalDate date) {
        change(me(), date, false, false);
    }

    /** The signed-in person's optional holidays of a year. */
    Year mine(int year) {
        return year(me(), year, false, true);
    }

    // ----- HR, on the person's Leave tab -----

    public Year of(UUID employeeId, int year) {
        TenantContext.require(Permission.LEAVE_VIEW);
        requireYear(year);
        return transaction.execute(tx -> {
            people.requireReach(Permission.LEAVE_VIEW, employeeId);
            var may = TenantContext.current().permissions().contains(Permission.LEAVE_MANAGE)
                    && people.reaches(Permission.LEAVE_MANAGE, employeeId) && !people.isMe(employeeId);
            return year(employeeId, year, true, may);
        });
    }

    public void change(UUID employeeId, LocalDate date, boolean pick) {
        TenantContext.require(Permission.LEAVE_MANAGE);
        transaction.executeWithoutResult(tx -> {
            people.requireReachForChange(Permission.LEAVE_MANAGE, employeeId);
            change(employeeId, date, pick, true);
        });
    }

    // ----- for other modules -----

    /** Everybody's picks between two days. No permission check: for services. */
    public List<Pick> between(LocalDate from, LocalDate to) {
        return picks.findByActiveTrueAndHolidayDateBetweenOrderByHolidayDateAsc(from, to).stream()
                .map(p -> new Pick(p.getEmployeeId(), p.getHolidayDate())).toList();
    }

    // ----- the rules -----

    private Year year(UUID employeeId, int year, boolean hr, boolean may) {
        var from = LocalDate.of(year, 1, 1);
        var to = LocalDate.of(year, 12, 31);
        var mine = picks.findByEmployeeIdAndActiveTrueAndHolidayDateBetween(employeeId, from, to).stream()
                .map(OptionalHolidayPick::getHolidayDate).collect(Collectors.toSet());
        var employed = people.employedDays(employeeId, from, to);
        var days = calendar.days(employeeId, from, to).stream()
                .filter(d -> d.optionalHolidayName() != null && employed.contains(d.date())).toList();
        var limit = days.stream().map(WorkCalendar.WorkDay::locationId).reduce((a, b) -> b)
                .map(branch -> limit(branch, year)).orElse(0);
        return new Year(year, limit, mine.size(), days.stream().map(d -> {
            var picked = mine.contains(d.date());
            var weeklyOff = d.kind() == WorkCalendar.Kind.WEEKLY_OFF;
            return new Day(d.date(), d.optionalHolidayName(), picked, weeklyOff, may && !weeklyOff
                    && (picked || mine.size() < limit(d.locationId(), year)) && inTime(employeeId, d, hr));
        }).toList());
    }

    private int limit(UUID branch, int year) {
        return holidays.calendarOf(branch, year).map(HolidayCalendar::getOptionalLimit).orElse(0);
    }

    private boolean inTime(UUID employeeId, WorkCalendar.WorkDay day, boolean hr) {
        return (hr || day.date().isAfter(organization.todayAt(day.locationId(), clock.instant())))
                && !locks.isLockedFor(employeeId, day.date());
    }

    private void change(UUID employeeId, LocalDate date, boolean pick, boolean hr) {
        if (date == null) {
            throw new AttendanceException("optional.not-there");
        }
        requireYear(date.getYear());
        transaction.executeWithoutResult(tx -> {
            daily.oneAtATime(employeeId); // two picks sent together cannot both use the last one
            var row = picks.findByEmployeeIdAndHolidayDate(employeeId, date)
                    .orElseGet(() -> new OptionalHolidayPick(employeeId, date));
            if (row.isActive() == pick) {
                return; // tapped twice
            }
            var day = calendar.day(employeeId, date);
            if (day.locationId() == null || day.optionalHolidayName() == null
                    || !people.employedDays(employeeId, date, date).contains(date)) {
                throw new AttendanceException("optional.not-there");
            }
            if (locks.isLockedFor(employeeId, date)) {
                throw new AttendanceException("month.locked");
            }
            if (!inTime(employeeId, day, hr)) {
                throw new AttendanceException("optional.too-late");
            }
            if (pick) {
                if (day.kind() == WorkCalendar.Kind.WEEKLY_OFF) {
                    throw new AttendanceException("optional.weekly-off");
                }
                var limit = limit(day.locationId(), date.getYear());
                if (picks.findByEmployeeIdAndActiveTrueAndHolidayDateBetween(employeeId, LocalDate.of(date.getYear(), 1, 1),
                        LocalDate.of(date.getYear(), 12, 31)).size() >= limit) {
                    throw new AttendanceException("optional.limit", List.of(String.valueOf(limit)));
                }
            }
            save(row, pick, hr);
            tell(employeeId, day, pick, hr);
        });
    }

    private void save(OptionalHolidayPick row, boolean active, boolean hr) {
        row.setActive(active);
        row.setByHr(hr);
        row.touch(TenantContext.current().userId(), clock.instant());
        picks.saveAndFlush(row);
        events.publishEvent(new PersonCalendarChanged(row.getEmployeeId(), row.getHolidayDate())); // leave counts its days again
        daily.leaveChanged(row.getEmployeeId(), row.getHolidayDate(), row.getHolidayDate());
    }

    // ----- when something else changes -----

    /** A holiday taken out of the calendar, moved, or made public; or a branch on another calendar. */
    @EventListener
    void holidays(OptionalHolidaysChanged change) {
        for (var pick : picks.findByActiveTrueAndHolidayDateIn(change.dates())) {
            if (people.placementOn(pick.getEmployeeId(), pick.getHolidayDate())
                    .filter(p -> change.branchIds().contains(p.branchId())).isPresent()) {
                check(pick, true);
            }
        }
    }

    @EventListener
    void weeklyOffs(WeeklyOffsChanged change) {
        for (var pick : picks.findByActiveTrueAndHolidayDateGreaterThanEqual(change.from())) {
            if (people.placementOn(pick.getEmployeeId(), pick.getHolidayDate())
                    .filter(p -> change.locationId().equals(p.branchId())).isPresent()) {
                check(pick, false);
            }
        }
    }

    @EventListener
    void own(PersonCalendarChanged change) {
        from(change.employeeId(), change.from());
    }

    @EventListener
    void job(JobChanged change) {
        from(change.employeeId(), change.from());
    }

    private void from(UUID employeeId, LocalDate from) {
        picks.findByEmployeeIdAndActiveTrueAndHolidayDateGreaterThanEqual(employeeId, from).forEach(p -> check(p, false));
    }

    /** Takes the pick back when its day is no optional holiday for the person any more. Locked days stay as they are. */
    private void check(OptionalHolidayPick pick, boolean refuseLocked) {
        var id = pick.getEmployeeId();
        var date = pick.getHolidayDate();
        var day = calendar.day(id, date);
        var employed = people.employedDays(id, date, date).contains(date);
        if (employed && day.optionalHolidayName() != null && day.kind() != WorkCalendar.Kind.WEEKLY_OFF) {
            return;
        }
        if (locks.isLockedFor(id, date)) {
            if (refuseLocked) {
                throw new AttendanceException("month.locked");
            }
            return;
        }
        save(pick, false, true);
        if (employed && day.holidayName() == null) { // a public holiday now: the person still has the day off
            people.userIdOf(id).ifPresent(user -> notifications.send(new Notice(user, Types.REMOVED,
                    Map.of("date", DATE.format(date)), "/me/time")));
        }
    }

    // ----- helpers -----

    private void tell(UUID employeeId, WorkCalendar.WorkDay day, boolean pick, boolean hr) {
        var me = TenantContext.current().userId();
        var params = Map.of("name", people.labels(List.of(employeeId)).get(employeeId).name(), "holiday",
                day.optionalHolidayName(), "date", DATE.format(day.date()), "change", pick ? "picked" : "no longer takes");
        people.managerOf(employeeId).flatMap(people::userIdOf).filter(u -> !u.equals(me))
                .ifPresent(u -> notifications.send(new Notice(u, Types.PICKED, params, "/people/leave")));
        if (hr) {
            people.userIdOf(employeeId).filter(u -> !u.equals(me)).ifPresent(u -> notifications.send(new Notice(u, Types.BY_HR,
                    Map.of("holiday", day.optionalHolidayName(), "date", DATE.format(day.date()), "change",
                            pick ? "added" : "took back"), "/me/time")));
        }
    }

    private UUID me() {
        return people.myEmployeeId().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static void requireYear(int year) {
        if (year < 2000 || year > 2100) {
            throw new AttendanceException("calendar.year");
        }
    }

    @Configuration
    static class Types {

        static final String PICKED = "attendance.optional-holiday";
        static final String BY_HR = "attendance.optional-holiday-by-hr";
        static final String REMOVED = "attendance.optional-holiday-removed";

        @Bean
        NotificationType optionalHolidayPicked() {
            return new NotificationType(PICKED, "Someone in my team picks or undoes an optional holiday",
                    "{name} {change} {holiday}", "{name} {change} the optional holiday {holiday} on {date}.",
                    List.of("name", "holiday", "date", "change"), false);
        }

        @Bean
        NotificationType optionalHolidayByHr() {
            return new NotificationType(BY_HR, "HR changed my optional holidays", "HR {change} your optional holiday {holiday}",
                    "HR {change} your optional holiday {holiday} on {date}.", List.of("holiday", "date", "change"));
        }

        @Bean
        NotificationType optionalHolidayRemoved() {
            return new NotificationType(REMOVED, "An optional holiday I picked falls away", "Your optional holiday on {date} falls away",
                    "The optional holiday you picked on {date} no longer applies, because the holidays, weekly offs or your branch"
                            + " changed. You can pick another one.", List.of("date"));
        }
    }
}

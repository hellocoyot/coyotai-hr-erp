package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.application.PunchDays.Stamp;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Gives a person's punches the business day they count for, with the rule of {@link PunchDays}: a new punch when it is
 * made, and saved punches again when a shift was entered or changed afterwards, or a punch near them was added or
 * cancelled. Callers hold the transaction and calculate the days again.
 */
@Component
class PunchDating {

    private final PunchRepository punches;
    private final AttendanceDayRepository days;
    private final WorkCalendar calendar;
    private final AttendanceLocks locks;
    private final OrganizationLookup organization;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    PunchDating(PunchRepository punches, AttendanceDayRepository days, WorkCalendar calendar, AttendanceLocks locks,
            OrganizationLookup organization, JdbcTemplate jdbc, Clock clock) {
        this.punches = punches;
        this.days = days;
        this.calendar = calendar;
        this.locks = locks;
        this.organization = organization;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** One at a time for each person: two punches at once, or a punch while the hourly job runs, must not collide. */
    static void oneAtATime(JdbcTemplate jdbc, UUID employeeId) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "attendance:" + employeeId);
    }

    /** The business day of a punch at this clock time. */
    LocalDate dayOf(UUID employeeId, Punch.Kind kind, LocalDateTime local) {
        return dayOf(employeeId, kind, local, List.of(), List.of());
    }

    /**
     * The same, for a request that also changes other punches.
     *
     * @param added the other punches the request adds
     * @param removed punches the request takes away
     */
    LocalDate dayOf(UUID employeeId, Punch.Kind kind, LocalDateTime local, List<Stamp> added, List<UUID> removed) {
        var before = new ArrayList<>(added);
        near(employeeId, local.toLocalDate()).stream().filter(p -> !removed.contains(p.getId())).forEach(p -> before.add(stamp(p)));
        before.removeIf(p -> p.at().isAfter(local));
        before.sort(java.util.Comparator.comparing(Stamp::at));
        return PunchDays.dayOf(kind == Punch.Kind.IN, local, days(employeeId, local.toLocalDate(), local.toLocalDate()), before);
    }

    /** Whether the person's latest punch is a punch-in, so the next one is a punch-out. */
    boolean isIn(UUID employeeId, LocalDateTime local) {
        return near(employeeId, local.toLocalDate()).stream().reduce((a, b) -> b)
                .filter(p -> p.getKind() == Punch.Kind.IN).isPresent();
    }

    /**
     * Works out again which day the saved punches count for, for the days from {@code from} to {@code to}: a punch is
     * moved when it leaves or joins one of these days. No punch moves to a day before {@code from}, and none out of or
     * into a locked month. Returns the days whose punches changed.
     */
    TreeSet<LocalDate> settle(UUID employeeId, LocalDate from, LocalDate to) {
        oneAtATime(jdbc, employeeId);
        var changed = new TreeSet<LocalDate>();
        var rows = punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, from.minusDays(1), to.plusDays(1))
                .stream().filter(p -> !p.isCancelled()).toList();
        if (rows.isEmpty()) {
            return changed;
        }
        var worked = days(employeeId, from, to);
        var before = new ArrayList<Stamp>();
        for (var punch : rows) {
            var stamp = stamp(punch);
            var old = punch.getBusinessDate();
            var day = PunchDays.dayOf(stamp.in(), stamp.at(), worked, before);
            if (!day.equals(old) && !day.isBefore(from) && (within(old, from, to) || within(day, from, to))
                    && !locked(employeeId, old) && !locked(employeeId, day)) {
                punch.moveTo(day);
                punch.touch(TenantContext.current().userId(), clock.instant());
                changed.add(old);
                changed.add(day);
            }
            before.add(new Stamp(stamp.in(), stamp.at(), punch.getBusinessDate()));
        }
        punches.flush();
        return changed;
    }

    private static boolean within(LocalDate day, LocalDate from, LocalDate to) {
        return !day.isBefore(from) && !day.isAfter(to);
    }

    private boolean locked(UUID employeeId, LocalDate day) {
        return locks.isLockedFor(employeeId, day) || days.findByEmployeeIdAndWorkDate(employeeId, day)
                .filter(d -> locks.isLockedAt(d.getLocationId(), day)).isPresent();
    }

    /** The punches (not cancelled) that count for the day before, this day or the next one, oldest first. */
    private List<Punch> near(UUID employeeId, LocalDate date) {
        return punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(employeeId, date.minusDays(1), date.plusDays(1))
                .stream().filter(p -> !p.isCancelled()).toList();
    }

    private Stamp stamp(Punch punch) {
        var zone = organization.timeZoneOf(punch.getLocationId()).map(ZoneId::of).orElse(ZoneOffset.UTC);
        return new Stamp(punch.getKind() == Punch.Kind.IN, punch.getPunchedAt().atZone(zone).toLocalDateTime(),
                punch.getBusinessDate());
    }

    /** The person's days, read once for the stretch and one by one outside it. */
    private Function<LocalDate, WorkCalendar.WorkDay> days(UUID employeeId, LocalDate from, LocalDate to) {
        var known = new HashMap<LocalDate, WorkCalendar.WorkDay>();
        for (var start = from.minusDays(1); !start.isAfter(to.plusDays(1)); start = start.plusDays(WorkCalendar.MOST_DAYS)) {
            var end = start.plusDays(WorkCalendar.MOST_DAYS - 1L);
            calendar.days(employeeId, start, end.isAfter(to.plusDays(1)) ? to.plusDays(1) : end)
                    .forEach(d -> known.put(d.date(), d));
        }
        return date -> known.computeIfAbsent(date, d -> calendar.day(employeeId, d));
    }
}

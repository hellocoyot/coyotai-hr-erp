package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.employee.application.DashboardPeople;
import ai.coyot.hr.employee.application.DashboardPeople.Who;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The attendance cards of the HR dashboard (step 2.8): who is absent or late today, who has a day with a missing punch,
 * and the month so far. It reads the calculated days, as People → Attendance does. Only "absent today" needs a rule of
 * its own, because a day without punches is not "Absent" before it is over: someone counts once the company's "you have
 * not punched in" time has passed since their shift began (owner's decision, 2026-12-30).
 */
@Service
public class AttendanceDashboard {

    /** How far back a missing punch is listed (owner's decision, 2026-12-30). */
    static final int MISSING_PUNCH_DAYS = 30;
    /** The most names a list carries; the count is always complete. */
    static final int MOST_ITEMS = 500;

    /** One name in a list; what is filled in depends on the list. */
    @Schema(name = "AttendanceDashboardPerson")
    public record Item(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            /** Absent: the shift, and when the person was expected (the middle of the shift after half a day of leave). */
            String shiftName,
            LocalTime expectedAt,
            /** Absent: leave was asked for this day and is not decided. */
            Boolean leaveWaiting,
            Integer lateMinutes,
            /** Missing punches: how many days, and the last of them. */
            Integer days,
            LocalDate lastDay) {
    }

    @Schema(name = "AttendanceDashboardList")
    public record Names(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long count,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Item> items) {
    }

    /** Everybody's days of this month added up, with the numbers of the Attendance page. */
    @Schema(name = "AttendanceDashboardMonth")
    public record Month(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate month,
            /** The last day counted, which is yesterday; empty on the first day of a month. */
            LocalDate upTo,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int present,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int halfDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal absent,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal leaveDays,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int lateArrivals,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int missingPunches,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int overtimeMinutes) {
    }

    @Schema(name = "AttendanceDashboard")
    public record Dashboard(
            /** Someone counts as absent this long after their shift began. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int absentAfterMinutes,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Names absent,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Names late,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Names missingPunches,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Month month) {
    }

    private final DashboardPeople people;
    private final AttendanceDayRepository days;
    private final PunchRepository punches;
    private final ExtraShiftRepository extras;
    private final AttendanceLocks locks;
    private final AttendanceRules rules;
    private final WorkCalendar calendar;
    private final OrganizationLookup organization;
    private final ObjectProvider<LeaveOnDays> leave;
    private final Clock clock;

    AttendanceDashboard(DashboardPeople people, AttendanceDayRepository days, PunchRepository punches, ExtraShiftRepository extras,
            AttendanceLocks locks, AttendanceRules rules, WorkCalendar calendar,
            OrganizationLookup organization, ObjectProvider<LeaveOnDays> leave, Clock clock) {
        this.people = people;
        this.days = days;
        this.punches = punches;
        this.extras = extras;
        this.locks = locks;
        this.rules = rules;
        this.calendar = calendar;
        this.organization = organization;
        this.leave = leave;
        this.clock = clock;
    }

    /** The cards, optionally for one legal company and/or one branch. */
    @Transactional(readOnly = true)
    public Dashboard get(UUID legalEntityId, UUID branchId) {
        var now = clock.instant();
        var everyone = people.visible(Permission.ATTENDANCE_VIEW, legalEntityId, branchId).stream()
                .collect(Collectors.toMap(Who::id, Function.identity(), (a, b) -> a, java.util.LinkedHashMap::new));
        var minutes = rules.current().getMissingInAlertMinutes();
        // Today is the date at each person's branch, so in a company with branches far apart there can be two of them.
        var absent = new ArrayList<Item>();
        var late = new ArrayList<Item>();
        for (var today : everyone.values().stream().map(Who::today).collect(Collectors.toCollection(TreeSet::new))) {
            var rows = days.findByWorkDate(today).stream().filter(d -> {
                var who = everyone.get(d.getEmployeeId());
                return who != null && who.employed() && who.today().equals(today);
            }).toList();
            absent.addAll(absent(rows, today, everyone, now, minutes));
            rows.stream().filter(d -> d.getLateMinutes() > 0).forEach(d -> late.add(
                    item(everyone.get(d.getEmployeeId()), null, null, null, d.getLateMinutes(), null, null)));
        }
        return new Dashboard(minutes,
                names(absent, Comparator.comparing(Item::expectedAt)),
                names(late, Comparator.comparing(Item::lateMinutes).reversed()),
                names(missingPunches(everyone), Comparator.comparing(Item::lastDay).reversed()),
                month(everyone, now));
    }

    // ----- today -----

    /** {@code rows}: the days of {@code today} of the people shown. */
    private List<Item> absent(List<AttendanceDay> rows, LocalDate today, Map<UUID, Who> everyone, Instant now, int minutes) {
        var zones = new HashMap<UUID, ZoneId>();
        var shifts = new HashMap<UUID, Optional<WorkCalendar.ShiftRules>>();
        var expected = new HashMap<UUID, WorkCalendar.WorkDay>();
        for (var d : rows) {
            // A weekly off, a holiday, a whole day of leave and a day without a shift have a status of their own.
            if (d.getStatus() != AttendanceDay.Status.IN_PROGRESS || d.getFirstIn() != null || d.getShiftId() == null
                    || d.getLocationId() == null) {
                continue;
            }
            var shift = shifts.computeIfAbsent(d.getShiftId(), id -> calendar.shiftOn(id, today));
            if (shift.isEmpty() || shift.get().flexible()) {
                continue;
            }
            var day = new WorkCalendar.WorkDay(today, WorkCalendar.Kind.WORKING, false, null, null, d.getLocationId(),
                    WorkCalendar.ShiftSource.OWN, shift.get());
            if (d.getPaidLeaveDays().add(d.getUnpaidLeaveDays()).signum() > 0) {
                var away = leave.stream().findFirst().map(l -> l.approved(d.getEmployeeId(), today, today).get(today)).orElse(null);
                day = away == null ? day : DayCalculator.besideHalfLeave(day, away.firstHalf());
            }
            var zone = zones.computeIfAbsent(d.getLocationId(), this::zone);
            if (!now.isBefore(startOf(day).atZone(zone).toInstant().plus(Duration.ofMinutes(minutes)))) {
                expected.put(d.getEmployeeId(), day);
            }
        }
        if (expected.isEmpty()) {
            return List.of();
        }
        expected.keySet().removeAll(notMissed(expected, today));
        var asked = leave.stream().flatMap(l -> l.undecided(today, today).stream()).map(LeaveOnDays.Waiting::employeeId)
                .collect(Collectors.toSet());
        return expected.entrySet().stream().map(e -> item(everyone.get(e.getKey()), e.getValue().shift().name(),
                e.getValue().shift().startTime(), asked.contains(e.getKey()), null, null, null)).toList();
    }

    /** Who has not punched in and still is not absent. */
    private Set<UUID> notMissed(Map<UUID, WorkCalendar.WorkDay> expected, LocalDate today) {
        var ids = List.copyOf(expected.keySet());
        // On a half-day weekly off nobody knows which half is worked, so only the end of the day can tell.
        var out = new HashSet<>(calendar.withHalfDayOff(expected.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().locationId())), today));
        // Any punch counts as having come: also one that closed a duty of the day before.
        punches.findByEmployeeIdInAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(ids, today, today).stream()
                .filter(p -> !p.isCancelled()).map(Punch::getEmployeeId).forEach(out::add);
        // Still at work since yesterday.
        days.findByEmployeeIdInAndWorkDateBetween(ids, today.minusDays(1), today.minusDays(1)).stream()
                .filter(d -> d.getStatus() == AttendanceDay.Status.IN_PROGRESS && d.getFirstIn() != null && d.getLastOut() == null)
                .map(AttendanceDay::getEmployeeId).forEach(out::add);
        return out;
    }

    private static LocalDateTime startOf(WorkCalendar.WorkDay day) {
        return day.date().atTime(day.shift().startTime());
    }

    private ZoneId zone(UUID branch) {
        return ZoneId.of(organization.timeZoneOf(branch).orElse("UTC"));
    }

    // ----- days that are over -----

    /** Also of people who have left: their month cannot be locked before the punches are put right. */
    private List<Item> missingPunches(Map<UUID, Who> everyone) {
        if (everyone.isEmpty()) {
            return List.of();
        }
        var todays = everyone.values().stream().map(Who::today).collect(Collectors.toCollection(TreeSet::new));
        var from = todays.first().minusDays(MISSING_PUNCH_DAYS);
        var to = todays.last().minusDays(1);
        var locked = new HashMap<Map.Entry<UUID, YearMonth>, Boolean>();
        var found = new HashMap<UUID, TreeSet<LocalDate>>();
        days.findByStatusAndWorkDateBetween(AttendanceDay.Status.MISSING_PUNCH, from, to).stream()
                .filter(d -> d.getLocationId() == null || !locked.computeIfAbsent(Map.entry(d.getLocationId(), YearMonth.from(d.getWorkDate())),
                        k -> locks.isLockedAt(d.getLocationId(), d.getWorkDate())))
                .forEach(d -> found.computeIfAbsent(d.getEmployeeId(), k -> new TreeSet<>()).add(d.getWorkDate()));
        // Extra work has punches of its own; the lock asks for them too.
        extras.agreed(from, to).stream().filter(e -> e.getState() == ExtraShift.State.MISSING_PUNCH && everyone.containsKey(e.getEmployeeId())
                        && !locks.isLockedFor(e.getEmployeeId(), e.getWorkDate()))
                .forEach(e -> found.computeIfAbsent(e.getEmployeeId(), k -> new TreeSet<>()).add(e.getWorkDate()));
        var out = new ArrayList<Item>();
        found.forEach((id, dates) -> {
            var who = everyone.get(id);
            if (who == null) {
                return;
            }
            var mine = dates.subSet(who.today().minusDays(MISSING_PUNCH_DAYS), who.today()); // today itself is not over
            if (!mine.isEmpty()) {
                out.add(item(who, null, null, null, null, mine.size(), mine.last()));
            }
        });
        return out;
    }

    /**
     * From the first of the month up to yesterday; with branches far apart, up to the last day that is over for
     * everybody. People who left count with the days they still worked.
     */
    private Month month(Map<UUID, Who> everyone, Instant now) {
        var today = everyone.values().stream().map(Who::today).min(LocalDate::compareTo).orElseGet(() -> organization.today(now));
        var first = today.withDayOfMonth(1);
        var upTo = today.minusDays(1);
        var begun = !upTo.isBefore(first);
        var rows = !begun ? List.<AttendanceDay>of() : days.findByWorkDateBetween(first, upTo).stream()
                .filter(d -> everyone.containsKey(d.getEmployeeId()) && d.getStatus() != AttendanceDay.Status.NOT_EMPLOYED).toList();
        var extra = !begun ? List.<ExtraShift>of() : extras.agreed(first, upTo).stream()
                .filter(e -> everyone.containsKey(e.getEmployeeId())).toList();
        var t = AttendanceDays.total(null, null, rows, extra);
        return new Month(first, begun ? upTo : null, t.present(), t.halfDays(), t.absent(), t.paidLeaveDays().add(t.unpaidLeaveDays()),
                t.lateDays(), t.missingPunch(), t.overtimeApprovedMinutes() + t.extraOvertimeApprovedMinutes());
    }

    // ----- helpers -----

    private static Item item(Who who, String shift, LocalTime expectedAt, Boolean leaveWaiting, Integer lateMinutes, Integer days, LocalDate lastDay) {
        return new Item(who.id(), who.name(), who.number(), shift, expectedAt, leaveWaiting, lateMinutes, days, lastDay);
    }

    private static Names names(List<Item> items, Comparator<Item> order) {
        var sorted = items.stream().sorted(order.thenComparing(i -> i.name().toLowerCase()).thenComparing(Item::employeeId)).toList();
        return new Names(sorted.size(), sorted.size() > MOST_ITEMS ? sorted.subList(0, MOST_ITEMS) : sorted);
    }
}

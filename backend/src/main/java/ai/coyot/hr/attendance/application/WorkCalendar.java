package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.EmployeeShift;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.LocationDefaultShift;
import ai.coyot.hr.attendance.domain.Shift;
import ai.coyot.hr.attendance.domain.ShiftVersion;
import ai.coyot.hr.attendance.infrastructure.EmployeeShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.LocationDefaultShiftRepository;
import ai.coyot.hr.attendance.infrastructure.OptionalHolidayPickRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftVersionRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.organization.application.WeeklyOffHistory;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that answers "for this person on this day: which shift, and is it a working day, a weekly off or a
 * holiday?". Attendance calculation, leave and the dashboards ask here, so the rules live (and are tested) once.
 *
 * <p>Rules: a person's own weekly offs count instead of the branch's from the date they were given. The branch is the one in the person's job on that day (no job, no branch: an ordinary working day with no
 * shift). A day that is a whole-day weekly off is a weekly off even when a holiday falls on it (it does not count
 * twice; the holiday name is still given). A public holiday beats a half-day weekly off. An optional holiday counts
 * as a holiday only for the people who picked it. The shift is the person's own from the
 * latest start date up to the day, else the branch's default shift, else none.
 */
@Service
@Transactional(readOnly = true)
public class WorkCalendar {

    static final int MOST_DAYS = 400;

    public enum Kind { WORKING, WEEKLY_OFF, HOLIDAY }

    public enum ShiftSource { OWN, BRANCH_DEFAULT, NONE }

    /** The shift rules on a day, as the attendance calculation needs them. */
    public record ShiftRules(UUID id, String name, boolean flexible, LocalTime startTime, LocalTime endTime,
            boolean crossesMidnight, int breakMinutes, int fullDayMinutes, int halfDayMinutes, int lateGraceMinutes,
            int earlyGraceMinutes) {
    }

    /**
     * Extra work somebody agreed to, beside their own shift. {@code start} and {@code end}: the planned time; empty for
     * an extra shift that follows the hours of its shift. {@code shift}: the hours, break and grace it is judged by.
     */
    public record Extra(UUID id, ShiftRules shift, ExtraShift.Kind kind, LocalDateTime start, LocalDateTime end) {

        public Extra(UUID id, ShiftRules shift) {
            this(id, shift, ExtraShift.Kind.EXTRA_SHIFT, null, null);
        }
    }

    /**
     * One day of one person. {@code halfDayOff}: a working day whose half is a weekly off. {@code holidayName}: a
     * public holiday, or an optional one that the person picked (also when the day is a whole weekly off). {@code optionalHolidayName}: an optional
     * holiday that anyone may pick.
     */
    public record WorkDay(LocalDate date, Kind kind, boolean halfDayOff, String holidayName, String optionalHolidayName,
            UUID locationId, ShiftSource shiftSource, ShiftRules shift, List<Extra> extras) {

        /** Someone with no extra work, as almost everyone. */
        public WorkDay(LocalDate date, Kind kind, boolean halfDayOff, String holidayName, String optionalHolidayName,
                UUID locationId, ShiftSource shiftSource, ShiftRules shift) {
            this(date, kind, halfDayOff, holidayName, optionalHolidayName, locationId, shiftSource, shift, List.of());
        }
    }

    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final HolidayService holidays;
    private final ShiftRepository shifts;
    private final EmployeeShiftRepository employeeShifts;
    private final LocationDefaultShiftRepository defaults;
    private final ShiftVersionRepository versions;
    private final PersonalTime personal;
    private final ExtraShiftRepository extraShifts;
    private final OptionalHolidayPickRepository picks;

    WorkCalendar(PeopleLookup people, OrganizationLookup organization, HolidayService holidays,
            ShiftRepository shifts, EmployeeShiftRepository employeeShifts, LocationDefaultShiftRepository defaults,
            ShiftVersionRepository versions, PersonalTime personal, ExtraShiftRepository extraShifts,
            OptionalHolidayPickRepository picks) {
        this.picks = picks;
        this.extraShifts = extraShifts;
        this.personal = personal;
        this.people = people;
        this.organization = organization;
        this.holidays = holidays;
        this.shifts = shifts;
        this.employeeShifts = employeeShifts;
        this.defaults = defaults;
        this.versions = versions;
    }

    public WorkDay day(UUID employeeId, LocalDate date) {
        return days(employeeId, date, date).getFirst();
    }

    /** Every day from {@code from} to {@code to} (at most 400 days) for one person. No permission check: for services. */
    public List<WorkDay> days(UUID employeeId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || from.plusDays(MOST_DAYS).isBefore(to)) {
            throw new AttendanceException("calendar.range");
        }
        var branchByDay = people.branchByDay(employeeId, from, to);
        var weekly = new HashMap<UUID, WeeklyOffHistory>();
        var holidayByBranch = new HashMap<UUID, Map<LocalDate, HolidayService.HolidayInfo>>();
        var defaultShift = new HashMap<UUID, List<LocationDefaultShift>>();
        for (var branch : branchByDay.values().stream().distinct().toList()) {
            weekly.put(branch, organization.weeklyOffs(branch));
            holidayByBranch.put(branch, holidays.forBranch(branch, from, to));
            defaultShift.put(branch, defaults.findByLocationIdOrderByValidFromAsc(branch));
        }
        var ownOffs = personal.weeklyOffs(employeeId);
        var own = employeeShifts.findByEmployeeIdOrderByValidFromAsc(employeeId);
        var shiftsById = new HashMap<UUID, Shift>();
        shifts.findAll().forEach(s -> shiftsById.put(s.getId(), s));
        var versionsByShift = new HashMap<UUID, List<ShiftVersion>>();
        versions.findAll(org.springframework.data.domain.Sort.by("validFrom"))
                .forEach(v -> versionsByShift.computeIfAbsent(v.getShiftId(), k -> new ArrayList<>()).add(v));

        var extras = new HashMap<LocalDate, List<ExtraShift>>();
        extraShifts.agreed(employeeId, from, to)
                .forEach(e -> extras.computeIfAbsent(e.getWorkDate(), k -> new ArrayList<>()).add(e));
        var picked = picks.findByEmployeeIdAndActiveTrueAndHolidayDateBetween(employeeId, from, to).stream()
                .map(p -> p.getHolidayDate()).collect(java.util.stream.Collectors.toSet());
        var out = new ArrayList<WorkDay>();
        for (var date = from; !date.isAfter(to); date = date.plusDays(1)) {
            var branch = branchByDay.get(date);
            var holiday = branch == null ? null : holidayByBranch.get(branch).get(date);
            var holidayName = holiday != null && (!holiday.optional() || picked.contains(date)) ? holiday.name() : null;
            var optionalName = holiday != null && holiday.optional() ? holiday.name() : null;
            var mine = ownOffs.apply(date);
            var off = branch == null ? java.util.Optional.<WeeklyOffHistory.Rule>empty()
                    : WeeklyOffHistory.ruleFor(mine != null ? mine : weekly.get(branch).on(date), date);
            var kind = Kind.WORKING;
            var halfOff = false;
            if (off.isPresent() && !off.get().halfDay()) {
                kind = Kind.WEEKLY_OFF;
            } else if (holidayName != null) {
                kind = Kind.HOLIDAY;
            } else if (off.isPresent()) {
                halfOff = true;
            }
            var source = ShiftSource.NONE;
            Shift shift = null;
            var latest = latest(own, date);
            if (latest != null && latest.getShiftId() != null) {
                shift = shiftsById.get(latest.getShiftId());
                source = ShiftSource.OWN;
            } else if (branch != null && defaultOn(defaultShift.get(branch), date) != null) {
                shift = shiftsById.get(defaultOn(defaultShift.get(branch), date));
                source = ShiftSource.BRANCH_DEFAULT;
            }
            var ownRules = rules(shift, shift == null ? null : versionsByShift.get(shift.getId()), date);
            var plain = new WorkDay(date, kind, halfOff, holidayName, optionalName, branch, source, ownRules);
            out.add(!extras.containsKey(date) ? plain : new WorkDay(date, kind, halfOff, holidayName, optionalName, branch,
                    source, ownRules, extrasOn(extras.get(date), plain, shiftsById, versionsByShift)));
        }
        return out;
    }

    /**
     * Who of these people has half of this working day off. {@code branches}: the branch each of them works at that day.
     * No permission check.
     */
    java.util.Set<UUID> withHalfDayOff(Map<UUID, UUID> branches, LocalDate date) {
        var own = personal.weeklyOffs(branches.keySet());
        var weekly = new HashMap<UUID, WeeklyOffHistory>();
        return branches.entrySet().stream().filter(e -> {
            var mine = own.apply(e.getKey(), date);
            return WeeklyOffHistory.ruleFor(mine != null ? mine
                    : weekly.computeIfAbsent(e.getValue(), organization::weeklyOffs).on(date), date).filter(WeeklyOffHistory.Rule::halfDay).isPresent();
        }).map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet());
    }

    /** One day of a branch, for a calendar. {@code half}: half of the day is a weekly off. */
    public record BranchDay(LocalDate date, boolean weeklyOff, boolean half, String holidayName) {
    }

    /** The weekly offs and public holidays of a branch, without anybody's own weekly offs. No permission check. */
    public List<BranchDay> branchDays(UUID branch, LocalDate from, LocalDate to) {
        var weekly = organization.weeklyOffs(branch);
        var found = holidays.forBranch(branch, from, to);
        return from.datesUntil(to.plusDays(1)).map(date -> {
            var off = WeeklyOffHistory.ruleFor(weekly.on(date), date);
            var holiday = found.get(date);
            return new BranchDay(date, off.isPresent(), off.isPresent() && off.get().halfDay(),
                    holiday == null || holiday.optional() ? null : holiday.name());
        }).toList();
    }

    /** The hours of a shift on a date; empty when there is no such shift. */
    java.util.Optional<ShiftRules> shiftOn(UUID shiftId, LocalDate date) {
        return shifts.findById(shiftId).map(s -> rules(s, versions.findByShiftIdOrderByValidFromAsc(shiftId), date));
    }

    /** The day as it would be with this extra work agreed too; empty when the work does not fit the day (any more). */
    java.util.Optional<WorkDay> with(WorkDay day, ExtraShift row, UUID id) {
        var rules = new HashMap<UUID, List<ShiftVersion>>();
        var shift = new HashMap<UUID, Shift>();
        if (row.getShiftId() != null) {
            shifts.findById(row.getShiftId()).ifPresent(s -> shift.put(s.getId(), s));
            rules.put(row.getShiftId(), versions.findByShiftIdOrderByValidFromAsc(row.getShiftId()));
        }
        return extrasOn(List.of(row), day, shift, rules).stream().findFirst().map(e -> {
            var all = new ArrayList<>(day.extras().stream().filter(o -> !id.equals(o.id())).toList());
            all.add(new Extra(id, e.shift(), e.kind(), e.start(), e.end()));
            return new WorkDay(day.date(), day.kind(), day.halfDayOff(), day.holidayName(), day.optionalHolidayName(),
                    day.locationId(), day.shiftSource(), day.shift(), all);
        });
    }

    /** The agreed extra work of a day, by start. What no longer fits the day is left out. */
    private static List<Extra> extrasOn(List<ExtraShift> rows, WorkDay day, Map<UUID, Shift> shifts, Map<UUID, List<ShiftVersion>> versions) {
        return rows.stream().map(e -> switch (e.getKind()) {
            case EXTRA_SHIFT -> extraShift(e, rules(shifts.get(e.getShiftId()), versions.get(e.getShiftId()), day.date()));
            case OVERTIME -> overtime(e, day);
            case DAY_OFF -> dayOff(e, day);
        }).filter(java.util.Objects::nonNull).sorted(java.util.Comparator.comparing(e -> e.start() != null ? e.start()
                : day.date().atTime(e.shift().startTime()))).toList();
    }

    /** The hours the person agreed to stay, also when the shift gets other hours later. */
    private static Extra extraShift(ExtraShift e, ShiftRules shift) {
        if (shift == null) {
            return null;
        }
        if (e.getStartsAt() == null) { // from before the hours were kept: it follows its shift, unless that has no hours any more
            return shift.flexible() ? null : new Extra(e.getId(), shift);
        }
        return new Extra(e.getId(), at(shift, shift.name(), e.getStartsAt(), e.getEndsAt()), e.getKind(), e.getStartsAt(), e.getEndsAt());
    }

    /**
     * Overtime never covers the person's own shift: when the shift got other hours since, only the longer part of the
     * plan outside it is left. On a half-day weekly off nobody knows which half is worked, so there the whole plan stays.
     */
    private static Extra overtime(ExtraShift e, WorkDay day) {
        var from = e.getStartsAt();
        var to = e.getEndsAt();
        var own = day.shift();
        if (own != null && !own.flexible() && day.kind() == Kind.WORKING && !day.halfDayOff()) {
            var start = day.date().atTime(own.startTime());
            var end = (own.crossesMidnight() ? day.date().plusDays(1) : day.date()).atTime(own.endTime());
            if (from.isBefore(end) && to.isAfter(start)) {
                var before = java.time.Duration.between(from, start);
                var after = java.time.Duration.between(end, to);
                if (!before.isPositive() && !after.isPositive()) {
                    return null;
                }
                if (before.compareTo(after) > 0) {
                    to = start;
                } else {
                    from = end;
                }
            }
        }
        var minutes = (int) java.time.Duration.between(from, to).toMinutes();
        return new Extra(e.getId(), new ShiftRules(null, "Overtime", false, from.toLocalTime(), to.toLocalTime(),
                to.toLocalDate().isAfter(from.toLocalDate()), 0, minutes, minutes / 2, 0, 0), e.getKind(), from, to);
    }

    /** Work on a day off is judged by the person's own shift. The day may be a working day now, or have no shift. */
    private static Extra dayOff(ExtraShift e, WorkDay day) {
        return day.kind() == Kind.WORKING || day.shift() == null ? null
                : new Extra(e.getId(), at(day.shift(), day.shift().name(), e.getStartsAt(), e.getEndsAt()), e.getKind(), e.getStartsAt(), e.getEndsAt());
    }

    /** The shift's rules with other hours. */
    private static ShiftRules at(ShiftRules s, String name, LocalDateTime from, LocalDateTime to) {
        return new ShiftRules(s.id(), name, false, from.toLocalTime(), to.toLocalTime(), to.toLocalDate().isAfter(from.toLocalDate()),
                s.breakMinutes(), s.fullDayMinutes(), s.halfDayMinutes(), s.lateGraceMinutes(), s.earlyGraceMinutes());
    }

    private static UUID defaultOn(List<LocationDefaultShift> history, LocalDate date) {
        UUID found = null;
        for (var row : history) { // oldest first
            if (row.getValidFrom().isAfter(date)) {
                break;
            }
            found = row.getShiftId();
        }
        return found;
    }

    private static EmployeeShift latest(List<EmployeeShift> rows, LocalDate date) {
        EmployeeShift found = null;
        for (var row : rows) {
            if (row.getValidFrom().isAfter(date)) {
                break;
            }
            found = row;
        }
        return found;
    }

    /** The shift's hours on a date: the latest dated version up to then, else the shift as it is now. */
    private static ShiftRules rules(Shift s, List<ShiftVersion> dated, LocalDate date) {
        if (s == null) {
            return null;
        }
        ShiftVersion v = null;
        if (dated != null) {
            for (var candidate : dated) { // oldest first
                if (candidate.getValidFrom().isAfter(date)) {
                    break;
                }
                v = candidate;
            }
        }
        if (v == null) {
            return new ShiftRules(s.getId(), s.getName(), s.isFlexible(), s.getStartTime(), s.getEndTime(),
                    s.crossesMidnight(), s.getBreakMinutes(), s.getFullDayMinutes(), s.getHalfDayMinutes(),
                    s.getLateGraceMinutes(), s.getEarlyGraceMinutes());
        }
        return new ShiftRules(s.getId(), s.getName(), v.isFlexible(), v.getStartTime(), v.getEndTime(),
                v.crossesMidnight(), v.getBreakMinutes(), v.getFullDayMinutes(), v.getHalfDayMinutes(),
                v.getLateGraceMinutes(), v.getEarlyGraceMinutes());
    }
}

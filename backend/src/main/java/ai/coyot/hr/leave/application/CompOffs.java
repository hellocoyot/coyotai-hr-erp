package ai.coyot.hr.leave.application;

import ai.coyot.hr.access.application.RoleLookup;
import ai.coyot.hr.access.domain.BuiltinRole;
import ai.coyot.hr.attendance.application.AttendanceLocks;
import ai.coyot.hr.attendance.application.DaysOffWorked;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.CompOff;
import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import ai.coyot.hr.leave.domain.LeaveBalanceLine.Kind;
import ai.coyot.hr.leave.domain.LeaveDays;
import ai.coyot.hr.leave.domain.LeaveDays.Move;
import ai.coyot.hr.leave.domain.LeaveExpiryReminder;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveBalanceLineRepository;
import ai.coyot.hr.leave.infrastructure.LeaveExpiryReminderRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Compensatory off: days earned by approved work on a weekly off or holiday, each with its own last day. As with every
 * balance, lines are only added; what they should say is worked out again each time and the difference is written. The
 * company's policy on the day worked decides whether a day is earned and how long it can be used. Run everything here
 * inside a transaction, after the person's turn when it writes.
 */
@Service
class CompOffs {

    /** Older work is left as it is: no policy lets a day be used longer than 366 days. */
    private static final int LOOK_BACK = 400;
    private static final int MOST_VALID_DAYS = 366;
    private static final int REMIND_BEFORE = 7;
    private static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);
    private static final LocalDate LATEST = LocalDate.of(2200, 12, 31);

    private final LeaveBalanceLineRepository lines;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveExpiryReminderRepository reminders;
    private final DaysOffWorked worked;
    private final AttendanceLocks locks;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final RoleLookup roles;
    private final Notifications notifications;
    private final Clock clock;

    CompOffs(LeaveBalanceLineRepository lines, LeaveRequestRepository requests, LeaveRequestDayRepository days,
            LeaveExpiryReminderRepository reminders, DaysOffWorked worked, AttendanceLocks locks, PeopleLookup people,
            OrganizationLookup organization, RoleLookup roles, Notifications notifications, Clock clock) {
        this.lines = lines;
        this.requests = requests;
        this.days = days;
        this.reminders = reminders;
        this.worked = worked;
        this.locks = locks;
        this.people = people;
        this.organization = organization;
        this.roles = roles;
        this.notifications = notifications;
        this.clock = clock;
    }

    static boolean is(LeaveType type) {
        return type.getKind() == LeaveType.Kind.COMP_OFF;
    }

    // ----- what there is -----

    /**
     * The rule for using comp off on a day. When the policy no longer gives comp off, days already earned keep the rule
     * of the day they were earned on.
     */
    Optional<LeaveRule> rule(LeavePeople.Person person, LeaveType type, LocalDate day) {
        return person.ruleOn(type, day).or(() -> earned(person.id(), type).stream().filter(e -> !e.until().isBefore(day))
                .max(Comparator.comparing(CompOff.Earned::worked)).flatMap(e -> person.ruleOn(type, e.worked())));
    }

    boolean any(LeavePeople.Person person, LeaveType type) {
        return !of(person.id(), type).isEmpty();
    }

    /**
     * What was earned, used and is left, with approved and waiting leave.
     *
     * @param without a request that is being changed, or null
     * @param extra leave that is being asked for
     */
    CompOff.Standing standing(LeavePeople.Person person, LeaveType type, UUID without, List<Move> extra) {
        var uses = new ArrayList<>(extra);
        uses.addAll(leave(person.id(), type, without));
        of(person.id(), type).stream().filter(l -> l.getKind() == Kind.ADJUSTMENT)
                .forEach(l -> uses.add(new Move(l.getLineDate(), l.getDays().negate())));
        return CompOff.work(earned(person.id(), type), uses);
    }

    /** The first date that the leave being asked for leaves without an earned day; empty when there is enough. */
    Optional<LocalDate> firstShort(LeavePeople.Person person, LeaveType type, UUID without, List<Move> extra) {
        return standing(person, type, without, extra).worseThan(standing(person, type, without, List.of()));
    }

    private List<LeaveBalanceLine> of(UUID employeeId, LeaveType type) {
        return lines.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(employeeId, type.getId(),
                LeaveBalances.CASES.start());
    }

    private record Place(LocalDate worked, LocalDate until, Kind kind) {
    }

    private List<CompOff.Earned> earned(UUID employeeId, LeaveType type) {
        var sums = new LinkedHashMap<Place, BigDecimal>();
        of(employeeId, type).stream().filter(l -> l.getUsableUntil() != null)
                .forEach(l -> sums.merge(new Place(l.getLineDate(), l.getUsableUntil(), l.getKind()), l.getDays(), BigDecimal::add));
        return sums.entrySet().stream().filter(e -> e.getValue().signum() > 0).map(e -> new CompOff.Earned(e.getKey().worked(),
                e.getValue(), e.getKey().until(), e.getKey().kind() == Kind.GIVEN)).toList();
    }

    private List<Move> leave(UUID employeeId, LeaveType type, UUID without) {
        var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(employeeId, EARLIEST, LATEST);
        var live = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .filter(r -> r.isLive() && r.getLeaveTypeId().equals(type.getId()) && !r.getId().equals(without))
                .map(LeaveRequest::getId).collect(Collectors.toSet());
        return found.stream().filter(d -> d.getDays().signum() > 0 && live.contains(d.getRequestId()))
                .map(d -> new Move(d.getLeaveDate(), d.getDays())).toList();
    }

    // ----- keeping the lines right -----

    /** Makes the lines agree with the work that counts, and with what has expired. Returns how many were added. */
    int bringUpToDate(LeavePeople.Person person) {
        var added = 0;
        for (var type : person.types()) {
            if (is(type)) {
                added += earn(person, type) + expire(person, type);
            }
        }
        return added;
    }

    private int earn(LeavePeople.Person person, LeaveType type) {
        var from = person.today().minusDays(LOOK_BACK);
        var all = of(person.id(), type).stream().filter(l -> !l.getLineDate().isBefore(from)).toList();
        var before = all.stream().filter(l -> l.getKind() == Kind.EARNED)
                .collect(Collectors.groupingBy(LeaveBalanceLine::getLineDate, TreeMap::new, Collectors.toList()));
        var wanted = new HashMap<Place, BigDecimal>();
        if (type.isActive()) {
            for (var w : worked.between(person.id(), from, person.today())) {
                var rule = person.ruleOn(type, w.date()).orElse(null);
                var days = rule == null ? LeaveDays.NONE
                        : LeaveRule.earnedForWork(w.workedMinutes(), w.fullDayMinutes(), w.halfDayMinutes());
                // HR gave the day by hand before the work was known here: it does not count twice.
                var known = before.containsKey(w.date()) ? before.get(w.date()).getFirst().getCreatedAt() : null;
                var given = all.stream().filter(l -> l.getKind() == Kind.GIVEN && l.getLineDate().equals(w.date())
                        && (known == null || l.getCreatedAt().isBefore(known))).map(LeaveBalanceLine::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
                days = days.subtract(given).max(LeaveDays.NONE);
                if (days.signum() > 0) {
                    wanted.put(new Place(w.date(), rule.compOffLastDay(w.date()), Kind.EARNED), days);
                }
            }
        }
        before.values().forEach(rows -> rows.forEach(l -> wanted.merge(new Place(l.getLineDate(), l.getUsableUntil(), Kind.EARNED),
                l.getDays().negate(), BigDecimal::add)));
        // What a locked month gave stays as it is.
        wanted.entrySet().removeIf(e -> e.getValue().signum() == 0
                || before.containsKey(e.getKey().worked()) && locks.isLockedFor(person.id(), e.getKey().worked()));
        if (wanted.isEmpty()) {
            return 0;
        }
        var owed = standing(person, type, null, List.of()).owed();
        wanted.entrySet().stream().sorted(Comparator.comparing((Map.Entry<Place, BigDecimal> e) -> e.getKey().worked()).thenComparing(Map.Entry::getValue))
                .forEach(e -> add(new LeaveBalanceLine(person.id(), type.getId(), LeaveBalances.CASES.start(), e.getKey().worked(),
                        Kind.EARNED, e.getValue(), null).usableUntil(e.getKey().until()), null));
        var after = standing(person, type, null, List.of());
        if (after.owed().compareTo(owed) > 0) {
            var less = wanted.entrySet().stream().filter(e -> e.getValue().signum() < 0).map(e -> e.getKey().worked()).min(Comparator.naturalOrder());
            tellHr(person, type, less.orElse(person.today()), after.available(person.today()));
        }
        return wanted.size();
    }

    /** Writes what was not used in time, on the day after the last one; a day given back late is lost the same way. */
    int expire(LeavePeople.Person person, LeaveType type) {
        var wanted = new TreeMap<LocalDate, BigDecimal>();
        standing(person, type, null, List.of()).lots().stream().filter(l -> l.over(person.today()) && l.left().signum() > 0)
                .forEach(l -> wanted.merge(l.earned().until().plusDays(1), l.left().negate(), BigDecimal::add));
        of(person.id(), type).stream().filter(l -> l.getKind() == Kind.EXPIRED)
                .forEach(l -> wanted.merge(l.getLineDate(), l.getDays().negate(), BigDecimal::add));
        wanted.values().removeIf(d -> d.signum() == 0);
        wanted.forEach((date, change) -> add(new LeaveBalanceLine(person.id(), type.getId(), LeaveBalances.CASES.start(), date,
                Kind.EXPIRED, change, null), null));
        return wanted.size();
    }

    // ----- what HR does by hand -----

    /** Gives days for work that is not in the app. {@code until} empty: as long as the policy lets such a day be used. */
    void give(LeavePeople.Person person, LeaveType type, LocalDate day, BigDecimal number, LocalDate until, String why, UUID by) {
        if (number == null || number.compareTo(LeaveDays.HALF) != 0 && number.compareTo(LeaveDays.WHOLE) != 0) {
            throw new LeaveException("leave.comp-off-days");
        }
        if (day == null || day.isAfter(person.today()) || day.isBefore(person.today().minusDays(MOST_VALID_DAYS))) {
            throw new LeaveException("leave.comp-off-worked");
        }
        if (person.yearOn(day).isEmpty()) {
            throw new LeaveException("leave.not-employed");
        }
        // The policy may be newer than the work, when a company has just begun with the app.
        var rule = person.ruleOn(type, day).or(() -> person.ruleOn(type, person.today()))
                .orElseThrow(() -> new LeaveException("leave.no-comp-off"));
        var last = until == null ? rule.compOffLastDay(day) : until;
        if (last.isBefore(person.today())) {
            throw new LeaveException("leave.comp-off-over", List.of(last.toString()));
        }
        if (last.isAfter(person.today().plusDays(MOST_VALID_DAYS))) {
            throw new LeaveException("leave.comp-off-until");
        }
        if (worked.waits(person.id(), day)) {
            throw new LeaveException("leave.comp-off-waits");
        }
        var there = earned(person.id(), type).stream().filter(e -> e.worked().equals(day) && !e.until().isBefore(person.today()))
                .map(CompOff.Earned::days).reduce(number, BigDecimal::add);
        if (there.compareTo(LeaveDays.WHOLE) > 0) {
            throw new LeaveException("leave.comp-off-twice", List.of(day.toString()));
        }
        add(new LeaveBalanceLine(person.id(), type.getId(), LeaveBalances.CASES.start(), day, Kind.GIVEN, number, null)
                .withNote(why).usableUntil(last), by);
        expire(person, type);
    }

    /** Takes days away, those that expire first; never more than there are. */
    void take(LeavePeople.Person person, LeaveType type, BigDecimal number, String why, UUID by) {
        if (number.signum() >= 0) {
            throw new LeaveException("leave.comp-off-by-day");
        }
        var minus = new Move(person.today(), number.negate());
        if (firstShort(person, type, null, List.of(minus)).isPresent()) {
            throw new LeaveException("leave.comp-off-left", List.of(LeaveTexts.number(
                    standing(person, type, null, List.of()).available(person.today()).max(BigDecimal.ZERO))));
        }
        add(new LeaveBalanceLine(person.id(), type.getId(), LeaveBalances.CASES.start(), person.today(), Kind.ADJUSTMENT,
                number, null).withNote(why), by);
        expire(person, type);
    }

    // ----- messages -----

    /** Reminds the person, once, of days that expire within a week and are not used or asked for. */
    void remind(LeavePeople.Person person) {
        var user = people.userIdOf(person.id());
        if (user.isEmpty() || person.yearOn(person.today()).isEmpty()) {
            return;
        }
        for (var type : person.types()) {
            if (!is(type) || !any(person, type)) {
                continue;
            }
            var soon = new TreeMap<LocalDate, BigDecimal>();
            standing(person, type, null, List.of()).usable(person.today()).stream()
                    .filter(l -> !l.earned().until().minusDays(REMIND_BEFORE).isAfter(person.today()))
                    .forEach(l -> soon.merge(l.earned().until(), l.left(), BigDecimal::add));
            soon.forEach((last, left) -> {
                if (reminders.existsByEmployeeIdAndLeaveTypeIdAndLastDay(person.id(), type.getId(), last)) {
                    return;
                }
                var row = new LeaveExpiryReminder(person.id(), type.getId(), last);
                row.touch(null, clock.instant());
                reminders.saveAndFlush(row);
                notifications.send(new Notice(user.get(), LeaveTexts.EXPIRING_NOTICE, Map.of("leave", type.getName(),
                        "days", LeaveTexts.number(left), "date", LeaveTexts.DATE.format(last)), "/me/leave"));
            });
        }
    }

    /** The HR managers whose role covers the person; with none, the Company admins. Never the person themself. */
    private void tellHr(LeavePeople.Person person, LeaveType type, LocalDate day, BigDecimal balance) {
        var place = people.placementOn(person.id(), person.today()).flatMap(p -> organization.branch(p.branchId())
                .map(b -> new RoleLookup.Place(p.branchId(), b.legalEntityId(), p.departmentId())));
        var self = people.userIdOf(person.id()).orElse(null);
        var told = roles.holdersFor(BuiltinRole.HR_MANAGER.name(), null, place).stream().filter(u -> !u.equals(self)).toList();
        if (told.isEmpty()) {
            told = roles.companyAdmins();
        }
        var params = Map.of("name", people.labels(List.of(person.id())).get(person.id()).name(), "leave", type.getName(),
                "date", LeaveTexts.DATE.format(day), "days", LeaveTexts.number(balance));
        told.forEach(u -> notifications.send(new Notice(u, LeaveTexts.TAKEN_BACK_NOTICE, params,
                "/people/employees/" + person.id() + "?tab=leave")));
    }

    private void add(LeaveBalanceLine line, UUID by) {
        line.touch(by, clock.instant());
        lines.saveAndFlush(line);
    }
}

package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.attendance.domain.ExtraWorkEvent;
import ai.coyot.hr.attendance.domain.Shift;
import ai.coyot.hr.attendance.infrastructure.ExtraShiftRepository;
import ai.coyot.hr.attendance.infrastructure.ExtraWorkEventRepository;
import ai.coyot.hr.attendance.infrastructure.ShiftRepository;
import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.identity.application.UserDirectory;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Asking for extra work before it is done (docs/specs/2.6c-planned-extra-work.md): overtime, an extra shift, or work on a
 * weekly off or holiday. The person's manager or HR asks, the person accepts or declines, {@link DailyAttendance}
 * compares the plan with the punches, and the approval engine confirms the hours. Extra work that nobody asked for,
 * or that was not accepted, never counts.
 */
@Service
public class ExtraWork {

    private static final Logger LOG = LoggerFactory.getLogger(ExtraWork.class);

    static final int MOST_EXTRA_SHIFTS = 2;
    static final int MOST_OVERTIMES = 2;
    static final Duration LONGEST = Duration.ofHours(16);

    /** What is asked. {@code shiftId} for an extra shift, the times for the other kinds; an end up to the start is on the next day. */
    public record Ask(UUID employeeId, ExtraShift.Kind kind, LocalDate date, UUID shiftId, LocalTime startTime, LocalTime endTime,
            String reason) {
    }

    /** What to know before asking; nothing here stops it. */
    @Schema(name = "ExtraWorkWarning")
    public enum Warning { OVER_DAILY_LIMIT, NO_COMP_OFF, NO_SIGN_IN, ANSWER_NOT_NEEDED }

    @Schema(name = "ExtraWorkCheck")
    public record Check(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDateTime startsAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDateTime endsAt,
            ExtraShift.Benefit benefit,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Warning> warnings) {
    }

    /** What kind of day it is for a person, so the form can offer the right kind and hours. */
    @Schema(name = "ExtraWorkDay")
    public record Day(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) WorkCalendar.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean halfDayOff,
            String holidayName,
            String shiftName,
            /** Empty without a shift, and for flexible hours. */
            LocalTime startTime,
            LocalTime endTime) {
    }

    private record Plan(LocalDateTime start, LocalDateTime end, UUID shiftId, ExtraShift.Benefit benefit, boolean needsAnswer,
            List<Warning> warnings) {
    }

    private final ExtraShiftRepository extras;
    private final ExtraWorkEventRepository history;
    private final ShiftRepository shifts;
    private final ExtraWorkViews views;
    private final WorkCalendar calendar;
    private final AttendanceRules rules;
    private final AttendanceLocks locks;
    private final DailyAttendance daily;
    private final PeopleLookup people;
    private final UserDirectory users;
    private final OrganizationLookup organization;
    private final Notifications notifications;
    private final AuditLog audit;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ObjectProvider<LeaveOnDays> leave;

    ExtraWork(ExtraShiftRepository extras, ExtraWorkEventRepository history, ShiftRepository shifts, ExtraWorkViews views,
            WorkCalendar calendar, AttendanceRules rules, AttendanceLocks locks, DailyAttendance daily, PeopleLookup people,
            UserDirectory users, OrganizationLookup organization, Notifications notifications, AuditLog audit, JdbcTemplate jdbc,
            TransactionTemplate transaction, Clock clock, ObjectProvider<LeaveOnDays> leave) {
        this.extras = extras;
        this.history = history;
        this.shifts = shifts;
        this.views = views;
        this.calendar = calendar;
        this.rules = rules;
        this.locks = locks;
        this.daily = daily;
        this.people = people;
        this.users = users;
        this.organization = organization;
        this.notifications = notifications;
        this.audit = audit;
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.clock = clock;
        this.leave = leave;
    }

    // ----- asking -----

    public Day day(UUID employeeId, LocalDate date) {
        requireMayAsk(employeeId);
        return transaction.execute(tx -> {
            var day = calendar.day(employeeId, date);
            var shift = day.shift();
            return new Day(day.kind(), day.halfDayOff(), day.holidayName(), shift == null ? null : shift.name(),
                    shift == null || shift.flexible() ? null : shift.startTime(), shift == null || shift.flexible() ? null : shift.endTime());
        });
    }

    /** The same checks as {@link #ask}, without asking: the times as understood, and what to know first. {@code changing}: the request that is changed, or null. */
    public Check check(Ask ask, UUID changing) {
        requireMayAsk(ask.employeeId());
        return transaction.execute(tx -> {
            var plan = plan(ask, changing);
            return new Check(plan.start(), plan.end(), plan.benefit(), plan.warnings());
        });
    }

    public UUID ask(Ask ask) {
        requireMayAsk(ask.employeeId());
        var by = TenantContext.current().userId();
        var why = reason(ask.reason(), "extra.reason");
        return saving(() -> {
            PunchDating.oneAtATime(jdbc, ask.employeeId());
            var plan = plan(ask, null);
            var row = new ExtraShift(ask.employeeId(), ask.kind());
            row.plan(ask.date(), plan.start(), plan.end(), plan.shiftId(), why, plan.benefit(), by);
            if (!plan.needsAnswer()) {
                row.answered(ExtraShift.Answer.ACCEPTED, null, null, null);
            }
            row.touch(by, clock.instant());
            var saved = extras.saveAndFlush(row);
            remember(saved, ExtraWorkEvent.Action.ASKED, times(saved), why);
            calculateAgain(saved.getEmployeeId(), saved.getWorkDate());
            tellEmployee(saved, "attendance.extra-asked", why);
            return saved.getId();
        });
    }

    /** Other times, another day or another reason, before it begins. Other times need a new answer. */
    public void change(UUID id, long version, Ask ask) {
        saving(() -> {
            var row = locked(id);
            requireMayAsk(row.getEmployeeId());
            if (row.getVersion() != version) {
                throw new AttendanceException("record.changed");
            }
            requireNotBegun(row, false);
            var why = reason(ask.reason(), "extra.reason");
            var wanted = new Ask(row.getEmployeeId(), row.getKind(), ask.date(), ask.shiftId(), ask.startTime(), ask.endTime(), why);
            var plan = plan(wanted, id);
            var before = row.getWorkDate();
            var sameTime = before.equals(ask.date()) && plan.start().equals(row.getStartsAt()) && plan.end().equals(row.getEndsAt())
                    && Objects.equals(plan.shiftId(), row.getShiftId());
            var by = TenantContext.current().userId();
            row.plan(ask.date(), plan.start(), plan.end(), plan.shiftId(), why, sameTime ? row.getBenefit() : plan.benefit(), by);
            if (!sameTime) {
                row.answered(plan.needsAnswer() ? ExtraShift.Answer.WAITING : ExtraShift.Answer.ACCEPTED, null, null, null);
            }
            row.touch(by, clock.instant());
            extras.saveAndFlush(row);
            remember(row, ExtraWorkEvent.Action.CHANGED, times(row), why);
            calculateAgain(row.getEmployeeId(), before);
            if (!before.equals(row.getWorkDate())) {
                calculateAgain(row.getEmployeeId(), row.getWorkDate());
            }
            tellEmployee(row, "attendance.extra-changed", why);
            return null;
        });
    }

    /** Taken back before it begins, or later while nobody has answered. */
    public void cancel(UUID id, String reason) {
        saving(() -> {
            var row = locked(id);
            requireMayAsk(row.getEmployeeId());
            requireNotBegun(row, true);
            cancel(row, TenantContext.current().userId(), reason == null || reason.isBlank() ? null : reason(reason, "extra.reason"));
            return null;
        });
    }

    private void cancel(ExtraShift row, UUID by, String why) {
        row.remove();
        row.touch(by, clock.instant());
        extras.saveAndFlush(row);
        remember(row, ExtraWorkEvent.Action.CANCELLED, times(row), why);
        calculateAgain(row.getEmployeeId(), row.getWorkDate());
        tellEmployee(row, "attendance.extra-cancelled", why == null ? "" : why);
    }

    private void requireNotBegun(ExtraShift row, boolean unansweredToo) {
        if (row.isRemoved() || row.getAnswer() != ExtraShift.Answer.WAITING && row.getAnswer() != ExtraShift.Answer.ACCEPTED) {
            throw new AttendanceException("extra.over");
        }
        if (unansweredToo && row.getAnswer() == ExtraShift.Answer.WAITING) {
            return;
        }
        if (!now(row).isBefore(startsAt(row))) {
            throw new AttendanceException("extra.begun");
        }
    }

    // ----- what may be asked -----

    private Plan plan(Ask ask, UUID changing) {
        var date = ask.date();
        var id = ask.employeeId();
        if (ask.kind() == null) {
            throw new AttendanceException("extra.kind");
        }
        // The old way of counting ends the day before this: overtime and days off are asked for from then on.
        var first = ask.kind() == ExtraShift.Kind.EXTRA_SHIFT ? AttendanceRules.EXTRA_SHIFTS_FROM : DayCalculator.PLANNED_WORK_FROM;
        if (date == null || date.isBefore(first) || date.isAfter(organization.today(clock.instant()).plusDays(ExtraWorkViews.DAYS_AHEAD))) {
            throw new AttendanceException("extra.date");
        }
        var days = calendar.days(id, date.minusDays(1), date.plusDays(1));
        var day = days.get(1);
        if (day.locationId() == null || !people.employedDays(id, date, date).contains(date)) {
            throw new AttendanceException("extra.not-employed");
        }
        locks.requireOpenAndStarted(id, date);
        var rule = rules.byDay().apply(date);
        ExtraShift.Benefit benefit = null;
        LocalDateTime start;
        LocalDateTime end;
        switch (ask.kind()) {
            case EXTRA_SHIFT -> {
                if (!rule.extraShifts()) {
                    throw new AttendanceException("extra.off");
                }
                if (ask.shiftId() == null) {
                    throw new AttendanceException("extra.shift");
                }
                var shift = shifts.findById(ask.shiftId()).orElseThrow(() -> new AttendanceException("shift.unknown"));
                if (!shift.isActive()) {
                    throw new AttendanceException("shift.switched-off");
                }
                var hours = calendar.shiftOn(ask.shiftId(), date).orElseThrow();
                if (hours.flexible()) {
                    throw new AttendanceException("extra.flexible");
                }
                start = date.atTime(hours.startTime());
                end = (hours.crossesMidnight() ? date.plusDays(1) : date).atTime(hours.endTime());
            }
            case OVERTIME -> {
                if (day.kind() != WorkCalendar.Kind.WORKING) {
                    throw new AttendanceException("extra.is-day-off");
                }
                requireShiftAndTimes(day, ask);
                start = nearest(day, ask);
                end = until(start, ask.endTime());
                if (Duration.between(start, end).toMinutes() < Math.max(1, rule.overtimeMinMinutes())) {
                    throw new AttendanceException("extra.short", List.of(String.valueOf(rule.overtimeMinMinutes())));
                }
            }
            case DAY_OFF -> {
                if (day.kind() == WorkCalendar.Kind.WORKING) {
                    throw new AttendanceException("extra.not-day-off");
                }
                requireShiftAndTimes(day, ask);
                start = date.atTime(ask.startTime());
                end = until(start, ask.endTime());
                benefit = day.kind() == WorkCalendar.Kind.HOLIDAY ? rule.holidayBenefit() : rule.weeklyOffBenefit();
            }
            default -> throw new IllegalStateException();
        }
        if (Duration.between(start, end).compareTo(LONGEST) > 0) {
            throw new AttendanceException("extra.long");
        }
        if (start.isBefore(now(day.locationId()).truncatedTo(java.time.temporal.ChronoUnit.MINUTES))) {
            throw new AttendanceException("extra.past");
        }
        if (leave.stream().findFirst().map(l -> l.approved(id, date, date).get(date)).filter(LeaveOnDays.DayLeave::wholeDay).isPresent()) {
            throw new AttendanceException("extra.on-leave");
        }
        var standing = extras.standing(id, date.minusDays(1), date.plusDays(1)).stream().filter(e -> !e.getId().equals(changing)).toList();
        requireRoom(ask, days, standing, start, end, changing);

        var warnings = new ArrayList<Warning>();
        if (ask.kind() == ExtraShift.Kind.OVERTIME) {
            var asked = standing.stream().filter(e -> e.getKind() == ExtraShift.Kind.OVERTIME && e.getWorkDate().equals(date))
                    .mapToLong(e -> Duration.between(e.getStartsAt(), e.getEndsAt()).toMinutes()).sum();
            if (asked + Duration.between(start, end).toMinutes() > rule.overtimeDailyLimitMinutes()) {
                warnings.add(Warning.OVER_DAILY_LIMIT);
            }
        }
        if (benefit != null && benefit != ExtraShift.Benefit.EXTRA_PAY
                && !leave.stream().findFirst().map(l -> l.givesCompOff(id, date)).orElse(false)) {
            warnings.add(Warning.NO_COMP_OFF);
        }
        // Somebody who may choose what they earn has to answer.
        var needsAnswer = rule.extraWorkAnswer() || benefit == ExtraShift.Benefit.EMPLOYEE_CHOOSES;
        if (!needsAnswer) {
            warnings.add(Warning.ANSWER_NOT_NEEDED);
        } else if (people.userIdOf(id).isEmpty()) {
            warnings.add(Warning.NO_SIGN_IN);
        }
        return new Plan(start, end, ask.kind() == ExtraShift.Kind.EXTRA_SHIFT ? ask.shiftId() : null, benefit, needsAnswer, List.copyOf(warnings));
    }

    private static void requireShiftAndTimes(WorkCalendar.WorkDay day, Ask ask) {
        if (day.shift() == null) {
            throw new AttendanceException("extra.no-shift");
        }
        if (ask.startTime() == null || ask.endTime() == null) {
            throw new AttendanceException("extra.times");
        }
    }

    private static LocalDateTime until(LocalDateTime start, LocalTime end) {
        var sameDay = start.toLocalDate().atTime(end);
        return sameDay.isAfter(start) ? sameDay : sameDay.plusDays(1);
    }

    /** 06:00 beside a night shift is the morning after it, 00:30 beside an evening shift the night after it. */
    private static LocalDateTime nearest(WorkCalendar.WorkDay day, Ask ask) {
        var onDay = day.date().atTime(ask.startTime());
        var shift = day.shift();
        if (shift.flexible()) {
            return onDay;
        }
        var own = Duty.slot(day.date(), null, shift);
        return gap(own, onDay, until(onDay, ask.endTime())).compareTo(
                gap(own, onDay.plusDays(1), until(onDay.plusDays(1), ask.endTime()))) <= 0 ? onDay : onDay.plusDays(1);
    }

    private static Duration gap(Duty.Slot own, LocalDateTime start, LocalDateTime end) {
        if (!start.isBefore(own.end())) {
            return Duration.between(own.end(), start);
        }
        return end.isAfter(own.start()) ? Duration.ZERO : Duration.between(end, own.start());
    }

    /** It must fit between the person's own shifts and everything else that was asked, on this day and the ones beside it. */
    private void requireRoom(Ask ask, List<WorkCalendar.WorkDay> days, List<ExtraShift> standing, LocalDateTime start, LocalDateTime end,
            UUID changing) {
        var date = ask.date();
        var sameKind = standing.stream().filter(e -> e.getKind() == ask.kind() && e.getWorkDate().equals(date)).toList();
        if (ask.kind() == ExtraShift.Kind.EXTRA_SHIFT && sameKind.stream().anyMatch(e -> ask.shiftId().equals(e.getShiftId()))) {
            throw new AttendanceException("extra.twice");
        }
        switch (ask.kind()) {
            case EXTRA_SHIFT -> {
                if (sameKind.size() >= MOST_EXTRA_SHIFTS) {
                    throw new AttendanceException("extra.too-many");
                }
            }
            case OVERTIME -> {
                if (sameKind.size() >= MOST_OVERTIMES) {
                    throw new AttendanceException("extra.too-much-overtime");
                }
            }
            case DAY_OFF -> {
                if (!sameKind.isEmpty()) { // the shift's break would be taken off twice
                    throw new AttendanceException("extra.day-off-twice");
                }
            }
        }
        var id = changing == null ? UUID.randomUUID() : changing;
        var mine = new Duty.Slot(date, id, start, end, ask.kind());
        for (var day : days) {
            for (var slot : Duty.expected(day)) {
                // Which half of a half day is worked is not known, so it cannot clash.
                if (slot.own() && !day.halfDayOff() && clash(slot, mine)) {
                    throw new AttendanceException("extra.overlap");
                }
            }
        }
        for (var other : standing) {
            if (clash(new Duty.Slot(other.getWorkDate(), other.getId(), startsAt(other), endsAt(other), other.getKind()), mine)) {
                throw new AttendanceException("extra.overlap-other");
            }
        }
        // In a row with a shift in a locked month, the punches could no longer be shared out rightly.
        var row = new ExtraShift(ask.employeeId(), ask.kind());
        row.plan(date, start, end, ask.kind() == ExtraShift.Kind.EXTRA_SHIFT ? ask.shiftId() : null, null, null, null);
        var day = calendar.with(days.get(1), row, id).orElseThrow(() -> new AttendanceException("extra.overlap"));
        if (Duty.following(days.get(0), day) != null && locks.isLockedFor(ask.employeeId(), date.minusDays(1))
                || Duty.following(day, days.get(2)) != null && locks.isLockedFor(ask.employeeId(), date.plusDays(1))) {
            throw new AttendanceException("extra.beside-locked");
        }
    }

    /** Two shifts may overlap a little, to hand over; planned hours may not overlap anything. */
    private static boolean clash(Duty.Slot a, Duty.Slot b) {
        return a.planned() || b.planned() ? a.overlaps(b) : Duty.overlapsTooLong(a, b);
    }

    // ----- answering -----

    /** The person's own answer; for somebody without a sign-in the manager or HR writes it down. */
    public void answer(UUID id, boolean accept, ExtraShift.Benefit benefit, String note) {
        saving(() -> {
            var row = locked(id);
            var self = people.isMe(row.getEmployeeId());
            if (!self) {
                requireMayAsk(row.getEmployeeId());
                if (people.userIdOf(row.getEmployeeId()).isPresent()) {
                    throw new AttendanceException("extra.answers-themself");
                }
            }
            if (row.isRemoved() || row.getAnswer() != ExtraShift.Answer.WAITING) {
                throw new AttendanceException("extra.answered");
            }
            if (!now(row).isBefore(endsAt(row))) {
                throw new AttendanceException("extra.too-late");
            }
            var why = accept && (note == null || note.isBlank()) ? null : reason(note, "extra.decline-reason");
            if (accept) {
                accept(row, benefit);
            }
            var by = TenantContext.current().userId();
            row.answered(accept ? ExtraShift.Answer.ACCEPTED : ExtraShift.Answer.DECLINED, by, clock.instant(), why);
            row.touch(by, clock.instant());
            extras.saveAndFlush(row);
            remember(row, accept ? ExtraWorkEvent.Action.ACCEPTED : ExtraWorkEvent.Action.DECLINED, times(row), why);
            if (accept) {
                calculateAgain(row.getEmployeeId(), row.getWorkDate());
            }
            if (!by.equals(row.getAskedBy())) {
                tellAsker(row, "attendance.extra-answered", Map.of("answer", accept ? "accepted" : "declined", "reason", why == null ? "" : why));
            }
            return null;
        });
    }

    /** The day may have changed since it was asked: another shift, no longer a day off, a locked month. */
    private void accept(ExtraShift row, ExtraShift.Benefit benefit) {
        locks.requireOpenAndStarted(row.getEmployeeId(), row.getWorkDate());
        if (calendar.with(calendar.day(row.getEmployeeId(), row.getWorkDate()), row, row.getId()).isEmpty()) {
            throw new AttendanceException("extra.day-changed");
        }
        if (row.getBenefit() == ExtraShift.Benefit.EMPLOYEE_CHOOSES) {
            if (benefit != ExtraShift.Benefit.COMP_OFF && benefit != ExtraShift.Benefit.EXTRA_PAY) {
                throw new AttendanceException("extra.choose");
            }
            row.setBenefit(benefit);
        }
    }

    /** Closes the requests whose planned time ended without an answer, and tells who asked. Returns how many. */
    public int closeUnanswered() {
        // The furthest-ahead clock on earth; each one is then checked on its own branch's clock.
        var latest = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.ofHours(14));
        var ids = transaction.execute(tx -> extras.unanswered(latest).stream().map(ExtraShift::getId).toList());
        var closed = 0;
        for (var id : ids) {
            try {
                closed += transaction.execute(tx -> {
                    var row = locked(id);
                    if (row.isRemoved() || row.getAnswer() != ExtraShift.Answer.WAITING || now(row).isBefore(endsAt(row))) {
                        return 0;
                    }
                    row.answered(ExtraShift.Answer.NO_ANSWER, null, null, null);
                    row.touch(null, clock.instant());
                    extras.saveAndFlush(row);
                    remember(row, ExtraWorkEvent.Action.NO_ANSWER, times(row), null);
                    tellAsker(row, "attendance.extra-no-answer", Map.of());
                    return 1;
                });
            } catch (RuntimeException e) {
                LOG.error("Closing the unanswered extra work {} failed", id, e);
            }
        }
        return closed;
    }

    /** A whole day of leave was approved: extra work on it that has not begun is cancelled, and both sides are told. */
    @EventListener
    void leaveChanged(DailyAttendance.LeaveOnPlannedWork change) {
        var standing = extras.standing(change.employeeId(), change.from(), change.to());
        if (standing.isEmpty()) {
            return;
        }
        var away = leave.stream().findFirst().map(l -> l.approved(change.employeeId(), change.from(), change.to())).orElse(Map.of());
        for (var row : standing) {
            var day = away.get(row.getWorkDate());
            if (day != null && day.wholeDay() && now(row).isBefore(startsAt(row))) {
                cancel(row, null, "Leave on this day");
                tellAsker(row, "attendance.extra-cancelled", Map.of("reason", "The person has leave on this day."));
            }
        }
    }

    // ----- confirming, for people without a sign-in -----

    /** HR confirms the hours of someone with no sign-in; everyone else's go to their manager as a request. */
    public void decide(UUID id, boolean approve, String reason) {
        TenantContext.require(Permission.ATTENDANCE_MANAGE);
        var why = approve && (reason == null || reason.isBlank()) ? null : reason(reason, "extra.reason");
        saving(() -> {
            var row = locked(id);
            people.requireReachForChange(Permission.ATTENDANCE_MANAGE, row.getEmployeeId());
            locks.requireOpen(row.getEmployeeId(), row.getWorkDate());
            if (!ExtraWorkViews.forHr(row)) {
                throw new AttendanceException("extra.not-for-hr");
            }
            daily.decided(row, approve ? AttendanceDay.OvertimeStatus.APPROVED : AttendanceDay.OvertimeStatus.REJECTED,
                    TenantContext.current().userId(), why);
            audit.record("UPDATE", "Extra work", row.getId(), (approve ? "Approved " : "Rejected ")
                    + DailyAttendance.hours(row.getCountedMinutes()) + " extra work on " + row.getWorkDate() + (why == null ? "" : ": " + why));
            return null;
        });
    }

    // ----- shared -----

    private <T> T saving(Supplier<T> work) {
        try {
            return transaction.execute(tx -> work.get());
        } catch (OptimisticLockingFailureException e) {
            throw new AttendanceException("record.changed");
        } catch (DataIntegrityViolationException e) {
            throw new AttendanceException("extra.twice");
        }
    }

    /** The request, after waiting for whatever else is being changed for this person. */
    private ExtraShift locked(UUID id) {
        var owner = jdbc.queryForList("select employee_id from extra_shifts where id = ?", UUID.class, id);
        if (owner.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        PunchDating.oneAtATime(jdbc, owner.getFirst());
        return extras.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String reason(String text, String code) {
        var why = text == null ? "" : text.strip();
        if (why.length() < 3 || why.length() > 500) {
            throw new AttendanceException(code);
        }
        return why;
    }

    private void remember(ExtraShift row, ExtraWorkEvent.Action action, String details, String note) {
        var line = new ExtraWorkEvent(row.getId(), action, details, note);
        line.touch(row.isRemoved() || action != ExtraWorkEvent.Action.NO_ANSWER ? TenantContext.current().userId() : null, clock.instant());
        history.saveAndFlush(line);
    }

    /** The day itself, and the punches just before and after it that may now be for other work. */
    private void calculateAgain(UUID employeeId, LocalDate date) {
        daily.shiftsChangedOn(employeeId, date);
    }

    private LocalDateTime startsAt(ExtraShift row) {
        return ExtraWorkViews.startsAt(row, shiftOf(row));
    }

    private LocalDateTime endsAt(ExtraShift row) {
        return ExtraWorkViews.endsAt(row, shiftOf(row));
    }

    private Shift shiftOf(ExtraShift row) {
        return row.getStartsAt() != null || row.getShiftId() == null ? null : shifts.findById(row.getShiftId()).orElse(null);
    }

    private LocalDateTime now(ExtraShift row) {
        return LocalDateTime.ofInstant(clock.instant(), views.zone(row));
    }

    private LocalDateTime now(UUID branch) {
        return LocalDateTime.ofInstant(clock.instant(), organization.timeZoneOf(branch).map(ZoneId::of).orElse(ZoneOffset.UTC));
    }

    private void requireMayAsk(UUID employeeId) {
        if (employeeId == null) {
            throw new AttendanceException("extra.person");
        }
        if (TenantContext.current().tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        if (people.isMe(employeeId)) {
            throw new AttendanceException("extra.own");
        }
        if (people.myDirectReports().contains(employeeId)) {
            return;
        }
        TenantContext.require(Permission.ATTENDANCE_ASSIGN);
        people.requireReachForChange(Permission.ATTENDANCE_ASSIGN, employeeId);
    }

    // ----- messages -----

    private String times(ExtraShift row) {
        return DailyAttendance.DATE.format(row.getWorkDate()) + ", " + DailyAttendance.planned(startsAt(row), endsAt(row));
    }

    static String what(ExtraShift.Kind kind) {
        return switch (kind) {
            case OVERTIME -> "overtime";
            case EXTRA_SHIFT -> "an extra shift";
            case DAY_OFF -> "work on a day off";
        };
    }

    private void tellEmployee(ExtraShift row, String type, String reason) {
        people.userIdOf(row.getEmployeeId()).ifPresent(user -> notifications.send(new Notice(user, type, Map.of(
                "work", what(row.getKind()), "time", times(row), "reason", reason,
                "asker", row.getAskedBy() == null ? "" : nameOf(row.getAskedBy()),
                "answer", row.getAnswer() == ExtraShift.Answer.WAITING ? "Please accept or decline." : "You do not need to answer."),
                "/me/extra-work?open=" + row.getId())));
    }

    private void tellAsker(ExtraShift row, String type, Map<String, String> more) {
        if (row.getAskedBy() == null) {
            return;
        }
        var label = people.labels(List.of(row.getEmployeeId())).get(row.getEmployeeId());
        var params = new java.util.HashMap<>(Map.of("name", label == null ? "" : label.name(), "work", what(row.getKind()),
                "time", times(row), "reason", "", "asker", "", "answer", ""));
        params.putAll(more);
        notifications.send(new Notice(row.getAskedBy(), type, params, "/people/extra-work?open=" + row.getId()));
    }

    private String nameOf(UUID user) {
        var found = users.byId(List.of(user)).get(user);
        return found == null || found.fullName() == null ? "" : found.fullName();
    }
}

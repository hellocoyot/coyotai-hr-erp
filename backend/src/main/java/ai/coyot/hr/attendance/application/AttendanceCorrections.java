package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceCorrection;
import ai.coyot.hr.attendance.domain.AttendanceCorrection.Effect;
import ai.coyot.hr.attendance.domain.AttendanceCorrection.Type;
import ai.coyot.hr.attendance.domain.AttendanceCorrectionLine;
import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.Punch;
import ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionLineRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceCorrectionRepository;
import ai.coyot.hr.attendance.infrastructure.AttendanceDayRepository;
import ai.coyot.hr.attendance.infrastructure.PunchRepository;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.workflow.ApprovalChoices;
import ai.coyot.hr.workflow.ApprovalFinished;
import ai.coyot.hr.workflow.ApprovalType;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.StepDef;
import ai.coyot.hr.workflow.StepKind;
import ai.coyot.hr.workflow.WorkflowException;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Corrections and regularizations a person asks for on their own days. They go through the approval engine; an
 * approved correction changes punches, an approved regularization changes only the day's result.
 */
@Service
public class AttendanceCorrections {

    static final String TYPE = "attendance.correction";
    /** What the approver of an excuse picks from (owner's decision, 2026-12-25). */
    static final String MARK_ONLY = "MARK_ONLY";
    static final String WITH_CREDIT = "WITH_CREDIT";
    static final int REASON_MIN = 10;
    static final int REASON_MAX = 500;
    private static final int MOST_LINES = 10;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    /** A punch to add. The date is worked out from the day's shift: a punch-out after midnight is on the next date. */
    public record NewPunch(Punch.Kind kind, LocalTime time) {
    }

    public record Ask(LocalDate date, Type type, Effect effect, String reason, List<NewPunch> add, List<UUID> remove) {
    }

    @Schema(name = "CorrectionPunch")
    public record PunchLine(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Punch.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String time,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean nextDay,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean dayBefore) {
    }

    @Schema(name = "CorrectionRequest")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Type type,
            Effect effect,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason,
            /** PENDING, SENT_BACK, APPROVED, REJECTED or WITHDRAWN. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String status,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<NewPunch> add,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UUID> remove) {
    }

    /** What the form needs for one day. */
    @Schema(name = "CorrectionDay")
    public record Day(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PunchLine> punches,
            /** Why nothing can be asked for this day, when so. */
            String blocked,
            /** With "attendance.not-started": the day attendance starts. */
            LocalDate startsOn,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canRegularize,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean hasMarks,
            /** Only when the day's shift runs past midnight: a punch-in up to this time (HH:mm) is on the next date. */
            String nextMorningUntil,
            /** A punch-out up to this time (HH:mm) is on the next date. Empty when the shift starts at midnight. */
            String outNextMorningUntil,
            /** Only when the shift starts just after midnight: a punch-in from this time (HH:mm) is on the date before. */
            String inEveningBeforeFrom,
            String status,
            View open) {
    }

    private final AttendanceCorrectionRepository requests;
    private final AttendanceCorrectionLineRepository lines;
    private final AttendanceDayRepository days;
    private final PunchRepository punches;
    private final PunchDating dating;
    private final DailyAttendance daily;
    private final WorkCalendar calendar;
    private final AttendanceLocks locks;
    private final AttendanceStarts starts;
    private final AttendanceRules rules;
    private final CorrectionPayload payload;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final Approvals approvals;
    private final TransactionTemplate transaction;
    private final Clock clock;

    AttendanceCorrections(AttendanceCorrectionRepository requests, AttendanceCorrectionLineRepository lines,
            AttendanceDayRepository days, PunchRepository punches, PunchDating dating, DailyAttendance daily,
            WorkCalendar calendar, AttendanceLocks locks, AttendanceStarts starts, AttendanceRules rules, CorrectionPayload payload,
            PeopleLookup people, OrganizationLookup organization, Approvals approvals, TransactionTemplate transaction,
            Clock clock) {
        this.requests = requests;
        this.lines = lines;
        this.days = days;
        this.punches = punches;
        this.dating = dating;
        this.daily = daily;
        this.calendar = calendar;
        this.locks = locks;
        this.starts = starts;
        this.rules = rules;
        this.payload = payload;
        this.people = people;
        this.organization = organization;
        this.approvals = approvals;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- Me -----

    public List<View> mine(LocalDate from, LocalDate to) {
        var me = me();
        if (from == null || to == null || to.isBefore(from) || from.plusDays(61).isBefore(to)) {
            throw new AttendanceException("attendance.range");
        }
        return transaction.execute(tx -> views(
                requests.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscCreatedAtAsc(me, from, to)));
    }

    public Day day(LocalDate date) {
        var me = me();
        if (date == null) {
            throw new AttendanceException("attendance.range");
        }
        return transaction.execute(tx -> {
            var startsOn = starts.after(me, date).orElse(null);
            var blocked = startsOn != null ? AttendanceStarts.NOT_STARTED : blocked(me, date);
            var row = days.findByEmployeeIdAndWorkDate(me, date).orElse(null);
            var list = punches.findByEmployeeIdAndBusinessDateBetweenOrderByPunchedAtAscIdAsc(me, date, date).stream()
                    .filter(p -> !p.isCancelled()).map(p -> {
                        var local = p.getPunchedAt().atZone(zone(p.getLocationId()));
                        return new PunchLine(p.getId(), p.getKind(), CLOCK.format(local),
                                local.toLocalDate().isAfter(date), local.toLocalDate().isBefore(date));
                    }).toList();
            var open = views(requests.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscCreatedAtAsc(me, date, date)
                    .stream().filter(c -> c.getStatus() == AttendanceCorrection.Status.OPEN).toList())
                    .stream().findFirst().orElse(null);
            var times = times(me, date);
            return new Day(date, list, blocked, startsOn, blocked == null && canRegularize(me, date),
                    row != null && (row.getLateMinutes() > 0 || row.getEarlyMinutes() > 0),
                    text(times.inUntil()), text(times.outUntil()), text(times.inFrom()),
                    row == null ? null : row.getStatus().name(), open);
        });
    }

    public UUID ask(Ask ask) {
        var me = me();
        var reason = reason(ask);
        return transaction.execute(tx -> {
            var date = ask.date();
            require(blocked(me, date));
            starts.requireStarted(me, date);
            if (!requests.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscCreatedAtAsc(me, date, date).stream()
                    .filter(c -> c.getStatus() == AttendanceCorrection.Status.OPEN).toList().isEmpty()) {
                throw new AttendanceException("correction.open");
            }
            var limit = rules.current().getCorrectionMonthlyLimit();
            var month = YearMonth.from(date);
            if (limit > 0 && requests.countByEmployeeIdAndWorkDateBetweenAndStatusNot(me, month.atDay(1),
                    month.atEndOfMonth(), AttendanceCorrection.Status.WITHDRAWN) >= limit) {
                throw new AttendanceException("correction.limit");
            }
            daily.recalculate(me, date, date); // so the approver sees the day as it is
            var request = new AttendanceCorrection(me, date);
            var saved = fill(request, ask, reason, me);
            saved.setApprovalRequestId(approvals.submit(new Approvals.Submission(TYPE, title(date), null,
                    saved.getId().toString(), payload.of(saved))));
            requests.saveAndFlush(saved);
            return saved.getId();
        });
    }

    /** Changes a request that was sent back and sends it again. */
    public void change(UUID id, Ask ask) {
        var me = me();
        var reason = reason(ask);
        transaction.executeWithoutResult(tx -> {
            var request = own(id, me);
            if (request.getStatus() != AttendanceCorrection.Status.OPEN || !"SENT_BACK".equals(statusOf(request))
                    || !request.getWorkDate().equals(ask.date())) {
                throw new AttendanceException("correction.not-sent-back");
            }
            require(blocked(me, request.getWorkDate()));
            starts.requireStarted(me, request.getWorkDate());
            lines.deleteAll(lines.findByCorrectionIdOrderByLocalAtAsc(id));
            lines.flush();
            var saved = fill(request, ask, reason, me);
            approvals.resubmit(saved.getApprovalRequestId(), title(saved.getWorkDate()), null, payload.of(saved));
        });
    }

    public void withdraw(UUID id) {
        var me = me();
        transaction.executeWithoutResult(tx -> {
            var request = own(id, me);
            if (request.getStatus() != AttendanceCorrection.Status.OPEN) {
                throw new AttendanceException("correction.closed");
            }
            approvals.cancel(request.getApprovalRequestId());
        });
    }

    // ----- the decision -----

    @EventListener
    void decided(ApprovalFinished event) {
        if (!TYPE.equals(event.type())) {
            return;
        }
        var request = requests.findByApprovalRequestId(event.requestId()).orElse(null);
        if (request == null || request.getStatus() != AttendanceCorrection.Status.OPEN) {
            return;
        }
        var now = clock.instant();
        request.finish(switch (event.outcome()) {
            case APPROVED -> AttendanceCorrection.Status.APPROVED;
            case REJECTED -> AttendanceCorrection.Status.REJECTED;
            case CANCELLED -> AttendanceCorrection.Status.WITHDRAWN;
        }, event.decidedBy(), now);
        request.setCreditMissedTime(event.outcome() == ApprovalFinished.Outcome.APPROVED && WITH_CREDIT.equals(event.choice()));
        request.touch(event.decidedBy(), now);
        requests.saveAndFlush(request);
        if (event.outcome() != ApprovalFinished.Outcome.APPROVED) {
            return;
        }
        var employee = request.getEmployeeId();
        var date = request.getWorkDate();
        if (locks.isLockedFor(employee, date)) {
            throw new WorkflowException("month.locked");
        }
        if (request.getType() == Type.CORRECTION) {
            apply(request, event.decidedBy());
        }
        daily.punchesChanged(employee, date);
    }

    private void apply(AttendanceCorrection request, UUID by) {
        var now = clock.instant();
        var employee = request.getEmployeeId();
        var date = request.getWorkDate();
        var branch = people.branchByDay(employee, date, date).get(date);
        for (var line : lines.findByCorrectionIdOrderByLocalAtAsc(request.getId())) {
            if (line.getAction() == AttendanceCorrectionLine.Action.REMOVE) {
                var punch = punches.findById(line.getPunchId()).orElse(null);
                if (punch != null && !punch.isCancelled()) {
                    punch.cancel(by, now, request.getReason());
                    punch.touch(by, now);
                    punches.flush();
                }
            } else {
                if (branch == null) {
                    throw new WorkflowException("punch.no-branch");
                }
                var punch = new Punch(employee, branch, line.getKind(), line.getLocalAt().atZone(zone(branch)).toInstant(),
                        date, Punch.Source.REQUEST);
                punch.setReason(request.getReason());
                punch.touch(by, now);
                punches.saveAndFlush(punch);
            }
        }
    }

    // ----- the rules -----

    private String blocked(UUID me, LocalDate date) {
        var branch = people.branchByDay(me, date, date).get(date);
        if (branch == null || !people.employedDays(me, date, date).contains(date)) {
            return "correction.not-employed";
        }
        if (date.isAfter(LocalDate.ofInstant(clock.instant(), zone(branch)))) {
            return "correction.future";
        }
        return locks.isLockedFor(me, date) ? "month.locked" : null;
    }

    /** Which typed times of a day are on another date: see {@link Day}. */
    private record Times(LocalTime inUntil, LocalTime outUntil, LocalTime inFrom) {

        LocalDateTime at(LocalDate date, NewPunch punch) {
            var in = punch.kind() == Punch.Kind.IN;
            var until = in ? inUntil : outUntil;
            if (until != null && !punch.time().isAfter(until)) {
                return date.plusDays(1).atTime(punch.time());
            }
            return (in && inFrom != null && !punch.time().isBefore(inFrom) ? date.minusDays(1) : date).atTime(punch.time());
        }
    }

    private Times times(UUID me, LocalDate date) {
        var both = calendar.days(me, date, date.plusDays(1));
        return new Times(PunchDays.nextMorningUntil(true, both.get(0), both.get(1)),
                PunchDays.nextMorningUntil(false, both.get(0), both.get(1)), PunchDays.eveningBeforeFrom(both.get(0)));
    }

    private static String text(LocalTime time) {
        return time == null ? null : CLOCK.format(time);
    }

    /** Only once the day is over, and only on a working day. */
    private boolean canRegularize(UUID me, LocalDate date) {
        var day = calendar.day(me, date);
        return day.locationId() != null && day.kind() == WorkCalendar.Kind.WORKING
                && DailyAttendance.closed(day, zone(day.locationId()), clock.instant());
    }

    private static String reason(Ask ask) {
        var reason = ask.reason() == null ? "" : ask.reason().strip();
        if (ask.date() == null || ask.type() == null) {
            throw new AttendanceException("correction.fields");
        }
        if (reason.length() < REASON_MIN || reason.length() > REASON_MAX) {
            throw new AttendanceException("correction.reason");
        }
        return reason;
    }

    private AttendanceCorrection fill(AttendanceCorrection request, Ask ask, String reason, UUID me) {
        var now = clock.instant();
        var by = ai.coyot.hr.tenancy.application.TenantContext.current().userId();
        var date = request.getWorkDate();
        var add = ask.add() == null ? List.<NewPunch>of() : ask.add();
        var remove = ask.remove() == null ? List.<UUID>of() : ask.remove().stream().distinct().toList();
        var lineRows = new ArrayList<AttendanceCorrectionLine>();
        if (ask.type() == Type.REGULARIZATION) {
            if (ask.effect() == null || !add.isEmpty() || !remove.isEmpty()) {
                throw new AttendanceException("correction.fields");
            }
            if (!canRegularize(me, date)) {
                throw new AttendanceException("correction.regularize-day");
            }
            daily.recalculate(me, date, date);
            checkEffect(ask.effect(), days.findByEmployeeIdAndWorkDate(me, date).orElse(null));
        } else if (add.isEmpty() && remove.isEmpty() || add.size() + remove.size() > MOST_LINES) {
            throw new AttendanceException("correction.nothing");
        }
        request.ask(ask.type(), ask.type() == Type.REGULARIZATION ? ask.effect() : null, reason);
        request.touch(by, now);
        var saved = requests.saveAndFlush(request);
        var branch = people.branchByDay(me, date, date).get(date);
        if (add.stream().anyMatch(p -> p.kind() == null || p.time() == null)) {
            throw new AttendanceException("correction.fields");
        }
        var times = times(me, date);
        var stamps = add.stream().map(p -> new PunchDays.Stamp(p.kind() == Punch.Kind.IN, times.at(date, p), date)).toList();
        for (var i = 0; i < add.size(); i++) {
            var p = add.get(i);
            var local = stamps.get(i).at();
            var others = new ArrayList<>(stamps);
            others.remove(i);
            if (local.atZone(zone(branch)).toInstant().isAfter(now)) {
                throw new AttendanceException("punch.future");
            }
            if (!dating.dayOf(me, p.kind(), local, others, remove).equals(date)) {
                // On a day off a time after midnight needs a punch-in that shows the person worked.
                var dayOff = calendar.day(me, date).kind() != WorkCalendar.Kind.WORKING;
                throw new AttendanceException(dayOff && local.toLocalDate().isAfter(date) ? "correction.off-night-in" : "correction.other-day");
            }
            lineRows.add(new AttendanceCorrectionLine(saved.getId(), AttendanceCorrectionLine.Action.ADD, p.kind(), local, null));
        }
        for (var id : remove) {
            var punch = punches.findById(id)
                    .filter(p -> p.getEmployeeId().equals(me) && p.getBusinessDate().equals(date) && !p.isCancelled())
                    .orElseThrow(() -> new AttendanceException("correction.punch"));
            lineRows.add(new AttendanceCorrectionLine(saved.getId(), AttendanceCorrectionLine.Action.REMOVE,
                    punch.getKind(), punch.getPunchedAt().atZone(zone(punch.getLocationId())).toLocalDateTime(), id));
        }
        lineRows.forEach(l -> l.touch(by, now));
        lines.saveAllAndFlush(lineRows);
        return saved;
    }

    private static void checkEffect(Effect effect, AttendanceDay row) {
        if (row == null || !CorrectionPayload.regularizable(row.getStatus())) {
            throw new AttendanceException("correction.regularize-day");
        }
        var useful = switch (effect) {
            case REMOVE_MARKS -> row.getLateMinutes() > 0 || row.getEarlyMinutes() > 0;
            case PRESENT -> row.getStatus() != AttendanceDay.Status.PRESENT;
            case HALF_DAY -> row.getStatus() == AttendanceDay.Status.ABSENT
                    || row.getStatus() == AttendanceDay.Status.MISSING_PUNCH;
        };
        if (!useful) {
            throw new AttendanceException("correction.no-change");
        }
    }

    private List<View> views(List<AttendanceCorrection> found) {
        var live = approvals.statuses(found.stream().map(AttendanceCorrection::getApprovalRequestId).toList());
        return found.stream().map(c -> {
            var own = lines.findByCorrectionIdOrderByLocalAtAsc(c.getId());
            return new View(c.getId(), c.getWorkDate(), c.getType(), c.getEffect(), c.getReason(),
                    c.getStatus() == AttendanceCorrection.Status.OPEN
                            ? live.getOrDefault(c.getApprovalRequestId(), "PENDING") : c.getStatus().name(),
                    own.stream().filter(l -> l.getAction() == AttendanceCorrectionLine.Action.ADD)
                            .map(l -> new NewPunch(l.getKind(), l.getLocalAt().toLocalTime())).toList(),
                    own.stream().filter(l -> l.getAction() == AttendanceCorrectionLine.Action.REMOVE)
                            .map(AttendanceCorrectionLine::getPunchId).toList());
        }).toList();
    }

    private String statusOf(AttendanceCorrection request) {
        return approvals.statuses(List.of(request.getApprovalRequestId())).get(request.getApprovalRequestId());
    }

    private AttendanceCorrection own(UUID id, UUID me) {
        return requests.findById(id).filter(c -> c.getEmployeeId().equals(me))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private UUID me() {
        return people.myEmployeeId().orElseThrow(() -> new AttendanceException("attendance.no-record"));
    }

    private ZoneId zone(UUID locationId) {
        return locationId == null ? ZoneOffset.UTC
                : organization.timeZoneOf(locationId).map(ZoneId::of).orElse(ZoneOffset.UTC);
    }

    private static void require(String blocked) {
        if (blocked != null) {
            throw new AttendanceException(blocked);
        }
    }

    private static String title(LocalDate date) {
        return "Attendance request for " + CorrectionPayload.DATE.format(date);
    }

    /** The kind of request, so the company can set who approves it (default: the reporting manager). */
    @Configuration
    static class Types {

        /** Excusing a late or left-early mark: only the mark, or the missed time as well. */
        @Bean
        ApprovalChoices attendanceExcuse(AttendanceCorrectionRepository requests) {
            return new ApprovalChoices() {
                @Override
                public String type() {
                    return TYPE;
                }

                @Override
                public List<String> choices(String subjectRef) {
                    return requests.findById(UUID.fromString(subjectRef)).filter(c -> c.getEffect() == Effect.REMOVE_MARKS)
                            .map(c -> List.of(MARK_ONLY, WITH_CREDIT)).orElse(List.of());
                }
            };
        }

        @Bean
        ApprovalType attendanceCorrection() {
            return new ApprovalType(TYPE, "Attendance correction", false, List.of(),
                    List.of(StepDef.of(StepKind.REPORTING_MANAGER)));
        }
    }
}

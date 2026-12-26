package ai.coyot.hr.leave.application;

import ai.coyot.hr.attendance.application.AttendanceLocks;
import ai.coyot.hr.attendance.application.DailyAttendance;
import ai.coyot.hr.attendance.application.WorkCalendar;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveCancellation;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeaveDays;
import ai.coyot.hr.leave.domain.LeaveDays.Move;
import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveCancellationRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.ApprovalFinished;
import ai.coyot.hr.workflow.Approvals;
import ai.coyot.hr.workflow.WorkflowException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Asking for leave, the decision, and cancelling. The rules are those of the policy on the first day of the leave; what
 * each date takes is counted when the leave is asked for, and again when a holiday, a weekly off or the job changes. See
 * docs/specs/2.6-leave-in-daily-use.md.
 */
@Service
class LeaveRequests {

    static final int MOST_DAYS = 366;
    static final int REASON_MIN = 3;
    static final int REASON_MAX = 500;
    /** How far to look for leave of the same kind right before or after. */
    private static final int LOOK_AROUND = 60;

    record Ask(UUID leaveTypeId, LocalDate from, LocalDate to, LeavePart fromPart, LeavePart toPart, String reason) {
    }

    /** One date a request would take, or a day off between it and a neighbouring leave of the same kind. */
    record Row(LocalDate date, LeavePart part, BigDecimal days, boolean gap) {
    }

    /** What the leave does to the balance of one leave year. */
    record YearPart(LeaveCredits.Period year, BigDecimal days, BigDecimal before, BigDecimal after) {
    }

    /**
     * What a request comes to. {@code problem}: why it cannot be sent, with a number, date or name to show in the text.
     * {@code years} is empty for leave without a balance. {@code broken}: only when HR enters the leave, the limits of the
     * policy it goes past, which HR may do on purpose.
     */
    record Plan(LeaveType type, List<Row> rows, BigDecimal days, boolean offsCount, boolean documentNeeded,
            List<YearPart> years, LeaveException problem, List<LeaveException> broken) {
    }

    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveCancellationRepository cancellations;
    private final LeaveTypeRepository types;
    private final LeaveBalances balances;
    private final CompOffs compOffs;
    private final LeavePeople leavePeople;
    private final PersonTurn turn;
    private final PeopleLookup people;
    private final WorkCalendar calendar;
    private final AttendanceLocks locks;
    private final DailyAttendance attendance;
    private final Approvals approvals;
    private final Notifications notifications;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveRequests(LeaveRequestRepository requests, LeaveRequestDayRepository days, LeaveCancellationRepository cancellations,
            LeaveTypeRepository types, LeaveBalances balances, CompOffs compOffs, LeavePeople leavePeople, PersonTurn turn,
            PeopleLookup people, WorkCalendar calendar, AttendanceLocks locks, DailyAttendance attendance, Approvals approvals,
            Notifications notifications, TransactionTemplate transaction, Clock clock) {
        this.requests = requests;
        this.days = days;
        this.cancellations = cancellations;
        this.types = types;
        this.balances = balances;
        this.compOffs = compOffs;
        this.leavePeople = leavePeople;
        this.turn = turn;
        this.people = people;
        this.calendar = calendar;
        this.locks = locks;
        this.attendance = attendance;
        this.approvals = approvals;
        this.notifications = notifications;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- what the person does -----

    /** The days of an approved leave that lie in these dates; refused when there are none, or they cannot be cancelled now. */
    private List<LeaveRequestDay> cancellable(LeaveRequest request, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new LeaveException("leave.dates");
        }
        var chosen = liveDays(request.getId()).stream().filter(d -> within(d, from, to)).toList();
        if (chosen.stream().noneMatch(d -> d.getDays().signum() > 0)) {
            throw new LeaveException("leave.cancel-days");
        }
        requireOpen(request.getEmployeeId(), chosen, () -> new LeaveException("month.locked"));
        return chosen;
    }

    /** What the request would come to; nothing is saved. {@code changing}: a request that was sent back, or null. */
    Plan preview(UUID me, Ask ask, UUID changing) {
        return transaction.execute(tx -> {
            var person = person(me);
            balances.credit(person);
            return plan(person, ask, changing, false);
        });
    }

    UUID ask(UUID me, Ask ask) {
        var reason = reason(ask.reason());
        return transaction.execute(tx -> {
            turn.take(me);
            var person = person(me);
            balances.credit(person);
            var plan = accepted(plan(person, ask, null, false));
            var request = fill(new LeaveRequest(me), ask, reason, plan);
            request.setApprovalRequestId(approvals.submit(new Approvals.Submission(LeaveTexts.REQUEST,
                    LeaveTexts.title(plan.type(), request), reason, request.getId().toString(),
                    LeaveTexts.facts(plan.type(), request, plan.days()))));
            requests.saveAndFlush(request);
            balances.close(person); // late leave in a year that is over holds its days there
            return request.getId();
        });
    }

    /** Changes a request that was sent back, and sends it again. */
    void change(UUID me, UUID id, Ask ask) {
        var reason = reason(ask.reason());
        transaction.executeWithoutResult(tx -> {
            turn.take(me);
            var request = own(me, id);
            if (request.getStatus() != LeaveRequest.Status.OPEN || !"SENT_BACK".equals(statusOf(request.getApprovalRequestId()))) {
                throw new LeaveException("leave.not-sent-back");
            }
            var person = person(me);
            balances.credit(person);
            var plan = accepted(plan(person, ask, id, false));
            days.deleteAll(days.findByRequestIdOrderByLeaveDateAsc(id));
            days.flush();
            fill(request, ask, reason, plan);
            requests.saveAndFlush(request);
            tidyGaps(person, null);
            balances.close(person);
            approvals.resubmit(request.getApprovalRequestId(), LeaveTexts.title(plan.type(), request), reason,
                    LeaveTexts.facts(plan.type(), request, plan.days()));
        });
    }

    /** Takes back a request that is not decided yet. */
    void withdraw(UUID me, UUID id) {
        transaction.executeWithoutResult(tx -> {
            var request = own(me, id);
            if (request.getStatus() != LeaveRequest.Status.OPEN) {
                throw new LeaveException("leave.decided");
            }
            approvals.cancel(request.getApprovalRequestId());
        });
    }

    /**
     * Cancels days of an approved leave. Before its first day this is done at once and the approvers are told; from the
     * first day on the reporting manager decides. Returns whether it was done at once.
     */
    boolean cancel(UUID me, UUID id, LocalDate from, LocalDate to, String why) {
        var reason = reason(why);
        return Boolean.TRUE.equals(transaction.execute(tx -> {
            turn.take(me);
            var request = own(me, id);
            if (request.getStatus() != LeaveRequest.Status.APPROVED) {
                throw new LeaveException("leave.not-approved");
            }
            var live = liveDays(id);
            var chosen = cancellable(request, from, to);
            if (openWish(id).isPresent()) {
                throw new LeaveException("leave.cancel-open");
            }
            var type = type(request);
            if (live.getFirst().getLeaveDate().isAfter(person(me).today())) {
                drop(request, chosen, me());
                tellApprovers(request, type, from, to, reason);
                return true;
            }
            var wish = new LeaveCancellation(id, me, from, to, reason);
            wish.touch(me(), clock.instant());
            var saved = cancellations.saveAndFlush(wish);
            saved.setApprovalRequestId(approvals.submit(new Approvals.Submission(LeaveTexts.CANCELLATION,
                    LeaveTexts.cancelTitle(type, from, to), reason, saved.getId().toString(),
                    LeaveTexts.cancelFacts(type, request, from, to, total(chosen)))));
            cancellations.saveAndFlush(saved);
            return false;
        }));
    }

    // ----- what HR does for someone (the caller has checked that they may) -----

    Plan previewByHr(UUID employeeId, Ask ask) {
        return transaction.execute(tx -> {
            var person = person(employeeId);
            balances.credit(person);
            return plan(person, ask, null, true);
        });
    }

    /** Leave that HR enters is approved at once. {@code breakLimits}: HR knows that it goes past limits of the policy. */
    UUID enter(UUID employeeId, Ask ask, boolean breakLimits) {
        var reason = reason(ask.reason());
        return transaction.execute(tx -> {
            turn.take(employeeId);
            var person = person(employeeId);
            balances.credit(person);
            var plan = accepted(plan(person, ask, null, true));
            if (!plan.broken().isEmpty() && !breakLimits) {
                throw plan.broken().getFirst();
            }
            var request = fill(new LeaveRequest(employeeId), ask, reason, plan);
            request.enteredByHr(plan.broken().stream().map(LeaveException::code).toList());
            request.finish(LeaveRequest.Status.APPROVED, me(), clock.instant());
            requests.saveAndFlush(request);
            var own = liveDays(request.getId());
            balances.settle(person, plan.type(), request, own, me());
            attendanceAgain(employeeId, own);
            tellPersonAndManager(LeaveTexts.ENTERED_NOTICE, employeeId, plan.type(), LeaveTexts.dates(request), reason);
            return request.getId();
        });
    }

    /**
     * HR cancels days of approved leave at once, whoever asked for it. What the person themself asked to cancel no longer
     * waits for an answer when none of those days are left.
     */
    void cancelByHr(UUID id, LocalDate from, LocalDate to, String why) {
        var reason = reason(why);
        transaction.executeWithoutResult(tx -> {
            var employeeId = requests.findById(id).orElseThrow().getEmployeeId();
            turn.take(employeeId);
            var request = own(employeeId, id);
            if (request.getStatus() != LeaveRequest.Status.APPROVED) {
                throw new LeaveException("leave.not-approved");
            }
            var chosen = cancellable(request, from, to);
            var done = LeaveCancellation.byHr(id, employeeId, from, to, reason);
            done.touch(me(), clock.instant());
            cancellations.saveAndFlush(done);
            drop(request, chosen, me());
            var left = liveDays(id);
            openWish(id).filter(w -> left.stream().noneMatch(d -> within(d, w.getFromDate(), w.getToDate()) && d.getDays().signum() > 0))
                    .ifPresent(w -> approvals.cancelBySystem(w.getApprovalRequestId()));
            tellPersonAndManager(LeaveTexts.CANCELLED_BY_HR_NOTICE, employeeId, type(request),
                    LeaveTexts.dates(from, LeavePart.FULL, to, LeavePart.FULL), reason);
        });
    }

    private Optional<LeaveCancellation> openWish(UUID requestId) {
        return cancellations.findByRequestIdInOrderByCreatedAtAsc(List.of(requestId)).stream()
                .filter(c -> c.getStatus() == LeaveCancellation.Status.OPEN).findFirst();
    }

    private void tellPersonAndManager(String notice, UUID employeeId, LeaveType type, String dates, String reason) {
        var name = people.labels(List.of(employeeId)).get(employeeId).name();
        var users = new java.util.LinkedHashMap<UUID, String>();
        people.managerOf(employeeId).flatMap(people::userIdOf).ifPresent(u -> users.put(u, "/people/leave"));
        people.userIdOf(employeeId).ifPresent(u -> users.put(u, "/me/leave"));
        users.remove(me());
        users.forEach((user, link) -> notifications.send(new Notice(user, notice,
                Map.of("name", name, "leave", type.getName(), "dates", dates, "reason", reason), link)));
    }

    void withdrawCancellation(UUID me, UUID requestId) {
        transaction.executeWithoutResult(tx -> {
            own(me, requestId);
            var open = openWish(requestId).orElseThrow(() -> new LeaveException("leave.decided"));
            approvals.cancel(open.getApprovalRequestId());
        });
    }

    // ----- the decision -----

    @EventListener
    void decided(ApprovalFinished event) {
        if (LeaveTexts.REQUEST.equals(event.type())) {
            requests.findByApprovalRequestId(event.requestId()).or(() -> requests.findById(UUID.fromString(event.subjectRef())))
                    .filter(r -> r.getStatus() == LeaveRequest.Status.OPEN).ifPresent(r -> decided(r, event));
        } else if (LeaveTexts.CANCELLATION.equals(event.type())) {
            cancellations.findByApprovalRequestId(event.requestId())
                    .or(() -> cancellations.findById(UUID.fromString(event.subjectRef())))
                    .filter(c -> c.getStatus() == LeaveCancellation.Status.OPEN).ifPresent(c -> decided(c, event));
        }
    }

    private void decided(LeaveRequest request, ApprovalFinished event) {
        turn.take(request.getEmployeeId());
        var own = liveDays(request.getId());
        if (event.outcome() == ApprovalFinished.Outcome.APPROVED) {
            requireOpen(request.getEmployeeId(), own, () -> new WorkflowException("month.locked"));
        }
        request.finish(switch (event.outcome()) {
            case APPROVED -> LeaveRequest.Status.APPROVED;
            case REJECTED -> LeaveRequest.Status.REJECTED;
            case CANCELLED -> LeaveRequest.Status.WITHDRAWN;
        }, event.decidedBy(), clock.instant());
        request.touch(event.decidedBy(), clock.instant());
        requests.saveAndFlush(request);
        var person = person(request.getEmployeeId());
        if (request.getStatus() == LeaveRequest.Status.APPROVED) {
            balances.settle(person, type(request), request, own, event.decidedBy());
            attendanceAgain(request.getEmployeeId(), own);
        } else {
            tidyGaps(person, event.decidedBy());
            balances.close(person);
        }
    }

    private void decided(LeaveCancellation wish, ApprovalFinished event) {
        turn.take(wish.getEmployeeId());
        var request = requests.findById(wish.getRequestId()).orElseThrow();
        var chosen = liveDays(request.getId()).stream().filter(d -> within(d, wish.getFromDate(), wish.getToDate())).toList();
        if (event.outcome() == ApprovalFinished.Outcome.APPROVED) {
            requireOpen(wish.getEmployeeId(), chosen, () -> new WorkflowException("month.locked"));
        }
        wish.setStatus(switch (event.outcome()) {
            case APPROVED -> LeaveCancellation.Status.APPROVED;
            case REJECTED -> LeaveCancellation.Status.REJECTED;
            case CANCELLED -> LeaveCancellation.Status.WITHDRAWN;
        });
        wish.touch(event.decidedBy(), clock.instant());
        cancellations.saveAndFlush(wish);
        if (event.outcome() == ApprovalFinished.Outcome.APPROVED && request.getStatus() == LeaveRequest.Status.APPROVED) {
            drop(request, chosen, event.decidedBy());
        }
    }

    /** Gives these days of an approved leave back; with none left, the whole leave is cancelled. */
    private void drop(LeaveRequest request, List<LeaveRequestDay> chosen, UUID by) {
        var now = clock.instant();
        chosen.forEach(d -> {
            d.cancel();
            d.touch(by, now);
        });
        days.saveAllAndFlush(chosen);
        var left = liveDays(request.getId());
        if (left.stream().noneMatch(d -> !d.isGap() && d.getDays().signum() > 0)) {
            request.finish(LeaveRequest.Status.CANCELLED, by, now);
        }
        request.touch(by, now); // the audit log shows the change, also when some days stay
        requests.saveAndFlush(request);
        var person = person(request.getEmployeeId());
        balances.settle(person, type(request), request, left, by);
        attendanceAgain(request.getEmployeeId(), chosen);
        tidyGaps(person, by);
    }

    private void tellApprovers(LeaveRequest request, LeaveType type, LocalDate from, LocalDate to, String reason) {
        var name = people.labels(List.of(request.getEmployeeId())).get(request.getEmployeeId()).name();
        // Nobody approved leave that HR entered: then the reporting manager and who entered it are told.
        var told = new java.util.LinkedHashSet<UUID>();
        if (request.isEnteredByHr()) {
            people.managerOf(request.getEmployeeId()).flatMap(people::userIdOf).ifPresent(told::add);
            told.add(request.getCreatedBy());
        } else {
            told.addAll(approvals.approversOf(request.getApprovalRequestId()));
        }
        for (var user : told) {
            notifications.send(new Notice(user, LeaveTexts.CANCELLED_NOTICE, Map.of("name", name, "leave", type.getName(),
                    "dates", LeaveTexts.dates(from, LeavePart.FULL, to, LeavePart.FULL), "reason", reason), "/approvals"));
        }
    }

    // ----- when the calendar or the job changes -----

    /**
     * Counts the open and approved leave of a person again from a day on: a new holiday gives its day back, and days
     * after the last working day fall away. Days in a locked month keep what they were.
     */
    @Transactional
    void recount(UUID employeeId, LocalDate from) {
        var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(employeeId, from,
                LocalDate.of(2200, 1, 1));
        if (found.isEmpty()) {
            return;
        }
        turn.take(employeeId);
        var person = person(employeeId);
        var byRequest = found.stream().collect(Collectors.groupingBy(LeaveRequestDay::getRequestId));
        for (var request : requests.findAllById(byRequest.keySet())) {
            if (!request.isLive()) {
                continue;
            }
            var rows = byRequest.get(request.getId());
            var first = rows.getFirst().getLeaveDate();
            var last = rows.getLast().getLeaveDate();
            var employed = people.employedDays(employeeId, first, last);
            var work = calendar.days(employeeId, first, last).stream()
                    .collect(Collectors.toMap(WorkCalendar.WorkDay::date, d -> d));
            var changed = new ArrayList<LeaveRequestDay>();
            for (var row : rows) {
                var day = work.get(row.getLeaveDate());
                // A day between two leaves that turns into a working day was never asked for.
                var working = day.kind() == WorkCalendar.Kind.WORKING;
                var now = !employed.contains(row.getLeaveDate()) || row.isGap() && working ? LeaveDays.NONE
                        : LeaveDays.taken(working, day.halfDayOff(), row.getPart(), row.isOffsCount());
                if (now.compareTo(row.getDays()) != 0 && !locks.isLockedFor(employeeId, row.getLeaveDate())) {
                    row.setDays(now);
                    row.touch(null, clock.instant());
                    changed.add(row);
                }
            }
            if (changed.isEmpty()) {
                continue;
            }
            days.saveAllAndFlush(changed);
            var type = type(request);
            var all = liveDays(request.getId());
            var gone = employed.isEmpty() && all.getFirst().getLeaveDate().equals(first);
            if (request.getStatus() == LeaveRequest.Status.OPEN) {
                if (gone) {
                    approvals.cancelBySystem(request.getApprovalRequestId());
                } else {
                    approvals.refresh(request.getApprovalRequestId(), LeaveTexts.facts(type, request, total(all)));
                }
                continue;
            }
            if (gone) {
                request.finish(LeaveRequest.Status.CANCELLED, null, clock.instant());
                request.touch(null, clock.instant());
                requests.saveAndFlush(request);
            }
            balances.settle(person, type, request, all, null);
            attendanceAgain(employeeId, changed);
        }
        tidyGaps(person, null);
        balances.close(person);
    }

    /** Everyone who has leave on one of these dates. */
    @Transactional
    void recountOn(java.util.Set<LocalDate> dates) {
        var first = new HashMap<UUID, LocalDate>();
        for (var date : dates) {
            days.findByLeaveDateBetweenAndCancelledFalse(date, date)
                    .forEach(d -> first.merge(d.getEmployeeId(), date, (a, b) -> a.isBefore(b) ? a : b));
        }
        first.forEach(this::recount);
    }

    @Transactional
    void recountFrom(LocalDate from) {
        days.findByLeaveDateGreaterThanEqualAndCancelledFalse(from).stream().map(LeaveRequestDay::getEmployeeId).distinct()
                .toList().forEach(id -> recount(id, from));
    }

    /** A day off between two leaves of one kind counts only while both are still there. */
    private void tidyGaps(LeavePeople.Person person, UUID by) {
        var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(person.id(),
                LocalDate.of(1900, 1, 1), LocalDate.of(2200, 1, 1));
        if (found.stream().noneMatch(LeaveRequestDay::isGap)) {
            return;
        }
        var live = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .filter(LeaveRequest::isLive).collect(Collectors.toMap(LeaveRequest::getId, r -> r));
        for (var typeId : live.values().stream().map(LeaveRequest::getLeaveTypeId).distinct().toList()) {
            var rows = found.stream().filter(d -> live.containsKey(d.getRequestId())
                    && live.get(d.getRequestId()).getLeaveTypeId().equals(typeId)).toList();
            var asked = rows.stream().filter(d -> !d.isGap()).map(LeaveRequestDay::getLeaveDate).collect(Collectors.toSet());
            var gaps = rows.stream().filter(LeaveRequestDay::isGap).map(LeaveRequestDay::getLeaveDate).collect(Collectors.toSet());
            for (var row : rows.stream().filter(LeaveRequestDay::isGap).toList()) {
                if (reaches(row.getLeaveDate(), -1, gaps, asked) && reaches(row.getLeaveDate(), 1, gaps, asked)
                        || locks.isLockedFor(person.id(), row.getLeaveDate())) {
                    continue;
                }
                row.cancel();
                row.touch(by, clock.instant());
                days.saveAndFlush(row);
                var request = live.get(row.getRequestId());
                var left = liveDays(request.getId());
                balances.settle(person, type(request), request, left, by);
                if (request.getStatus() == LeaveRequest.Status.APPROVED) {
                    attendanceAgain(person.id(), List.of(row));
                } else {
                    approvals.refresh(request.getApprovalRequestId(), LeaveTexts.facts(type(request), request, total(left)));
                }
            }
        }
    }

    private static boolean reaches(LocalDate from, int step, java.util.Set<LocalDate> gaps, java.util.Set<LocalDate> asked) {
        var day = from.plusDays(step);
        while (gaps.contains(day)) {
            day = day.plusDays(step);
        }
        return asked.contains(day);
    }

    // ----- the rules -----

    private Plan plan(LeavePeople.Person person, Ask ask, UUID changing, boolean byHr) {
        LeaveType type = null;
        try {
            type = ask.leaveTypeId() == null ? null : types.findById(ask.leaveTypeId()).filter(LeaveType::isActive).orElse(null);
            if (type == null) {
                throw new LeaveException("leave.type");
            }
            checkDates(ask);
            return planned(person, type, ask, changing, byHr);
        } catch (LeaveException e) {
            return new Plan(type, List.of(), LeaveDays.NONE, false, false, List.of(), e, List.of());
        }
    }

    private static void checkDates(Ask ask) {
        if (ask.from() == null || ask.to() == null || ask.to().isBefore(ask.from()) || ask.from().getYear() < 2000
                || ask.to().getYear() > 2200 || ask.fromPart() == null || ask.toPart() == null) {
            throw new LeaveException("leave.dates");
        }
        if (ChronoUnit.DAYS.between(ask.from(), ask.to()) >= MOST_DAYS) {
            throw new LeaveException("leave.too-long", List.of(String.valueOf(MOST_DAYS)));
        }
        // Over several days only the first morning and the last afternoon can be worked.
        if (ask.from().equals(ask.to()) ? ask.fromPart() != ask.toPart()
                : ask.fromPart() == LeavePart.FIRST || ask.toPart() == LeavePart.SECOND) {
            throw new LeaveException("leave.dates");
        }
    }

    private Plan planned(LeavePeople.Person person, LeaveType type, Ask ask, UUID changing, boolean byHr) {
        var unpaid = type.getKind() == LeaveType.Kind.LOSS_OF_PAY;
        var employed = people.employedDays(person.id(), ask.from(), ask.to());
        if (!employed.contains(ask.from()) || !employed.contains(ask.to())) {
            throw new LeaveException("leave.not-employed");
        }
        var rule = unpaid ? null : rule(person, type, ask.from()).orElseThrow(() -> new LeaveException("leave.type"));
        var offsCount = rule != null && rule.offsCount();
        var around = Around.of(person.id(), type, ask, changing, calendar, days, requests);

        // What each date takes.
        var rows = new ArrayList<Row>();
        for (var date = ask.from(); !date.isAfter(ask.to()); date = date.plusDays(1)) {
            var day = around.day(date);
            var part = date.equals(ask.from()) ? ask.fromPart() : date.equals(ask.to()) ? ask.toPart() : LeavePart.FULL;
            if (day.halfDayOff()) {
                part = LeavePart.FULL; // it is not known which half is off, so the leave is the half that is worked
            }
            rows.add(new Row(date, part, LeaveDays.taken(day.kind() == WorkCalendar.Kind.WORKING, day.halfDayOff(), part, offsCount), false));
        }
        around.refuseOverlap(rows);
        balances.opening(person.id(), type.getId()).ifPresent(o -> rows.stream()
                .filter(r -> r.days().signum() > 0 && !r.date().isAfter(o.getOpeningDate()))
                .filter(r -> person.yearOn(r.date()).equals(person.yearOn(o.getOpeningDate().plusDays(1)))).findFirst()
                .ifPresent(r -> {
                    throw new LeaveException("leave.before-opening", List.of(o.getOpeningDate().toString()));
                }));
        for (var row : rows) {
            if (locks.isLockedFor(person.id(), row.date())) {
                throw new LeaveException("month.locked");
            }
        }
        var beside = around.beside(ask);
        if (offsCount) {
            beside.between().stream().filter(d -> !locks.isLockedFor(person.id(), d))
                    .forEach(d -> rows.add(new Row(d, LeavePart.FULL, LeaveDays.WHOLE, true)));
        }
        rows.sort(Comparator.comparing(Row::date));
        var total = rows.stream().map(Row::days).reduce(LeaveDays.NONE, BigDecimal::add);
        // Requests of one kind with no working day between them are one leave for the limits.
        var together = total.add(beside.days());
        var needsDocument = rule != null && rule.documentAfterDays() != null
                && together.compareTo(BigDecimal.valueOf(rule.documentAfterDays())) > 0;
        var years = rule == null ? List.<YearPart>of() : years(person, type, rows, changing);
        var broken = rule == null ? List.<LeaveException>of() : limits(person, rule, ask, together);
        var problem = rule == null ? noDays(total)
                : problem(person, type, rule, rows, total, byHr ? List.of() : broken, changing);
        return new Plan(type, rows, total, offsCount, needsDocument, years, problem, byHr ? broken : List.of());
    }

    private static LeaveException noDays(BigDecimal total) {
        return total.signum() == 0 ? new LeaveException("leave.no-days") : null;
    }

    /** The limits of the policy that HR may go past on purpose: the smallest and largest leave, asking late, and notice. */
    private static List<LeaveException> limits(LeavePeople.Person person, LeaveRule rule, Ask ask, BigDecimal together) {
        var out = new ArrayList<LeaveException>();
        if (together.compareTo(rule.minDays()) < 0) {
            out.add(new LeaveException("leave.min-days", List.of(LeaveTexts.number(rule.minDays()))));
        }
        if (rule.maxDays() != null && together.compareTo(rule.maxDays()) > 0) {
            out.add(new LeaveException("leave.max-days", List.of(LeaveTexts.number(rule.maxDays()))));
        }
        if (rule.lateDays() > 0 ? ask.to().plusDays(rule.lateDays()).isBefore(person.today())
                : rule.noticeDays() == 0 && ask.from().isBefore(person.today())) {
            out.add(new LeaveException("leave.too-late", List.of(String.valueOf(rule.lateDays()))));
        } else if (ask.from().isBefore(person.today().plusDays(rule.noticeDays())) && rule.noticeDays() > 0) {
            out.add(new LeaveException("leave.notice", List.of(String.valueOf(rule.noticeDays()))));
        }
        return out;
    }

    private LeaveException problem(LeavePeople.Person person, LeaveType type, LeaveRule rule, List<Row> rows,
            BigDecimal total, List<LeaveException> limits, UUID changing) {
        if (total.signum() == 0) {
            return noDays(total);
        }
        if (!rule.halfDays() && rows.stream().anyMatch(r -> r.part() != LeavePart.FULL)) {
            return new LeaveException("leave.half-days");
        }
        if (!limits.isEmpty()) {
            return limits.getFirst();
        }
        for (var row : rows) {
            if (row.days().signum() == 0) {
                continue;
            }
            var then = rule(person, type, row.date());
            if (then.isEmpty()) {
                return new LeaveException("leave.type");
            }
            if (row.date().isBefore(person.usableFrom(then.get()))) {
                return new LeaveException("leave.not-yet", List.of(person.usableFrom(then.get()).toString()));
            }
        }
        if (CompOffs.is(type)) {
            return compOffs.firstShort(person, type, changing, moves(rows))
                    .map(d -> new LeaveException("leave.comp-off", List.of(d.toString()))).orElse(null);
        }
        var parts = byYear(person, type, rows);
        for (var entry : parts.entrySet()) {
            var account = balances.account(person, type, entry.getKey(), changing, added(parts, entry.getKey()));
            if (entry.getKey().equals(LeaveBalances.CASES) && LeaveDays.sum(account.credits()).signum() <= 0) {
                return new LeaveException("leave.by-hr"); // HR has not given the days of a case yet
            }
            var shortOn = LeaveDays.firstShort(account.credits(), account.uses(), rule.belowZeroDays(), entry.getValue().getFirst().date());
            if (shortOn.isPresent()) {
                return new LeaveException("leave.balance", List.of(shortOn.get().toString()));
            }
        }
        // Days taken now are not carried over: leave already booked in the next year may need them.
        return parts.keySet().stream().filter(y -> !y.equals(LeaveBalances.CASES)).max(Comparator.comparing(LeaveCredits.Period::start))
                .flatMap(y -> balances.shortLater(person, type, y, changing, added(parts, y), rule.belowZeroDays()))
                .map(d -> new LeaveException("leave.balance-later", List.of(d.toString()))).orElse(null);
    }

    private Optional<LeaveRule> rule(LeavePeople.Person person, LeaveType type, LocalDate day) {
        return CompOffs.is(type) ? compOffs.rule(person, type, day) : person.ruleOn(type, day);
    }

    private static List<Move> moves(List<Row> rows) {
        return rows.stream().filter(r -> r.days().signum() > 0).map(r -> new Move(r.date(), r.days())).toList();
    }

    private List<YearPart> years(LeavePeople.Person person, LeaveType type, List<Row> rows, UUID changing) {
        if (CompOffs.is(type)) {
            var asked = moves(rows);
            return asked.isEmpty() ? List.of() : List.of(new YearPart(LeaveBalances.CASES, LeaveDays.sum(asked),
                    compOffs.standing(person, type, changing, List.of()).available(person.today()),
                    compOffs.standing(person, type, changing, asked).available(person.today())));
        }
        var out = new ArrayList<YearPart>();
        var parts = byYear(person, type, rows);
        for (var entry : parts.entrySet()) {
            var last = entry.getValue().getLast().date();
            out.add(new YearPart(entry.getKey(), LeaveDays.sum(entry.getValue()),
                    balances.account(person, type, entry.getKey(), changing, List.of()).left(last),
                    balances.account(person, type, entry.getKey(), changing, added(parts, entry.getKey())).left(last)));
        }
        return out;
    }

    /** The days asked for that a balance has to give: those of the cases, or of all leave years (one hands on to the next). */
    private static List<Move> added(Map<LeaveCredits.Period, List<Move>> parts, LeaveCredits.Period year) {
        var cases = year.equals(LeaveBalances.CASES);
        return parts.entrySet().stream().filter(e -> e.getKey().equals(LeaveBalances.CASES) == cases).flatMap(e -> e.getValue().stream()).toList();
    }

    /** The days taken from the balance of each leave year, or from that of the cases. */
    private Map<LeaveCredits.Period, List<Move>> byYear(LeavePeople.Person person, LeaveType type, List<Row> rows) {
        var out = new TreeMap<LeaveCredits.Period, List<Move>>(Comparator.comparing(LeaveCredits.Period::start));
        rows.stream().filter(r -> r.days().signum() > 0).forEach(r -> balances.periodOf(person, type, r.date())
                .ifPresent(y -> out.computeIfAbsent(y, k -> new ArrayList<>()).add(new Move(r.date(), r.days()))));
        return out;
    }

    // ----- small things -----

    private static Plan accepted(Plan plan) {
        if (plan.problem() != null) {
            throw plan.problem();
        }
        return plan;
    }

    private LeaveRequest fill(LeaveRequest request, Ask ask, String reason, Plan plan) {
        var now = clock.instant();
        request.ask(plan.type().getId(), ask.from(), ask.to(), ask.fromPart(), ask.toPart(), reason, plan.documentNeeded());
        request.touch(me(), now);
        var saved = requests.saveAndFlush(request);
        var rows = plan.rows().stream().map(r -> new LeaveRequestDay(saved.getId(), saved.getEmployeeId(), r.date(), r.part(),
                r.days(), plan.offsCount(), r.gap())).toList();
        rows.forEach(r -> r.touch(me(), now));
        days.saveAllAndFlush(rows);
        return saved;
    }

    private void attendanceAgain(UUID employeeId, List<LeaveRequestDay> changed) {
        if (!changed.isEmpty()) {
            var dates = changed.stream().map(LeaveRequestDay::getLeaveDate).sorted().toList();
            attendance.leaveChanged(employeeId, dates.getFirst(), dates.getLast());
        }
    }

    private void requireOpen(UUID employeeId, List<LeaveRequestDay> chosen, java.util.function.Supplier<RuntimeException> refusal) {
        var months = new HashSet<java.time.YearMonth>();
        for (var day : chosen) {
            if (months.add(java.time.YearMonth.from(day.getLeaveDate())) && locks.isLockedFor(employeeId, day.getLeaveDate())) {
                throw refusal.get();
            }
        }
    }

    private List<LeaveRequestDay> liveDays(UUID requestId) {
        return days.findByRequestIdOrderByLeaveDateAsc(requestId).stream().filter(d -> !d.isCancelled()).toList();
    }

    private static boolean within(LeaveRequestDay day, LocalDate from, LocalDate to) {
        return !day.getLeaveDate().isBefore(from) && !day.getLeaveDate().isAfter(to);
    }

    static BigDecimal total(List<LeaveRequestDay> rows) {
        return rows.stream().filter(d -> !d.isCancelled()).map(LeaveRequestDay::getDays).reduce(LeaveDays.NONE, BigDecimal::add);
    }

    private LeaveType type(LeaveRequest request) {
        return types.findById(request.getLeaveTypeId()).orElseThrow();
    }

    private LeavePeople.Person person(UUID employeeId) {
        return leavePeople.open(employeeId).orElseThrow(() -> new LeaveException("leave.no-job"));
    }

    LeaveRequest own(UUID me, UUID id) {
        return requests.findById(id).filter(r -> r.getEmployeeId().equals(me)).orElseThrow(
                () -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
    }

    private String statusOf(UUID approvalRequestId) {
        return approvals.statuses(java.util.Collections.singletonList(approvalRequestId)).get(approvalRequestId);
    }

    private static UUID me() {
        return TenantContext.current().userId();
    }

    private static String reason(String text) {
        var reason = text == null ? "" : text.strip();
        if (reason.length() < REASON_MIN || reason.length() > REASON_MAX) {
            throw new LeaveException("leave.reason");
        }
        return reason;
    }

    /** The person's calendar and other leave near a request. */
    private static final class Around {

        /** Leave of the same kind right before or after: its days, and the days off in between. */
        record Beside(BigDecimal days, List<LocalDate> between) {
        }

        private final Map<LocalDate, WorkCalendar.WorkDay> work = new HashMap<>();
        private final List<LeaveRequestDay> others;
        private final Map<UUID, LeaveRequest> requests;
        private final LeaveType type;

        private Around(LeaveType type, List<LeaveRequestDay> others, Map<UUID, LeaveRequest> requests) {
            this.type = type;
            this.others = others;
            this.requests = requests;
        }

        static Around of(UUID employeeId, LeaveType type, Ask ask, UUID changing, WorkCalendar calendar,
                LeaveRequestDayRepository days, LeaveRequestRepository requests) {
            var from = ask.from().minusDays(LOOK_AROUND);
            var to = ask.to().plusDays(LOOK_AROUND);
            var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(employeeId, from, to);
            var live = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                    .filter(r -> r.isLive() && !r.getId().equals(changing)).collect(Collectors.toMap(LeaveRequest::getId, r -> r));
            var out = new Around(type, found.stream().filter(d -> live.containsKey(d.getRequestId())).toList(), live);
            for (var start = from; !start.isAfter(to); start = start.plusDays(300)) {
                var end = start.plusDays(299).isAfter(to) ? to : start.plusDays(299);
                calendar.days(employeeId, start, end).forEach(d -> out.work.put(d.date(), d));
            }
            return out;
        }

        WorkCalendar.WorkDay day(LocalDate date) {
            return work.get(date);
        }

        void refuseOverlap(List<Row> rows) {
            for (var row : rows) {
                if (others.stream().anyMatch(o -> !o.isGap() && o.getLeaveDate().equals(row.date())
                        && (o.getPart().overlaps(row.part()) || day(row.date()).halfDayOff()))) {
                    throw new LeaveException("leave.overlap", List.of(row.date().toString()));
                }
            }
        }

        Beside beside(Ask ask) {
            var sameDay = ask.from().equals(ask.to());
            var before = ask.fromPart() == LeavePart.SECOND ? half(ask.from(), LeavePart.FIRST) : walk(ask.from().minusDays(1), -1);
            var after = (sameDay ? ask.fromPart() : ask.toPart()) == LeavePart.FIRST ? half(ask.to(), LeavePart.SECOND)
                    : walk(ask.to().plusDays(1), 1);
            var between = new ArrayList<>(before.between());
            between.addAll(after.between());
            return new Beside(before.days().add(after.days()), between);
        }

        /** The other half of the first or last day; when it is leave of this kind too, the leave goes on beyond it. */
        private Beside half(LocalDate date, LeavePart part) {
            var found = ofType(date).stream().filter(d -> d.getPart() == part).findFirst();
            if (found.isEmpty()) {
                return new Beside(LeaveDays.NONE, List.of());
            }
            var step = part == LeavePart.FIRST ? -1 : 1;
            var further = walk(date.plusDays(step), step);
            return new Beside(found.get().getDays().add(further.days()), further.between());
        }

        /** Goes from day to day over leave of this kind and days off, until a day (or half a day) that is worked. */
        private Beside walk(LocalDate start, int step) {
            var sum = LeaveDays.NONE;
            var between = new ArrayList<LocalDate>();
            var off = new ArrayList<LocalDate>();
            for (var date = start; work.containsKey(date); date = date.plusDays(step)) {
                var here = ofType(date);
                if (here.isEmpty()) {
                    if (day(date).kind() == WorkCalendar.Kind.WORKING) {
                        break;
                    }
                    off.add(date);
                    continue;
                }
                var near = step < 0 ? LeavePart.SECOND : LeavePart.FIRST;
                if (here.stream().noneMatch(d -> d.getPart() == LeavePart.FULL || d.getPart() == near)) {
                    break;
                }
                if (sum.signum() == 0) {
                    between.addAll(off); // only the days off right beside this request; later ones have been counted
                }
                sum = here.stream().map(LeaveRequestDay::getDays).reduce(sum, BigDecimal::add);
                if (here.size() == 1 && here.getFirst().getPart() != LeavePart.FULL) {
                    break; // the far half of that day was worked
                }
            }
            return new Beside(sum, between);
        }

        private List<LeaveRequestDay> ofType(LocalDate date) {
            return others.stream().filter(d -> d.getLeaveDate().equals(date)
                    && requests.get(d.getRequestId()).getLeaveTypeId().equals(type.getId())).toList();
        }
    }
}

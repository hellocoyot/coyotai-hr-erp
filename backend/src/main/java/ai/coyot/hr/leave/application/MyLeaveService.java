package ai.coyot.hr.leave.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.files.FileKind;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.leave.domain.CompOff;
import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import ai.coyot.hr.leave.domain.LeaveCancellation;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeaveDays;
import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveCancellationRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.tenancy.application.TenantContext;
import ai.coyot.hr.workflow.Approvals;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Me → My leave. Everything here is about the signed-in person's own employee record, and nobody else's. */
@Service
public class MyLeaveService {

    static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Set<FileKind> ALLOWED = Set.of(FileKind.PDF, FileKind.PNG, FileKind.JPEG, FileKind.WEBP);

    @Schema(name = "LeaveAsk")
    public record Ask(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID leaveTypeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate to,
            /** On a single day both parts are the same. Over several days: from FULL or SECOND, to FULL or FIRST. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart fromPart,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart toPart,
            String reason) {

        LeaveRequests.Ask inside() {
            return new LeaveRequests.Ask(leaveTypeId, from, to, fromPart, toPart, reason);
        }
    }

    /** A kind of leave the person may ask for today, with its balance in this leave year when it has one. */
    @Schema(name = "MyLeaveKind")
    public record Kind(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID typeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean paid,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean halfDays,
            /** The day from which it may be used, when that is still to come. */
            LocalDate usableFrom,
            Balance balance,
            /** Only for compensatory off: each day earned, the latest first. */
            List<EarnedDay> earned) {
    }

    @Schema(name = "CompOffDay")
    public record EarnedDay(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate worked,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            /** The last day it can be used. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate until,
            /** Also by leave that is asked for and still waits. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal used,
            /** Not used; lost when {@code expired}. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal left,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean expired,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean byHr) {
    }

    @Schema(name = "MyLeaveBalance")
    public record Balance(
            /** Both empty for compensatory off and days that HR gives for each case: they belong to no leave year. */
            LocalDate yearStart,
            LocalDate yearEnd,
            /** What can still be asked for with the days credited so far; leave booked for later is taken off. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal available,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal credited,
            /** Approved leave of this year, also on days still to come. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal taken,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal waiting,
            /** Credits later in this year. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal toCome,
            /** Days carried from the year before, or of compensatory off, that are lost if not used by {@code expiringOn}; or empty. */
            BigDecimal expiring,
            LocalDate expiringOn) {
    }

    @Schema(name = "LeaveBalanceLineView")
    public record Line(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeaveBalanceLine.Kind kind,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            /** Why HR changed the balance. */
            String note,
            /** Compensatory off: the last day it can be used. The date is the day worked. */
            LocalDate usableUntil) {
    }

    @Schema(name = "LeaveDayView")
    public record DayView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate date,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart part,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            /** A day off between this leave and another one of the same kind, which counts too. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean between,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean cancelled) {
    }

    @Schema(name = "LeaveYearPart")
    public record YearPart(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate yearStart,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal before,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal after) {
    }

    /** A limit of the policy that leave entered by HR goes past. */
    @Schema(name = "LeaveLimit")
    public record Limit(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> items) {
    }

    @Schema(name = "LeavePreview")
    public record Preview(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<DayView> dates,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean documentNeeded,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<YearPart> years,
            /** Why it cannot be sent; empty when it can. */
            String problem,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> problemItems,
            /** Only when HR enters the leave: the limits it goes past, which HR may do on purpose. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Limit> broken) {
    }

    /** WAITING and SENT_BACK are both still open. */
    @Schema(name = "LeaveRequestStatus", enumAsRef = true)
    public enum Status { WAITING, SENT_BACK, APPROVED, REJECTED, WITHDRAWN, CANCELLED }

    @Schema(name = "LeaveCancellationView")
    public record CancellationView(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate to,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeaveCancellation.Status status,
            UUID approvalRequestId,
            /** HR cancelled these days at once. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean byHr) {
    }

    @Schema(name = "LeaveRequestView")
    public record View(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID leaveTypeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String leaveType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate from,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate to,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart fromPart,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LeavePart toPart,
            /** Without the days that were cancelled. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal days,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Status status,
            UUID approvalRequestId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean documentNeeded,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean documentGiven,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canGiveDocument,
            /** Days of an approved leave may be cancelled; false while a wish to cancel waits. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canCancel,
            /** Cancelling is done at once, because the leave has not begun. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean cancelsAtOnce,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<DayView> dates,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CancellationView> cancellations,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean enteredByHr,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant askedAt) {
    }

    private final LeaveRequests leave;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveCancellationRepository cancellations;
    private final LeaveTypeRepository types;
    private final LeaveBalances balances;
    private final CompOffs compOffs;
    private final LeavePeople leavePeople;
    private final PeopleLookup people;
    private final Approvals approvals;
    private final FileStorage files;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    MyLeaveService(LeaveRequests leave, LeaveRequestRepository requests, LeaveRequestDayRepository days,
            LeaveCancellationRepository cancellations, LeaveTypeRepository types, LeaveBalances balances,
            CompOffs compOffs, LeavePeople leavePeople, PeopleLookup people, Approvals approvals, FileStorage files, AuditLog audit,
            TransactionTemplate transaction, Clock clock) {
        this.leave = leave;
        this.requests = requests;
        this.days = days;
        this.cancellations = cancellations;
        this.types = types;
        this.balances = balances;
        this.compOffs = compOffs;
        this.leavePeople = leavePeople;
        this.people = people;
        this.approvals = approvals;
        this.files = files;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The kinds of leave the person has today, with their balances. */
    public List<Kind> kinds() {
        return transaction.execute(tx -> leavePeople.open(me()).map(person -> {
            balances.credit(person);
            return kindsOf(person, false);
        }).orElse(List.of()));
    }

    /** What the balance of one kind of leave is made of this year, the latest first. */
    public List<Line> lines(UUID typeId) {
        return transaction.execute(tx -> leavePeople.open(me()).map(person -> linesOf(person, typeId, true)).orElse(List.of()));
    }

    /** All own requests, the latest leave first. */
    public List<View> requests() {
        return transaction.execute(tx -> {
            var me = me();
            return views(requests.findByEmployeeIdOrderByFromDateDescCreatedAtDesc(me),
                    leavePeople.open(me).map(LeavePeople.Person::today).orElse(LocalDate.now(clock)));
        });
    }

    /** These requests as the screens show them, in the same order. Run inside a transaction. */
    List<View> views(List<LeaveRequest> found, LocalDate today) {
        if (found.isEmpty()) {
            return List.of();
        }
        var ids = found.stream().map(LeaveRequest::getId).toList();
        var dates = days.findByRequestIdInOrderByLeaveDateAsc(ids).stream()
                .collect(Collectors.groupingBy(LeaveRequestDay::getRequestId));
        var wishes = cancellations.findByRequestIdInOrderByCreatedAtAsc(ids).stream()
                .collect(Collectors.groupingBy(LeaveCancellation::getRequestId));
        var names = types.findAll().stream().collect(Collectors.toMap(LeaveType::getId, LeaveType::getName));
        var statuses = approvals.statuses(found.stream().filter(r -> r.getStatus() == LeaveRequest.Status.OPEN)
                .map(LeaveRequest::getApprovalRequestId).filter(Objects::nonNull).toList());
        return found.stream().map(r -> view(r, names, dates.getOrDefault(r.getId(), List.of()),
                wishes.getOrDefault(r.getId(), List.of()), statuses, today)).toList();
    }

    /** What a request would come to. {@code changing}: the request that was sent back, when it is being changed. */
    public Preview preview(Ask ask, UUID changing) {
        return preview(leave.preview(me(), ask.inside(), changing));
    }

    static Preview preview(LeaveRequests.Plan plan) {
        return new Preview(plan.days(),
                plan.rows().stream().map(r -> new DayView(r.date(), r.part(), r.days(), r.gap(), false)).toList(),
                plan.documentNeeded(),
                plan.years().stream().map(y -> new YearPart(y.year().start(), y.days(), y.before(), y.after())).toList(),
                plan.problem() == null ? null : plan.problem().code(),
                plan.problem() == null ? List.of() : plan.problem().items(),
                plan.broken().stream().map(b -> new Limit(b.code(), b.items())).toList());
    }

    public UUID ask(Ask ask) {
        return leave.ask(me(), ask.inside());
    }

    public void change(UUID id, Ask ask) {
        leave.change(me(), id, ask.inside());
    }

    public void withdraw(UUID id) {
        leave.withdraw(me(), id);
    }

    /** Returns whether the days were cancelled at once; else the reporting manager decides. */
    public boolean cancel(UUID id, LocalDate from, LocalDate to, String reason) {
        return leave.cancel(me(), id, from, to, reason);
    }

    public void withdrawCancellation(UUID id) {
        leave.withdrawCancellation(me(), id);
    }

    /** Adds the certificate. While the request is open it may be replaced; afterwards only a missing one can be added. */
    public void giveDocument(UUID id, String fileName, byte[] bytes) {
        var me = me();
        transaction.executeWithoutResult(tx -> requireMayGive(leave.own(me, id)));
        var saved = files.save("leave-document", fileName, bytes, ALLOWED, MAX_BYTES);
        UUID before;
        try {
            before = transaction.execute(tx -> {
                var request = leave.own(me, id);
                requireMayGive(request);
                var old = request.getDocumentFileId();
                request.setDocumentFileId(saved.id());
                request.touch(TenantContext.current().userId(), clock.instant());
                requests.saveAndFlush(request);
                return old;
            });
        } catch (RuntimeException e) {
            files.delete(saved.id());
            throw e;
        }
        if (before != null) {
            files.delete(before);
        }
    }

    /** The person's own certificate. Each opening is logged. */
    public FileStorage.Content document(UUID id) {
        return transaction.execute(tx -> {
            var request = leave.own(me(), id);
            var file = java.util.Optional.ofNullable(request.getDocumentFileId()).flatMap(files::read)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            audit.recordAccess("Leave request", id, "own leave document");
            return file;
        });
    }

    // ----- inside -----

    /** {@code all}: also a kind whose days HR gives for each case, before any were given. Run inside a transaction. */
    List<Kind> kindsOf(LeavePeople.Person person, boolean all) {
        return person.types().stream().filter(LeaveType::isActive).map(type -> kind(person, type, all))
                .filter(Objects::nonNull).toList();
    }

    /** What the balance is made of, the latest first. {@code notes}: whether the reader may see why HR changed it. */
    List<Line> linesOf(LeavePeople.Person person, UUID typeId, boolean notes) {
        var type = types.findById(typeId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return balances.periodOf(person, type, person.today()).map(year -> balances.of(person.id(), typeId, year))
                .orElse(List.of()).stream()
                .map(l -> new Line(l.getLineDate(), l.getKind(), l.getDays(), notes ? l.getNote() : null, l.getUsableUntil())).toList().reversed();
    }

    private Kind kind(LeavePeople.Person person, LeaveType type, boolean all) {
        if (type.getKind() == LeaveType.Kind.LOSS_OF_PAY) {
            return new Kind(type.getId(), type.getName(), type.isPaid(), true, null, null, null);
        }
        if (CompOffs.is(type)) {
            return compOff(person, type, all);
        }
        var rule = person.ruleOn(type, person.today()).orElse(null);
        var year = balances.periodOf(person, type, person.today()).orElse(null);
        if (rule == null || year == null) {
            return null;
        }
        // Days for a case are nothing to show until HR has given some.
        if (!all && year.equals(LeaveBalances.CASES) && balances.of(person.id(), type.getId(), year).isEmpty()) {
            return null;
        }
        var from = person.usableFrom(rule);
        return new Kind(type.getId(), type.getName(), type.isPaid(), rule.halfDays(),
                from.isAfter(person.today()) ? from : null, balance(person, type, year), null);
    }

    /** Shown to the person once there is something to show; to HR ({@code all}) as soon as the policy gives it. */
    private Kind compOff(LeavePeople.Person person, LeaveType type, boolean all) {
        var rule = compOffs.rule(person, type, person.today());
        if (person.yearOn(person.today()).isEmpty() || !compOffs.any(person, type) && !(all && rule.isPresent())) {
            return null;
        }
        var today = person.today();
        var standing = compOffs.standing(person, type, null, List.of());
        var usable = standing.usable(today);
        var first = usable.isEmpty() ? null : usable.getFirst().earned().until();
        var from = rule.map(person::usableFrom).filter(d -> d.isAfter(today)).orElse(null);
        return new Kind(type.getId(), type.getName(), type.isPaid(), rule.map(LeaveRule::halfDays).orElse(false), from,
                new Balance(null, null, standing.available(today),
                        standing.lots().stream().map(l -> l.earned().days()).reduce(LeaveDays.NONE, BigDecimal::add),
                        LeaveDays.sum(balances.uses(person, type, LeaveBalances.CASES, null, LeaveRequest.Status.APPROVED)),
                        LeaveDays.sum(balances.uses(person, type, LeaveBalances.CASES, null, LeaveRequest.Status.OPEN)), LeaveDays.NONE,
                        first == null ? null : usable.stream().filter(l -> l.earned().until().equals(first)).map(CompOff.Lot::left)
                                .reduce(LeaveDays.NONE, BigDecimal::add), first),
                standing.lots().stream().map(l -> new EarnedDay(l.earned().worked(), l.earned().days(), l.earned().until(),
                        l.used(), l.left(), l.over(today), l.earned().byHr())).toList().reversed());
    }

    private Balance balance(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year) {
        var account = balances.account(person, type, year, null, List.of());
        var soFar = account.credits().stream().filter(c -> !c.date().isAfter(person.today())).toList();
        var cases = year.equals(LeaveBalances.CASES);
        var expiring = account.expiring() == null || account.expiring().days().signum() == 0
                || account.expiring().until().isBefore(person.today()) ? null : account.expiring();
        return new Balance(cases ? null : year.start(), cases ? null : year.end(), account.left(person.today()),
                LeaveDays.sum(soFar), LeaveDays.sum(balances.uses(person, type, year, null, LeaveRequest.Status.APPROVED)),
                LeaveDays.sum(balances.uses(person, type, year, null, LeaveRequest.Status.OPEN)),
                LeaveDays.sum(account.credits()).subtract(LeaveDays.sum(soFar)).add(expiring == null ? BigDecimal.ZERO : expiring.days()),
                expiring == null ? null : expiring.days(), expiring == null ? null : expiring.until());
    }

    private static View view(LeaveRequest r, Map<UUID, String> names, List<LeaveRequestDay> dates,
            List<LeaveCancellation> wishes, Map<UUID, String> statuses, LocalDate today) {
        var status = switch (r.getStatus()) {
            case OPEN -> "SENT_BACK".equals(statuses.get(r.getApprovalRequestId())) ? Status.SENT_BACK : Status.WAITING;
            case APPROVED -> Status.APPROVED;
            case REJECTED -> Status.REJECTED;
            case WITHDRAWN -> Status.WITHDRAWN;
            case CANCELLED -> Status.CANCELLED;
        };
        var live = dates.stream().filter(d -> !d.isCancelled()).toList();
        var waits = wishes.stream().anyMatch(w -> w.getStatus() == LeaveCancellation.Status.OPEN);
        var approved = r.getStatus() == LeaveRequest.Status.APPROVED && live.stream().anyMatch(d -> d.getDays().signum() > 0);
        return new View(r.getId(), r.getLeaveTypeId(), names.get(r.getLeaveTypeId()), r.getFromDate(), r.getToDate(),
                r.getFromPart(), r.getToPart(), LeaveRequests.total(dates), r.getReason(), status, r.getApprovalRequestId(),
                r.isDocumentNeeded(), r.getDocumentFileId() != null, mayGive(r), approved && !waits,
                approved && live.getFirst().getLeaveDate().isAfter(today),
                dates.stream().map(d -> new DayView(d.getLeaveDate(), d.getPart(), d.getDays(), d.isGap(), d.isCancelled())).toList(),
                wishes.stream().map(w -> new CancellationView(w.getFromDate(), w.getToDate(), w.getReason(), w.getStatus(),
                        w.getApprovalRequestId(), w.isByHr())).toList(),
                r.isEnteredByHr(), r.getCreatedAt());
    }

    private static boolean mayGive(LeaveRequest r) {
        return r.getStatus() == LeaveRequest.Status.OPEN
                || r.getStatus() == LeaveRequest.Status.APPROVED && r.getDocumentFileId() == null;
    }

    private static void requireMayGive(LeaveRequest r) {
        if (!mayGive(r)) {
            throw new LeaveException("leave.document-closed");
        }
    }

    private UUID me() {
        return people.myEmployeeId().orElseThrow(() -> new LeaveException("leave.no-record"));
    }
}

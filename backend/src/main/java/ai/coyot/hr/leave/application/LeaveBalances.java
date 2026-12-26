package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeaveDays;
import ai.coyot.hr.leave.domain.LeaveDays.Move;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveBalanceLineRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The balances. A balance is the sum of its lines, and a line is only ever added: when a credit or a leave comes out
 * different from what its lines say, the difference is added as a new line. So running anything twice changes nothing.
 */
@Service
class LeaveBalances {

    private static final Logger LOG = LoggerFactory.getLogger(LeaveBalances.class);

    /** One kind of leave of one person in one leave year. {@code uses}: approved and waiting leave, day by day. */
    record Account(List<Move> credits, List<Move> uses) {
    }

    private final LeaveBalanceLineRepository lines;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeavePeople leavePeople;
    private final PolicyBook book;
    private final PeopleLookup people;
    private final PersonTurn turn;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveBalances(LeaveBalanceLineRepository lines, LeaveRequestRepository requests, LeaveRequestDayRepository days,
            LeavePeople leavePeople, PolicyBook book, PeopleLookup people, PersonTurn turn,
            TransactionTemplate transaction, Clock clock) {
        this.lines = lines;
        this.requests = requests;
        this.days = days;
        this.leavePeople = leavePeople;
        this.book = book;
        this.people = people;
        this.turn = turn;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The daily job: gives everyone the credits whose date has come. Returns how many lines were added. */
    int creditEveryone() {
        var added = 0;
        var pages = transaction.execute(tx -> book.open());
        for (var id : transaction.execute(tx -> people.allEmployeeIds())) {
            try {
                added += transaction.execute(tx -> leavePeople.open(id, pages).map(this::credit).orElse(0));
            } catch (RuntimeException e) {
                LOG.error("Leave credits failed for employee {}", id, e);
            }
        }
        return added;
    }

    /**
     * Brings the credits up to today, for this leave year and, when the last credits of the year before were missed,
     * for that one too. Returns how many lines were added. Run inside a transaction.
     */
    int credit(LeavePeople.Person person) {
        var now = person.yearOn(person.today());
        if (now.isEmpty()) {
            return 0;
        }
        turn.take(person.id());
        var years = new ArrayList<>(List.of(now.get()));
        person.yearOn(now.get().start().minusDays(1))
                .filter(y -> lines.existsByEmployeeIdAndYearStart(person.id(), y.start())).ifPresent(years::add);
        var added = 0;
        for (var type : person.types()) {
            if (type.getKind() != LeaveType.Kind.STANDARD) {
                continue;
            }
            for (var year : years) {
                var difference = new TreeMap<LocalDate, BigDecimal>();
                person.credits(type, year).stream().filter(c -> !c.date().isAfter(person.today()))
                        .forEach(c -> difference.merge(c.date(), c.days(), BigDecimal::add));
                of(person.id(), type.getId(), year).stream().filter(l -> l.getKind() == LeaveBalanceLine.Kind.CREDIT)
                        .forEach(l -> difference.merge(l.getLineDate(), l.getDays().negate(), BigDecimal::add));
                for (var entry : difference.entrySet()) {
                    if (entry.getValue().signum() != 0) {
                        add(new LeaveBalanceLine(person.id(), type.getId(), year.start(), entry.getKey(),
                                LeaveBalanceLine.Kind.CREDIT, entry.getValue(), null), null);
                        added++;
                    }
                }
            }
        }
        return added;
    }

    /** Makes the lines of a request agree with its days: nothing until it is approved, and nothing for loss of pay. */
    void settle(LeavePeople.Person person, LeaveType type, LeaveRequest request, List<LeaveRequestDay> own, UUID by) {
        if (type.getKind() == LeaveType.Kind.LOSS_OF_PAY) {
            return;
        }
        var wanted = new TreeMap<LocalDate, BigDecimal>();
        if (request.getStatus() == LeaveRequest.Status.APPROVED) {
            own.stream().filter(d -> !d.isCancelled() && d.getDays().signum() > 0)
                    .forEach(d -> person.yearOn(d.getLeaveDate())
                            .ifPresent(y -> wanted.merge(y.start(), d.getDays(), BigDecimal::add)));
        }
        lines.findByRequestId(request.getId()).forEach(l -> wanted.merge(l.getYearStart(), l.getDays(), BigDecimal::add));
        for (var entry : wanted.entrySet()) {
            var more = entry.getValue();
            if (more.signum() != 0) {
                var date = request.getFromDate().isBefore(entry.getKey()) ? entry.getKey() : request.getFromDate();
                add(new LeaveBalanceLine(person.id(), type.getId(), entry.getKey(), date,
                        more.signum() > 0 ? LeaveBalanceLine.Kind.TAKEN : LeaveBalanceLine.Kind.RETURNED, more.negate(),
                        request.getId()), by);
            }
        }
    }

    /** Credits so far and still to come in the year, and what is used. {@code without}: a request that is being changed. */
    Account account(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, UUID without) {
        var credits = new ArrayList<Move>();
        of(person.id(), type.getId(), year).stream().filter(l -> l.getRequestId() == null)
                .forEach(l -> credits.add(new Move(l.getLineDate(), l.getDays())));
        person.credits(type, year).stream().filter(c -> c.date().isAfter(person.today())).forEach(credits::add);
        return new Account(credits, uses(person, type, year, without, null));
    }

    /** @param status only of requests that stand like this; null: approved and waiting */
    List<Move> uses(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, UUID without,
            LeaveRequest.Status status) {
        var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(person.id(), year.start(),
                year.end());
        var byId = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .collect(Collectors.toMap(LeaveRequest::getId, r -> r));
        return found.stream().filter(d -> d.getDays().signum() > 0 && !d.getRequestId().equals(without)).filter(d -> {
            var request = byId.get(d.getRequestId());
            return request.getLeaveTypeId().equals(type.getId())
                    && (status == null ? request.isLive() : request.getStatus() == status);
        }).map(d -> new Move(d.getLeaveDate(), d.getDays())).toList();
    }

    List<LeaveBalanceLine> of(UUID employeeId, UUID typeId, LeaveCredits.Period year) {
        return lines.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(employeeId, typeId, year.start());
    }

    /** Whether days are added to the balance by themselves; else HR gives them for each case, or work earns them. */
    static boolean periodic(LeaveRule rule) {
        return rule.credit() != LeaveRule.Credit.PER_CASE && rule.credit() != LeaveRule.Credit.WORKED;
    }

    private void add(LeaveBalanceLine line, UUID by) {
        line.touch(by, clock.instant());
        lines.saveAndFlush(line);
    }
}

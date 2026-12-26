package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import ai.coyot.hr.leave.domain.LeaveCredits;
import ai.coyot.hr.leave.domain.LeaveDays;
import ai.coyot.hr.leave.domain.LeaveDays.Move;
import ai.coyot.hr.leave.domain.LeaveOpening;
import ai.coyot.hr.leave.domain.LeavePayout;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveRule;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveBalanceLineRepository;
import ai.coyot.hr.leave.infrastructure.LeaveOpeningRepository;
import ai.coyot.hr.leave.infrastructure.LeavePayoutRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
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

    /**
     * The one "year" of days that belong to no leave year: those HR gives for each case (a maternity leave may run over
     * the end of a year), and compensatory off, where every day has its own last day.
     */
    static final LeaveCredits.Period CASES = new LeaveCredits.Period(LocalDate.of(1900, 1, 1), LocalDate.of(2200, 12, 31));

    /** From this many days before its end, HR sees what the end of a leave year will bring. */
    private static final int PREVIEW_DAYS = 30;
    private static final LocalDate FOR_EVER = LocalDate.of(2200, 12, 31);

    /**
     * One kind of leave of one person in one leave year. {@code credits} also has what came from the year before.
     * {@code uses}: approved and waiting leave, day by day. {@code expiring}: carried days that can be lost, or null.
     */
    record Account(List<Move> credits, List<Move> uses, LeaveDays.Expiring expiring) {

        /** What can still be used on a day. */
        BigDecimal left(LocalDate day) {
            return LeaveDays.left(credits, uses, day, expiring);
        }
    }

    /** A leave year with its end. {@code end}: null when no policy gives this leave on the last day of the year. */
    private record YearBook(LeaveCredits.Period year, BigDecimal carriedIn, Account account, BigDecimal left, LeaveRule rule,
            LeaveRule.YearEnd end) {
    }

    /** What HR sees of a year end: already {@code closed}, or a preview. {@code wish}: days asked to be paid out, or null. */
    record Closing(LeaveCredits.Period year, boolean closed, BigDecimal left, LeaveRule rule, LeaveRule.YearEnd end,
            BigDecimal wish) {
    }

    private final LeaveBalanceLineRepository lines;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final LeaveOpeningRepository openings;
    private final LeavePayoutRepository payouts;
    private final LeavePeople leavePeople;
    private final PolicyBook book;
    private final PeopleLookup people;
    private final PersonTurn turn;
    private final CompOffs compOffs;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveBalances(LeaveBalanceLineRepository lines, LeaveRequestRepository requests, LeaveRequestDayRepository days,
            LeaveOpeningRepository openings, LeavePayoutRepository payouts, LeavePeople leavePeople, PolicyBook book,
            PeopleLookup people, PersonTurn turn, CompOffs compOffs, TransactionTemplate transaction, Clock clock) {
        this.lines = lines;
        this.requests = requests;
        this.days = days;
        this.openings = openings;
        this.payouts = payouts;
        this.leavePeople = leavePeople;
        this.book = book;
        this.people = people;
        this.turn = turn;
        this.compOffs = compOffs;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** The daily job: gives everyone the credits whose date has come. Returns how many lines were added. */
    int creditEveryone() {
        var added = 0;
        var pages = transaction.execute(tx -> book.open());
        for (var id : transaction.execute(tx -> people.allEmployeeIds())) {
            try {
                added += transaction.execute(tx -> leavePeople.open(id, pages).map(person -> {
                    var lines = credit(person);
                    compOffs.remind(person);
                    return lines;
                }).orElse(0));
            } catch (RuntimeException e) {
                LOG.error("Leave credits failed for employee {}", id, e);
            }
        }
        return added;
    }

    /**
     * Brings the credits up to today, for this leave year and, when the last credits of the year before were missed,
     * for that one too. Then closes the leave years that are over. Returns how many lines were added. Run inside a transaction.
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
                scheduled(person, type, year).stream().filter(c -> !c.date().isAfter(person.today()))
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
        return added + close(person) + compOffs.bringUpToDate(person);
    }

    /** Makes the lines of a request agree with its days: nothing until it is approved, and nothing for loss of pay. */
    void settle(LeavePeople.Person person, LeaveType type, LeaveRequest request, List<LeaveRequestDay> own, UUID by) {
        if (type.getKind() == LeaveType.Kind.LOSS_OF_PAY) {
            return;
        }
        var before = lines.findByRequestId(request.getId());
        var wanted = new TreeMap<LocalDate, BigDecimal>();
        if (request.getStatus() == LeaveRequest.Status.APPROVED) {
            own.stream().filter(d -> !d.isCancelled() && d.getDays().signum() > 0)
                    .forEach(d -> periodOf(person, type, d.getLeaveDate())
                            .ifPresent(y -> wanted.merge(y.start(), d.getDays(), BigDecimal::add)));
        }
        before.forEach(l -> wanted.merge(l.getYearStart(), l.getDays(), BigDecimal::add));
        for (var entry : wanted.entrySet()) {
            var more = entry.getValue();
            if (more.signum() != 0) {
                var date = request.getFromDate().isBefore(entry.getKey()) ? entry.getKey() : request.getFromDate();
                add(new LeaveBalanceLine(person.id(), type.getId(), entry.getKey(), date,
                        more.signum() > 0 ? LeaveBalanceLine.Kind.TAKEN : LeaveBalanceLine.Kind.RETURNED, more.negate(),
                        request.getId()), by);
            }
        }
        close(person);
    }

    /** Work on a day off changed: what it earns is worked out again at once. */
    void workChanged(UUID employeeId) {
        turn.take(employeeId);
        leavePeople.open(employeeId).filter(p -> p.yearOn(p.today()).isPresent()).ifPresent(compOffs::bringUpToDate);
    }

    // ----- the end of a leave year -----

    /**
     * Closes every leave year of the person that is over, by the rule in force on its last day: days are carried, paid
     * out or lapse, and a minus goes along. It is worked out from all the other lines each time and only differences are
     * written, so a change in an old year that is still open corrects the years after it. Nothing happens for someone who
     * has left: what they have left stays for the final settlement. Run inside a transaction, after the person's turn.
     */
    int close(LeavePeople.Person person) {
        var now = person.yearOn(person.today());
        if (now.isEmpty()) {
            return 0;
        }
        record Place(LocalDate year, LocalDate date, LeaveBalanceLine.Kind kind) {
        }
        var all = lines.findByEmployeeId(person.id()).stream().collect(Collectors.groupingBy(LeaveBalanceLine::getLeaveTypeId));
        var added = 0;
        for (var type : person.types()) {
            if (type.getKind() != LeaveType.Kind.STANDARD || !all.containsKey(type.getId())) {
                continue;
            }
            var books = books(person, type, now.get(), null, List.of());
            var wanted = new LinkedHashMap<Place, BigDecimal>();
            var years = new HashSet<LocalDate>();
            for (var i = 0; i < books.size(); i++) {
                var book = books.get(i);
                var year = book.year();
                years.add(year.start());
                wanted.put(new Place(year.start(), year.start(), LeaveBalanceLine.Kind.CARRIED), book.carriedIn());
                var expiring = book.account().expiring();
                if (expiring != null && expiring.until().isBefore(person.today())) {
                    wanted.put(new Place(year.start(), expiring.until().plusDays(1), LeaveBalanceLine.Kind.EXPIRED), expiring.days().negate());
                }
                if (i < books.size() - 1 && book.end() != null) {
                    wanted.put(new Place(year.start(), year.end(), LeaveBalanceLine.Kind.CARRIED_OVER), book.end().carried().negate());
                    wanted.put(new Place(year.start(), year.end(), LeaveBalanceLine.Kind.ENCASHED), book.end().encashed().negate());
                    wanted.put(new Place(year.start(), year.end(), LeaveBalanceLine.Kind.LAPSED), book.end().lapsed().negate());
                }
            }
            // An opening balance in the first of these years replaces whatever the year before had left.
            var replaced = before(person, books.getFirst().year()).map(LeaveCredits.Period::start).orElse(null);
            all.get(type.getId()).stream().filter(l -> l.getKind().ofYearEnd() && years.contains(l.getYearStart())
                            || l.getKind().closes() && l.getYearStart().equals(replaced))
                    .forEach(l -> wanted.merge(new Place(l.getYearStart(), l.getLineDate(), l.getKind()), l.getDays().negate(), BigDecimal::add));
            for (var entry : wanted.entrySet()) {
                if (entry.getValue().signum() != 0) {
                    var place = entry.getKey();
                    add(new LeaveBalanceLine(person.id(), type.getId(), place.year(), place.date(), place.kind(), entry.getValue(), null), null);
                    added++;
                }
            }
        }
        for (var type : person.types()) {
            if (CompOffs.is(type) && all.containsKey(type.getId())) {
                added += compOffs.expire(person, type);
            }
        }
        return added;
    }

    /**
     * This year and the years before it that lead up to it, oldest first, each with what it hands on to the next. A year
     * that is not over yet is worked out with all its coming credits and booked leave.
     *
     * @param extra leave that is being asked for, on top of what is there
     */
    private List<YearBook> books(LeavePeople.Person person, LeaveType type, LeaveCredits.Period last, UUID without, List<Move> extra) {
        var years = new ArrayList<>(List.of(last));
        if (!last.equals(CASES)) {
            var opening = opening(person.id(), type.getId()).flatMap(o -> person.yearOn(o.getOpeningDate().plusDays(1))).orElse(null);
            var current = person.yearOn(person.today()).map(LeaveCredits.Period::start).orElse(FOR_EVER);
            while (!years.getFirst().equals(opening)) {
                var year = before(person, years.getFirst()).orElse(null);
                if (year == null || year.start().isBefore(current) && !lines.existsByEmployeeIdAndYearStart(person.id(), year.start())) {
                    break;
                }
                years.addFirst(year);
            }
        }
        var out = new ArrayList<YearBook>();
        LeaveRule.YearEnd handed = null;
        for (var year : years) {
            var carried = handed == null ? BigDecimal.ZERO : handed.carried();
            var credits = new ArrayList<Move>();
            of(person.id(), type.getId(), year).stream().filter(l -> l.getRequestId() == null && !l.getKind().ofYearEnd())
                    .forEach(l -> credits.add(new Move(l.getLineDate(), l.getDays())));
            scheduled(person, type, year).stream().filter(c -> c.date().isAfter(person.today())).forEach(credits::add);
            if (carried.signum() != 0) {
                credits.add(new Move(year.start(), carried));
            }
            var uses = new ArrayList<>(uses(person, type, year, without, null));
            extra.stream().filter(m -> !m.date().isBefore(year.start()) && !m.date().isAfter(year.end())).forEach(uses::add);
            LeaveDays.Expiring expiring = null;
            if (handed != null && handed.carriedUntil() != null && !handed.carriedUntil().isAfter(year.end())) {
                // Days that expire first are used first; days HR takes away count like used ones.
                var until = handed.carriedUntil();
                var corrected = of(person.id(), type.getId(), year).stream()
                        .filter(l -> l.getKind() == LeaveBalanceLine.Kind.ADJUSTMENT && !l.getLineDate().isAfter(until))
                        .map(LeaveBalanceLine::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
                var used = LeaveDays.sum(uses.stream().filter(u -> !u.date().isAfter(until)).toList())
                        .subtract(corrected.min(BigDecimal.ZERO));
                expiring = new LeaveDays.Expiring(carried.subtract(used).max(BigDecimal.ZERO), until);
                credits.add(new Move(until.plusDays(1), expiring.days().negate()));
            }
            var left = LeaveDays.sum(credits).subtract(LeaveDays.sum(uses));
            var rule = year.equals(CASES) || type.getKind() != LeaveType.Kind.STANDARD ? null
                    : person.ruleOn(type, year.end()).filter(LeaveBalances::periodic).orElse(null);
            handed = rule == null ? null : rule.closeYear(left, year.end().plusDays(1),
                    wish(person.id(), type.getId(), year).map(LeavePayout::getDays).orElse(BigDecimal.ZERO));
            out.add(new YearBook(year, carried, new Account(credits, uses, expiring), left, rule, handed));
        }
        return out;
    }

    /**
     * The leave year that ends the day before this one begins. Someone who moved to a legal company with another leave
     * year has none: the two years overlap, and what happens to the days then is not decided.
     */
    Optional<LeaveCredits.Period> before(LeavePeople.Person person, LeaveCredits.Period year) {
        return year.equals(CASES) ? Optional.empty()
                : person.yearOn(year.start().minusDays(1)).filter(y -> y.end().plusDays(1).equals(year.start()));
    }

    /** The year end that HR looks at: the coming one in its last 30 days, else the last one that is closed. */
    Optional<Closing> closing(LeavePeople.Person person, LeaveType type) {
        var now = person.yearOn(person.today()).orElse(null);
        if (now == null || type.getKind() != LeaveType.Kind.STANDARD) {
            return Optional.empty();
        }
        var books = books(person, type, now, null, List.of());
        var soon = previewFrom(person).isEmpty();
        if (!soon && books.size() < 2) {
            return Optional.empty();
        }
        var book = books.get(books.size() - (soon ? 1 : 2));
        return Optional.ofNullable(book.end()).map(end -> new Closing(book.year(), !soon, book.left(), book.rule(), end,
                wish(person.id(), type.getId(), book.year()).map(LeavePayout::getDays).orElse(null)));
    }

    /** The day from which the end of the running leave year can be seen; empty when it can be seen already. */
    Optional<LocalDate> previewFrom(LeavePeople.Person person) {
        return person.yearOn(person.today()).map(y -> y.end().minusDays(PREVIEW_DAYS)).filter(d -> d.isAfter(person.today()));
    }

    private Optional<LeavePayout> wish(UUID employeeId, UUID typeId, LeaveCredits.Period year) {
        return payouts.findByEmployeeIdAndLeaveTypeIdAndYearStart(employeeId, typeId, year.start()).filter(LeavePayout::isActive);
    }

    /** Sets how many days of a year are to be paid out at its end; null takes the wish back. */
    void payOut(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, BigDecimal days, UUID by) {
        var wish = payouts.findByEmployeeIdAndLeaveTypeIdAndYearStart(person.id(), type.getId(), year.start())
                .orElseGet(() -> new LeavePayout(person.id(), type.getId(), year.start()));
        if (days == null && wish.getId() == null) {
            return;
        }
        if (days != null) {
            wish.setDays(days);
        }
        wish.setActive(days != null);
        wish.touch(by, clock.instant());
        payouts.saveAndFlush(wish);
        close(person);
    }

    /**
     * The first day of leave booked in a year after {@code year} for which the days would run out because less is carried
     * over; empty when nothing gets worse than it is without {@code extra}.
     */
    Optional<LocalDate> shortLater(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, UUID without,
            List<Move> extra, BigDecimal belowZero) {
        var booked = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(person.id(),
                year.end().plusDays(1), FOR_EVER);
        if (booked.isEmpty()) {
            return Optional.empty();
        }
        var next = person.yearOn(year.end().plusDays(1));
        while (next.isPresent() && !next.get().start().isAfter(booked.getLast().getLeaveDate())) {
            var then = next.get();
            var with = shortIn(books(person, type, then, without, extra).getLast(), belowZero);
            if (with.isPresent() && (extra.isEmpty()
                    || shortIn(books(person, type, then, without, List.of()).getLast(), belowZero).filter(d -> !d.isAfter(with.get())).isEmpty())) {
                return with;
            }
            next = person.yearOn(then.end().plusDays(1));
        }
        return Optional.empty();
    }

    private static Optional<LocalDate> shortIn(YearBook book, BigDecimal belowZero) {
        return LeaveDays.firstShort(book.account().credits(), book.account().uses(), belowZero, book.year().start());
    }

    /**
     * Credits so far and still to come in the year, also what is carried from the year before, and what is used.
     *
     * @param without a request that is being changed
     * @param extra leave that is being asked for
     */
    Account account(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, UUID without, List<Move> extra) {
        return books(person, type, year, without, extra).getLast().account();
    }

    /** @param status only of requests that stand like this; null: approved and waiting */
    List<Move> uses(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, UUID without,
            LeaveRequest.Status status) {
        var found = days.findByEmployeeIdAndLeaveDateBetweenAndCancelledFalseOrderByLeaveDateAsc(person.id(), year.start(),
                year.end());
        var byId = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                .collect(Collectors.toMap(LeaveRequest::getId, r -> r));
        var cases = year.equals(CASES);
        return found.stream().filter(d -> d.getDays().signum() > 0 && !d.getRequestId().equals(without)).filter(d -> {
            var request = byId.get(d.getRequestId());
            return request.getLeaveTypeId().equals(type.getId()) && outsideYears(person, type, d.getLeaveDate()) == cases
                    && (status == null ? request.isLive() : request.getStatus() == status);
        }).map(d -> new Move(d.getLeaveDate(), d.getDays())).toList();
    }

    List<LeaveBalanceLine> of(UUID employeeId, UUID typeId, LeaveCredits.Period year) {
        return lines.findByEmployeeIdAndLeaveTypeIdAndYearStartOrderByLineDateAscCreatedAtAsc(employeeId, typeId, year.start());
    }

    // ----- what HR does to a balance -----

    /** The credits of a year, without those an opening balance of that year already contains. */
    private List<Move> scheduled(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year) {
        if (year.equals(CASES)) {
            return List.of();
        }
        var opening = opening(person.id(), type.getId())
                .filter(o -> person.yearOn(o.getOpeningDate().plusDays(1)).filter(year::equals).isPresent());
        return person.credits(type, year).stream()
                .filter(c -> opening.isEmpty() || c.date().isAfter(opening.get().getOpeningDate())).toList();
    }

    Optional<LeaveOpening> opening(UUID employeeId, UUID typeId) {
        return openings.findByEmployeeIdAndLeaveTypeId(employeeId, typeId).filter(LeaveOpening::isActive);
    }

    /** Whether HR gives the days of this kind for each case, by the person's rule on a day. */
    boolean ofCases(LeavePeople.Person person, LeaveType type, LocalDate day) {
        return person.ruleOn(type, day).filter(r -> r.credit() == LeaveRule.Credit.PER_CASE).isPresent();
    }

    private boolean outsideYears(LeavePeople.Person person, LeaveType type, LocalDate day) {
        return CompOffs.is(type) || ofCases(person, type, day);
    }

    /** The balance a day of this kind of leave is taken from: that of its leave year, or the one that has no year. */
    Optional<LeaveCredits.Period> periodOf(LeavePeople.Person person, LeaveType type, LocalDate day) {
        return outsideYears(person, type, day) ? Optional.of(CASES) : person.yearOn(day);
    }

    /**
     * Sets what the person had left at the end of {@code date}; {@code left} null takes the opening balance away. The
     * credits up to that day are part of it, so they are taken back. Run inside a transaction, after the person's turn.
     */
    void open(LeavePeople.Person person, LeaveType type, LocalDate date, BigDecimal left, UUID by) {
        var opening = openings.findByEmployeeIdAndLeaveTypeId(person.id(), type.getId())
                .orElseGet(() -> new LeaveOpening(person.id(), type.getId()));
        if (left == null) {
            opening.setActive(false);
        } else {
            opening.set(date, left);
        }
        opening.touch(by, clock.instant());
        openings.saveAndFlush(opening);

        record Place(LocalDate year, LocalDate date) {
        }
        var wanted = new HashMap<Place, BigDecimal>();
        if (left != null) {
            var year = person.yearOn(date.plusDays(1)).orElseThrow();
            // "Left" is the whole balance of that evening, so a correction HR made up to then is part of it too.
            var corrected = of(person.id(), type.getId(), year).stream()
                    .filter(l -> l.getKind() == LeaveBalanceLine.Kind.ADJUSTMENT && !l.getLineDate().isAfter(date))
                    .map(LeaveBalanceLine::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
            wanted.put(new Place(year.start(), date), left.subtract(corrected));
        }
        lines.findByEmployeeIdAndLeaveTypeIdAndKind(person.id(), type.getId(), LeaveBalanceLine.Kind.OPENING)
                .forEach(l -> wanted.merge(new Place(l.getYearStart(), l.getLineDate()), l.getDays().negate(), BigDecimal::add));
        wanted.forEach((place, days) -> {
            if (days.signum() != 0) {
                add(new LeaveBalanceLine(person.id(), type.getId(), place.year(), place.date(), LeaveBalanceLine.Kind.OPENING, days, null), by);
            }
        });
        credit(person);
    }

    /** Adds one line that HR gives a reason for: an adjustment, or the days of a case. */
    void addByHr(LeavePeople.Person person, LeaveType type, LeaveCredits.Period year, LocalDate date, LeaveBalanceLine.Kind kind,
            BigDecimal days, String why, UUID by) {
        add(new LeaveBalanceLine(person.id(), type.getId(), year.start(), date, kind, days, null).withNote(why), by);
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

package ai.coyot.hr.leave.application;

import ai.coyot.hr.audit.AuditLog;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.files.FileStorage;
import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.notification.Notice;
import ai.coyot.hr.notification.Notifications;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Other people's leave. {@code leave.view} shows the people the role reaches, and a manager sees their direct reports;
 * {@code leave.manage} lets HR enter leave and change balances. Nobody but a Company admin does that for themself.
 */
@Service
public class TeamLeaveService {

    static final int MOST_PEOPLE = 5000;
    static final int MOST_PER_PAGE = 200;
    /** The largest number of days one entry of HR may add, take or state. */
    private static final BigDecimal MOST_DAYS = new BigDecimal(366);

    @Schema(name = "TeamLeaveRequest")
    public record Row(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID employeeId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeNumber,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String employeeName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MyLeaveService.View request,
            /** The limits of the policy that HR went past when entering it, as codes. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> limitsBroken,
            /** The signed-in person may open the certificate; managers only see that it was given. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canOpenDocument,
            /** HR entered this leave, and the signed-in person may take it back. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canCancelForThem) {
    }

    @Schema(name = "LeaveTypeName")
    public record TypeName(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
    }

    @Schema(name = "TeamLeavePage")
    public record Page(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Row> items,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long total,
            /** Every kind of leave of the company, for the filter; also those switched off. */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TypeName> types,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canManage) {
    }

    /** {@code documentMissing}: only waiting and approved leave whose certificate is still to come. */
    public record Filter(UUID typeId, LeaveRequest.Status status, LocalDate from, LocalDate to, UUID branch,
            UUID department, UUID employee, boolean documentMissing) {
    }

    @Schema(name = "EmployeeLeaveKind")
    public record Kind(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) MyLeaveService.Kind kind,
            /** HR gives the days for each case (maternity, paternity). */
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean byCase,
            /** How many days the policy names for one case. */
            BigDecimal caseDays,
            LocalDate openingDate,
            BigDecimal openingDays) {
    }

    @Schema(name = "EmployeeLeave")
    public record Overview(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Kind> kinds,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canManage) {
    }

    private final MyLeaveService own;
    private final LeaveRequests leave;
    private final LeaveRequestRepository requests;
    private final LeaveTypeRepository types;
    private final LeaveBalances balances;
    private final LeavePeople leavePeople;
    private final PersonTurn turn;
    private final PeopleLookup people;
    private final FileStorage files;
    private final Notifications notifications;
    private final AuditLog audit;
    private final TransactionTemplate transaction;
    private final Clock clock;

    TeamLeaveService(MyLeaveService own, LeaveRequests leave, LeaveRequestRepository requests, LeaveTypeRepository types,
            LeaveBalances balances, LeavePeople leavePeople, PersonTurn turn, PeopleLookup people, FileStorage files,
            Notifications notifications, AuditLog audit, TransactionTemplate transaction, Clock clock) {
        this.own = own;
        this.leave = leave;
        this.requests = requests;
        this.types = types;
        this.balances = balances;
        this.leavePeople = leavePeople;
        this.turn = turn;
        this.people = people;
        this.files = files;
        this.notifications = notifications;
        this.audit = audit;
        this.transaction = transaction;
        this.clock = clock;
    }

    // ----- People → Leave -----

    /** The leave of everyone the signed-in person may see, the latest first. */
    public Page list(Filter filter, int page, int size) {
        if (page < 0 || size < 1 || size > MOST_PER_PAGE) {
            throw new LeaveException("leave.page");
        }
        return transaction.execute(tx -> {
            var found = requests.findAll(matching(filter), PageRequest.of(page, size, latestFirst()));
            return new Page(rows(found.getContent()), found.getTotalElements(),
                    types.findAllByOrderBySortOrderAscNameAscIdAsc().stream().map(t -> new TypeName(t.getId(), t.getName())).toList(),
                    TenantContext.current().permissions().contains(Permission.LEAVE_MANAGE));
        });
    }

    /** The same list for the Excel file. Needs {@code leave.view}. */
    List<Row> forExport(Filter filter, int most) {
        TenantContext.require(Permission.LEAVE_VIEW);
        return transaction.execute(tx -> rows(requests.findAll(matching(filter), PageRequest.of(0, most, latestFirst())).getContent()));
    }

    /** The certificate of someone the signed-in person reaches with {@code leave.view}. Each opening is logged. */
    public FileStorage.Content document(UUID id) {
        TenantContext.require(Permission.LEAVE_VIEW);
        return transaction.execute(tx -> {
            var request = request(id);
            if (!people.reaches(Permission.LEAVE_VIEW, request.getEmployeeId())) {
                throw new AccessDeniedException("Missing permission " + Permission.LEAVE_VIEW.code());
            }
            var file = Optional.ofNullable(request.getDocumentFileId()).flatMap(files::read)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            audit.recordAccess("Leave request", id, "leave document");
            return file;
        });
    }

    /** Cancels approved leave, or some days of it, whoever asked for it. HR cannot do this for themself; a Company admin can. */
    public void cancel(UUID id, LocalDate from, LocalDate to, String reason) {
        TenantContext.require(Permission.LEAVE_MANAGE);
        transaction.executeWithoutResult(tx -> {
            people.requireReachForChange(Permission.LEAVE_MANAGE, request(id).getEmployeeId());
            leave.cancelByHr(id, from, to, reason);
        });
    }

    // ----- the Leave tab of an employee -----

    /** Every kind of leave the person has, with balances. */
    public Overview of(UUID employeeId) {
        requireMaySee(employeeId);
        return transaction.execute(tx -> {
            var kinds = leavePeople.open(employeeId).map(person -> {
                balances.credit(person);
                var byId = person.types().stream().collect(java.util.stream.Collectors.toMap(LeaveType::getId, t -> t));
                return own.kindsOf(person, true).stream().map(k -> {
                    var type = byId.get(k.typeId());
                    var byCase = balances.ofCases(person, type, person.today());
                    var opening = balances.opening(employeeId, k.typeId());
                    return new Kind(k, byCase, byCase ? person.ruleOn(type, person.today()).orElseThrow().days() : null,
                            opening.map(o -> o.getOpeningDate()).orElse(null), opening.map(o -> o.getDays()).orElse(null));
                }).toList();
            }).orElse(List.of());
            return new Overview(kinds, mayManage(employeeId));
        });
    }

    /** What a balance is made of. A manager does not see why HR changed it. */
    public List<MyLeaveService.Line> lines(UUID employeeId, UUID typeId) {
        requireMaySee(employeeId);
        var notes = people.reaches(Permission.LEAVE_VIEW, employeeId);
        return transaction.execute(tx -> leavePeople.open(employeeId).map(p -> own.linesOf(p, typeId, notes)).orElse(List.of()));
    }

    // ----- what HR does -----

    public MyLeaveService.Preview preview(UUID employeeId, MyLeaveService.Ask ask) {
        people.requireReach(Permission.LEAVE_MANAGE, employeeId);
        requireAsk(ask);
        return MyLeaveService.preview(leave.previewByHr(employeeId, ask.inside()));
    }

    /** Enters leave that is approved at once. {@code breakLimits}: HR knows that it goes past limits of the policy. */
    public UUID enter(UUID employeeId, MyLeaveService.Ask ask, boolean breakLimits) {
        TenantContext.require(Permission.LEAVE_MANAGE);
        return transaction.execute(tx -> {
            people.requireReachForChange(Permission.LEAVE_MANAGE, employeeId);
            requireAsk(ask);
            return leave.enter(employeeId, ask.inside(), breakLimits);
        });
    }

    /** Adds days to a balance or takes some away, from today. */
    public void adjust(UUID employeeId, UUID typeId, BigDecimal days, String why) {
        change(employeeId, typeId, (person, type) -> {
            var number = days(days);
            var reason = reason(why);
            requireRule(person, type, person.today());
            var year = balances.periodOf(person, type, person.today()).orElseThrow(() -> new LeaveException("leave.not-employed"));
            balances.addByHr(person, type, year, person.today(), LeaveBalanceLine.Kind.ADJUSTMENT, number, reason, me());
            changed(person, type, number, reason);
        });
    }

    /** Gives the days of one case, for example a maternity leave. {@code from}: the first day they may be used. */
    public void giveCase(UUID employeeId, UUID typeId, BigDecimal days, LocalDate from, String why) {
        change(employeeId, typeId, (person, type) -> {
            var number = days(days);
            var reason = reason(why);
            if (number.signum() < 0) {
                throw new LeaveException("leave.balance-days");
            }
            if (from == null || from.isBefore(person.today().minusYears(1)) || from.isAfter(person.today().plusYears(1))) {
                throw new LeaveException("leave.case-date");
            }
            requireRule(person, type, from);
            if (!balances.ofCases(person, type, from)) {
                throw new LeaveException("leave.not-by-case");
            }
            balances.addByHr(person, type, LeaveBalances.CASES, from, LeaveBalanceLine.Kind.CASE, number, reason, me());
            changed(person, type, number, reason);
        });
    }

    /** What the person had left at the end of a day; {@code days} empty takes the opening balance away. */
    public void open(UUID employeeId, UUID typeId, LocalDate date, BigDecimal days) {
        change(employeeId, typeId, (person, type) -> {
            if (days == null) {
                if (balances.opening(employeeId, typeId).isPresent()) {
                    balances.open(person, type, null, null, me());
                }
                return;
            }
            var problem = openingProblem(person, type, date, days);
            if (problem != null) {
                throw problem;
            }
            balances.open(person, type, date, days, me());
        });
    }

    /** Why an opening balance cannot be set; null when it can. Used by the screen and by the Excel import. */
    LeaveException openingProblem(LeavePeople.Person person, LeaveType type, LocalDate date, BigDecimal days) {
        if (days.stripTrailingZeros().scale() > 1 || days.abs().compareTo(MOST_DAYS) > 0) {
            return new LeaveException("leave.balance-days");
        }
        var now = person.yearOn(person.today()).orElse(null);
        if (now == null) {
            return new LeaveException("leave.not-employed");
        }
        var first = now.start().minusDays(1);
        if (date != null && person.yearOn(first.plusDays(1)).isEmpty()) {
            // Joined during this leave year: the balance may begin with the day before the first day.
            while (person.yearOn(first.plusDays(1)).isEmpty()) {
                first = first.plusDays(1);
            }
        }
        if (date == null || date.isBefore(first) || date.isAfter(person.today())) {
            return new LeaveException("leave.opening-date", List.of(first.toString(), person.today().toString()));
        }
        var rule = type.getKind() == LeaveType.Kind.STANDARD ? person.ruleOn(type, person.today()).orElse(null) : null;
        if (rule == null || !LeaveBalances.periodic(rule)) {
            return new LeaveException("leave.no-opening");
        }
        var year = person.yearOn(date.plusDays(1)).orElse(null);
        if (year == null) {
            return new LeaveException("leave.not-employed");
        }
        // The days already taken are part of what was left; leave in the app up to that day would be counted twice.
        return balances.uses(person, type, year, null, null).stream().filter(u -> !u.date().isAfter(date)).findFirst()
                .map(u -> new LeaveException("leave.opening-used", List.of(u.date().toString()))).orElse(null);
    }

    // ----- inside -----

    private interface Change {
        void make(LeavePeople.Person person, LeaveType type);
    }

    private void change(UUID employeeId, UUID typeId, Change change) {
        TenantContext.require(Permission.LEAVE_MANAGE);
        transaction.executeWithoutResult(tx -> {
            people.requireReachForChange(Permission.LEAVE_MANAGE, employeeId);
            turn.take(employeeId);
            var type = types.findById(typeId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            var person = leavePeople.open(employeeId).orElseThrow(() -> new LeaveException("leave.no-job"));
            balances.credit(person);
            change.make(person, type);
        });
    }

    private static void requireRule(LeavePeople.Person person, LeaveType type, LocalDate day) {
        var rule = type.getKind() == LeaveType.Kind.STANDARD ? person.ruleOn(type, day).orElse(null) : null;
        if (rule == null || rule.credit() == ai.coyot.hr.leave.domain.LeaveRule.Credit.WORKED) {
            throw new LeaveException("leave.no-balance");
        }
    }

    /** Tells the person, and the audit log; the reason may be about health, so it is not in the log. */
    private void changed(LeavePeople.Person person, LeaveType type, BigDecimal days, String reason) {
        var number = (days.signum() > 0 ? "+" : "") + LeaveTexts.number(days);
        audit.record("UPDATE", "Leave balance", person.id(), "Changed the balance of “" + type.getName() + "” of "
                + people.labels(List.of(person.id())).get(person.id()).name() + " by " + number + " days");
        people.userIdOf(person.id()).filter(u -> !u.equals(me())).ifPresent(u -> notifications.send(new Notice(u,
                LeaveTexts.BALANCE_NOTICE, Map.of("leave", type.getName(), "days", number, "reason", reason), "/me/leave")));
    }

    private static void requireAsk(MyLeaveService.Ask ask) {
        if (ask == null) {
            throw new LeaveException("leave.dates");
        }
    }

    private static BigDecimal days(BigDecimal days) {
        if (days == null || days.signum() == 0 || days.stripTrailingZeros().scale() > 1 || days.abs().compareTo(MOST_DAYS) > 0) {
            throw new LeaveException("leave.balance-days");
        }
        return days;
    }

    private static String reason(String text) {
        var reason = text == null ? "" : text.strip();
        if (reason.length() < 3 || reason.length() > 500) {
            throw new LeaveException("leave.reason");
        }
        return reason;
    }

    private LeaveRequest request(UUID id) {
        return requests.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static UUID me() {
        return TenantContext.current().userId();
    }

    private boolean mayManage(UUID employeeId) {
        return people.reaches(Permission.LEAVE_MANAGE, employeeId)
                && (!people.isMe(employeeId) || TenantContext.current().companyAdmin());
    }

    /** For {@code leave.view} over this person, and for their reporting manager. */
    private void requireMaySee(UUID employeeId) {
        if (!people.exists(employeeId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!people.reaches(Permission.LEAVE_VIEW, employeeId) && !people.myDirectReports().contains(employeeId)) {
            throw new AccessDeniedException("Missing permission " + Permission.LEAVE_VIEW.code());
        }
    }

    private List<Row> rows(List<LeaveRequest> found) {
        var labels = people.labels(found.stream().map(LeaveRequest::getEmployeeId).distinct().toList());
        var views = own.views(found, LocalDate.now(clock));
        var opens = new java.util.HashMap<UUID, Boolean>();
        var manages = new java.util.HashMap<UUID, Boolean>();
        var out = new ArrayList<Row>();
        for (var i = 0; i < found.size(); i++) {
            var request = found.get(i);
            var person = request.getEmployeeId();
            var label = labels.get(person);
            out.add(new Row(person, label.number(), label.name(), views.get(i), request.getLimitsBroken(),
                    request.getDocumentFileId() != null
                            && opens.computeIfAbsent(person, p -> people.reaches(Permission.LEAVE_VIEW, p)),
                    request.getStatus() == LeaveRequest.Status.APPROVED && views.get(i).days().signum() > 0
                            && manages.computeIfAbsent(person, this::mayManage)));
        }
        return out;
    }

    private static Sort latestFirst() {
        return Sort.by(Sort.Order.desc("fromDate"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    }

    private Specification<LeaveRequest> matching(Filter f) {
        var visible = visible(f.branch(), f.department(), f.employee());
        return (root, query, cb) -> {
            var all = new ArrayList<Predicate>();
            visible.ifPresent(ids -> all.add(ids.isEmpty() ? cb.disjunction() : root.get("employeeId").in(ids)));
            if (f.typeId() != null) {
                all.add(cb.equal(root.get("leaveTypeId"), f.typeId()));
            }
            if (f.status() != null) {
                all.add(cb.equal(root.get("status"), f.status()));
            }
            if (f.from() != null) {
                all.add(cb.greaterThanOrEqualTo(root.<LocalDate>get("toDate"), f.from()));
            }
            if (f.to() != null) {
                all.add(cb.lessThanOrEqualTo(root.<LocalDate>get("fromDate"), f.to()));
            }
            if (f.documentMissing()) {
                all.add(cb.isTrue(root.get("documentNeeded")));
                all.add(cb.isNull(root.get("documentFileId")));
                all.add(root.get("status").in(LeaveRequest.Status.OPEN, LeaveRequest.Status.APPROVED));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    /** The people whose leave the signed-in person may see; empty means everyone in the company. */
    private Optional<Set<UUID>> visible(UUID branch, UUID department, UUID employee) {
        var scope = TenantContext.current();
        if (scope.tenantId() == null) {
            throw new AccessDeniedException("No active company");
        }
        var holds = scope.permissions().contains(Permission.LEAVE_VIEW);
        var reports = people.myDirectReports();
        if (!holds && reports.isEmpty()) {
            throw new AccessDeniedException("Missing permission " + Permission.LEAVE_VIEW.code());
        }
        if (holds && scope.limit(Permission.LEAVE_VIEW).isEmpty() && branch == null && department == null) {
            return Optional.ofNullable(employee).map(Set::of);
        }
        var ids = new HashSet<UUID>();
        if (holds) {
            people.reachable(Permission.LEAVE_VIEW, department, branch, MOST_PEOPLE).forEach(p -> ids.add(p.id()));
        }
        if (branch == null && department == null) {
            ids.addAll(reports);
        }
        if (employee != null) {
            ids.retainAll(Set.of(employee));
        }
        return Optional.of(ids);
    }
}

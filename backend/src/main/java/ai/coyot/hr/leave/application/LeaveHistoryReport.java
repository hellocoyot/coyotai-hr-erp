package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveBalanceLine;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveBalanceLineRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.ReportException;
import ai.coyot.hr.tenancy.application.Permission;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every change of a leave balance with the balance after it, the latest first (docs/specs/2.9-reports-part-2.md). Unpaid
 * leave has no balance, so it is added from the approved requests. The reasons are not in it: they may be about health.
 */
@Component
class LeaveHistoryReport implements ReportDefinition {

    private static final int AT_ONCE = 1000;

    private final TeamLeaveService leave;
    private final LeaveTypeRepository types;
    private final LeaveBalanceLineRepository lines;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveHistoryReport(TeamLeaveService leave, LeaveTypeRepository types, LeaveBalanceLineRepository lines, LeaveRequestRepository requests,
            LeaveRequestDayRepository days, PeopleLookup people, OrganizationLookup organization, TransactionTemplate transaction,
            Clock clock) {
        this.leave = leave;
        this.types = types;
        this.lines = lines;
        this.requests = requests;
        this.days = days;
        this.people = people;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "leave-history";
    }

    @Override
    public String label() {
        return "Leave history";
    }

    @Override
    public String module() {
        return "leave";
    }

    @Override
    public Permission permission() {
        return Permission.LEAVE_VIEW;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column("name", "Employee", Type.TEXT, true),
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("date", "Day", Type.DATE, true),
                new Column("leave", "Kind of leave", Type.TEXT, true),
                new Column("what", "What", Type.TEXT, true),
                new Column("days", "Days", Type.NUMBER, true),
                new Column("balance", "Balance after", Type.NUMBER, true),
                new Column("lastDay", "Last day of the leave", Type.DATE, true),
                new Column("year", "Leave year from", Type.DATE, false),
                new Column("until", "Can be used up to", Type.DATE, false));
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("employee", "Person", FilterType.PERSON, List.of()),
                new Filter("from", "From day (blank: this month; for one person: everything)", FilterType.DATE, List.of()),
                new Filter("to", "Up to day", FilterType.DATE, List.of()),
                new Filter("type", "Kind of leave", FilterType.SELECT, kinds()),
                new Filter("branch", "Branch", FilterType.SELECT,
                        organization.places().stream().map(b -> new Option(b.id().toString(), b.name())).toList()),
                new Filter("department", "Department", FilterType.SELECT, organization.departmentsByName().values().stream()
                        .sorted(Comparator.comparing(e -> e.name().toLowerCase())).map(e -> new Option(e.id().toString(), e.name())).toList()));
    }

    /** Read in a transaction: outside one no company is set for the database, and it shows no rows. */
    private List<Option> kinds() {
        return transaction.execute(tx -> types.findAllByOrderBySortOrderAscNameAscIdAsc().stream()
                .map(t -> new Option(t.getId().toString(), t.getName())).toList());
    }

    /** One change; {@code at} and {@code id} give the order of a day, the same one the balances are added up in. {@code balance}: null when this kind of leave has none. */
    private record Change(UUID person, LocalDate date, Instant at, UUID id, UUID type, String what, BigDecimal days, BigDecimal balance,
            LocalDate lastDay, LocalDate year, LocalDate until) {
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var employee = LeaveReport.id(filters, "employee");
        var from = LeaveReport.day(filters, "from");
        var to = LeaveReport.day(filters, "to");
        if (employee == null && from == null && to == null) {
            var month = YearMonth.from(organization.today(clock.instant()));
            from = month.atDay(1);
            to = month.atEndOfMonth();
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new ReportException("leave.dates");
        }
        var first = from;
        var last = to;
        var wanted = LeaveReport.id(filters, "type");
        return transaction.execute(tx -> {
            var ids = List.copyOf(leave.visible(LeaveReport.id(filters, "branch"), LeaveReport.id(filters, "department"), employee)
                    .orElseGet(() -> Set.copyOf(people.allEmployeeIds())));
            var kinds = types.findAll().stream().collect(Collectors.toMap(LeaveType::getId, Function.identity()));
            var all = new ArrayList<Change>();
            for (var at = 0; at < ids.size(); at += AT_ONCE) {
                all.addAll(balanceChanges(ids.subList(at, Math.min(ids.size(), at + AT_ONCE)), kinds));
            }
            all.addAll(unpaid(Set.copyOf(ids), kinds));
            all.removeIf(c -> first != null && c.date().isBefore(first) || last != null && c.date().isAfter(last)
                    || wanted != null && !wanted.equals(c.type()));
            var labels = people.labels(all.stream().map(Change::person).distinct().toList());
            var name = Comparator.comparing((Change c) -> labels.get(c.person()).name(), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(c -> labels.get(c.person()).number());
            all.sort(Comparator.comparing(Change::date).reversed().thenComparing(name)
                    .thenComparing(Comparator.comparing(Change::at).thenComparing(Change::id).reversed()));
            var out = new ArrayList<Map<String, Object>>();
            for (var c : all) {
                var row = new LinkedHashMap<String, Object>();
                row.put("name", labels.get(c.person()).name());
                row.put("employeeNumber", labels.get(c.person()).number());
                row.put("date", c.date());
                row.put("leave", kinds.get(c.type()).getName());
                row.put("what", c.what());
                row.put("days", c.days().doubleValue());
                row.put("balance", c.balance() == null ? null : c.balance().doubleValue());
                row.put("lastDay", c.lastDay());
                row.put("year", c.year());
                row.put("until", c.until());
                out.add(row);
            }
            return out;
        });
    }

    /** A balance is the sum of its lines in one leave year, so the balance after a line is the sum up to it. */
    private List<Change> balanceChanges(Collection<UUID> ids, Map<UUID, LeaveType> kinds) {
        record Account(UUID person, UUID type, LocalDate year) {
        }
        var found = new ArrayList<>(lines.findByEmployeeIdIn(ids));
        found.sort(Comparator.comparing(LeaveBalanceLine::getLineDate).thenComparing(LeaveBalanceLine::getCreatedAt).thenComparing(LeaveBalanceLine::getId));
        var asked = requests.findAllById(found.stream().map(LeaveBalanceLine::getRequestId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(LeaveRequest::getId, LeaveRequest::getToDate));
        var sums = new HashMap<Account, BigDecimal>();
        var out = new ArrayList<Change>();
        for (var l : found) {
            var after = sums.merge(new Account(l.getEmployeeId(), l.getLeaveTypeId(), l.getYearStart()), l.getDays(), BigDecimal::add);
            out.add(new Change(l.getEmployeeId(), l.getLineDate(), l.getCreatedAt(), l.getId(), l.getLeaveTypeId(),
                    what(l.getKind(), CompOffs.is(kinds.get(l.getLeaveTypeId()))), l.getDays(), after,
                    l.getRequestId() == null ? null : asked.get(l.getRequestId()),
                    l.getYearStart().equals(LeaveBalances.CASES.start()) ? null : l.getYearStart(), l.getUsableUntil()));
        }
        return out;
    }

    /** Approved leave of a kind without a balance. */
    private List<Change> unpaid(Set<UUID> ids, Map<UUID, LeaveType> kinds) {
        var without = kinds.values().stream().filter(t -> t.getKind() == LeaveType.Kind.LOSS_OF_PAY).map(LeaveType::getId).toList();
        var found = requests.findByLeaveTypeIdInAndStatus(without, LeaveRequest.Status.APPROVED).stream()
                .filter(r -> ids.contains(r.getEmployeeId())).toList();
        var taken = days.findByRequestIdInOrderByLeaveDateAsc(found.stream().map(LeaveRequest::getId).toList()).stream()
                .filter(d -> !d.isCancelled()).collect(Collectors.groupingBy(LeaveRequestDay::getRequestId,
                        Collectors.reducing(BigDecimal.ZERO, LeaveRequestDay::getDays, BigDecimal::add)));
        return found.stream().filter(r -> taken.getOrDefault(r.getId(), BigDecimal.ZERO).signum() > 0)
                .map(r -> new Change(r.getEmployeeId(), r.getFromDate(), r.getCreatedAt(), r.getId(), r.getLeaveTypeId(), what(LeaveBalanceLine.Kind.TAKEN, false),
                        taken.get(r.getId()).negate(), null, r.getToDate(), null, null)).toList();
    }

    /** The words of the balance on the Leave tab. */
    private static String what(LeaveBalanceLine.Kind kind, boolean compOff) {
        return switch (kind) {
            case CREDIT -> "Added";
            case TAKEN -> "Leave taken";
            case RETURNED -> "Given back";
            case OPENING -> "Opening balance";
            case ADJUSTMENT -> "Corrected by HR";
            case CASE -> "Given by HR";
            case EARNED -> "Earned by work on a day off";
            case GIVEN -> "Given by HR for work on a day off";
            case CARRIED_OVER -> "Carried to the next year";
            case ENCASHED -> "Paid out";
            case LAPSED -> "Lapsed";
            case CARRIED -> "From last year";
            case EXPIRED -> compOff ? "Not used in time" : "Carried days that expired";
        };
    }
}

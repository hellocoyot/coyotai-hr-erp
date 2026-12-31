package ai.coyot.hr.leave.application;

import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveRequestDay;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveRequestDayRepository;
import ai.coyot.hr.leave.infrastructure.LeaveRequestRepository;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.ReportException;
import ai.coyot.hr.tenancy.application.Permission;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The approved leave of each department (docs/specs/2.9-reports-part-2.md), a column for each kind of leave. A day of
 * leave counts for the department where the person worked on that day.
 */
@Component
class LeaveDepartmentReport implements ReportDefinition {

    /** Not columns: what the total line is made of; someone who changed department counts there once. */
    private static final String SUMS = "#sums";
    private static final String PEOPLE = "#people";

    private final TeamLeaveService leave;
    private final LeaveTypeRepository types;
    private final LeaveRequestRepository requests;
    private final LeaveRequestDayRepository days;
    private final PeopleLookup people;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;
    private final Clock clock;

    LeaveDepartmentReport(TeamLeaveService leave, LeaveTypeRepository types, LeaveRequestRepository requests,
            LeaveRequestDayRepository days, PeopleLookup people, OrganizationLookup organization, TransactionTemplate transaction,
            Clock clock) {
        this.leave = leave;
        this.types = types;
        this.requests = requests;
        this.days = days;
        this.people = people;
        this.organization = organization;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public String code() {
        return "leave-departments";
    }

    @Override
    public String label() {
        return "Leave by department";
    }

    @Override
    public String module() {
        return "leave";
    }

    @Override
    public Permission permission() {
        return Permission.LEAVE_VIEW;
    }

    /** A kind of leave that is switched off keeps its column, so that the columns always add up to the total. */
    @Override
    public List<Column> columns() {
        var all = new ArrayList<>(List.of(new Column("name", "Department", Type.TEXT, true),
                new Column("people", "People on leave", Type.NUMBER, true)));
        // Outside a transaction no company is set for the database, and it shows no rows.
        transaction.executeWithoutResult(tx -> types.findAllByOrderBySortOrderAscNameAscIdAsc().forEach(t -> all.add(new Column(
                key(t.getId()), t.getName() + " (days)", Type.NUMBER, t.isActive() || requests.existsByLeaveTypeId(t.getId())))));
        all.add(new Column("total", "All leave (days)", Type.NUMBER, true));
        all.add(new Column("unpaid", "Of these unpaid (days)", Type.NUMBER, true));
        return all;
    }

    @Override
    public List<Filter> filters() {
        return List.of(
                new Filter("from", "From day (blank: the first of the month)", FilterType.DATE, List.of()),
                new Filter("to", "Up to day (blank: the end of that month)", FilterType.DATE, List.of()),
                new Filter("department", "Department", FilterType.SELECT, organization.departmentsByName().values().stream()
                        .sorted(Comparator.comparing(e -> e.name().toLowerCase())).map(e -> new Option(e.id().toString(), e.name())).toList()),
                new Filter("branch", "Branch", FilterType.SELECT,
                        organization.places().stream().map(b -> new Option(b.id().toString(), b.name())).toList()));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var chosenFrom = LeaveReport.day(filters, "from");
        var chosenTo = LeaveReport.day(filters, "to");
        var from = chosenFrom != null ? chosenFrom
                : (chosenTo == null ? organization.today(clock.instant()) : chosenTo).withDayOfMonth(1);
        var to = chosenTo != null ? chosenTo : YearMonth.from(from).atEndOfMonth();
        if (to.isBefore(from)) {
            throw new ReportException("leave.dates");
        }
        var department = LeaveReport.id(filters, "department");
        var branch = LeaveReport.id(filters, "branch");
        return transaction.execute(tx -> {
            var visible = leave.visible(null, null, null).orElse(null);
            var found = days.findByLeaveDateBetweenAndCancelledFalse(from, to).stream().filter(d -> d.getDays().signum() > 0
                    && (visible == null || visible.contains(d.getEmployeeId()))).toList();
            var typeOf = requests.findAllById(found.stream().map(LeaveRequestDay::getRequestId).distinct().toList()).stream()
                    .filter(r -> r.getStatus() == LeaveRequest.Status.APPROVED)
                    .collect(Collectors.toMap(LeaveRequest::getId, LeaveRequest::getLeaveTypeId));
            var sums = new HashMap<UUID, Map<UUID, BigDecimal>>(); // department, kind of leave; null: no department
            var who = new HashMap<UUID, Set<UUID>>();
            found.stream().filter(d -> typeOf.containsKey(d.getRequestId())).collect(Collectors.groupingBy(LeaveRequestDay::getEmployeeId))
                    .forEach((person, own) -> {
                        var places = people.placementsOn(person, own.stream().map(LeaveRequestDay::getLeaveDate)
                                .collect(Collectors.toCollection(TreeSet::new)));
                        for (var d : own) {
                            var place = places.get(d.getLeaveDate());
                            var where = place == null ? null : place.departmentId();
                            if (department != null && !department.equals(where) || branch != null && (place == null || !branch.equals(place.branchId()))) {
                                continue;
                            }
                            sums.computeIfAbsent(where, k -> new HashMap<>()).merge(typeOf.get(d.getRequestId()), d.getDays(), BigDecimal::add);
                            who.computeIfAbsent(where, k -> new HashSet<>()).add(person);
                        }
                    });
            var names = organization.departmentsByName().values().stream()
                    .collect(Collectors.toMap(OrganizationLookup.Entry::id, OrganizationLookup.Entry::name));
            return sums.keySet().stream().map(id -> line(id == null ? "No department" : names.getOrDefault(id, ""), sums.get(id), who.get(id)))
                    .sorted(Comparator.comparing(r -> ((String) r.get("name")).toLowerCase())).collect(Collectors.toCollection(ArrayList::new));
        });
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> totalRow(List<Map<String, Object>> rows) {
        var all = new HashMap<UUID, BigDecimal>();
        var everyone = new HashSet<UUID>();
        for (var row : rows) {
            ((Map<UUID, BigDecimal>) row.get(SUMS)).forEach((type, days) -> all.merge(type, days, BigDecimal::add));
            everyone.addAll((Set<UUID>) row.get(PEOPLE));
        }
        return line("Total", all, everyone);
    }

    private Map<String, Object> line(String name, Map<UUID, BigDecimal> sums, Set<UUID> who) {
        var row = new LinkedHashMap<String, Object>();
        row.put("name", name);
        row.put("people", who.size());
        var total = BigDecimal.ZERO;
        var unpaid = BigDecimal.ZERO;
        for (LeaveType type : types.findAll()) { // of all kinds, also those without a day
            var number = sums.getOrDefault(type.getId(), BigDecimal.ZERO);
            row.put(key(type.getId()), number.doubleValue());
            total = total.add(number);
            unpaid = type.isPaid() ? unpaid : unpaid.add(number);
        }
        row.put("total", total.doubleValue());
        row.put("unpaid", unpaid.doubleValue());
        row.put(SUMS, sums);
        row.put(PEOPLE, who);
        return row;
    }

    private static String key(UUID type) {
        return "type-" + type;
    }
}

package ai.coyot.hr.leave.application;

import ai.coyot.hr.leave.domain.LeavePart;
import ai.coyot.hr.leave.domain.LeaveRequest;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.organization.application.OrganizationLookup;
import ai.coyot.hr.reports.ReportDefinition;
import ai.coyot.hr.reports.Reports;
import ai.coyot.hr.tenancy.application.Permission;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Leave requests, the way People → Leave lists them. The reason and the certificate are not in it. */
@Component
class LeaveReport implements ReportDefinition {

    private final TeamLeaveService leave;
    private final LeaveTypeRepository types;
    private final OrganizationLookup organization;
    private final TransactionTemplate transaction;

    LeaveReport(TeamLeaveService leave, LeaveTypeRepository types, OrganizationLookup organization,
            TransactionTemplate transaction) {
        this.leave = leave;
        this.types = types;
        this.organization = organization;
        this.transaction = transaction;
    }

    @Override
    public String code() {
        return "leave-requests";
    }

    @Override
    public String label() {
        return "Leave";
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
                new Column("employeeNumber", "Employee number", Type.TEXT, true),
                new Column("name", "Employee", Type.TEXT, true),
                new Column("leave", "Kind of leave", Type.TEXT, true),
                new Column("from", "First day", Type.DATE, true),
                new Column("to", "Last day", Type.DATE, true),
                new Column("parts", "Half days", Type.TEXT, true),
                new Column("days", "Days", Type.NUMBER, true),
                new Column("status", "Status", Type.TEXT, true),
                new Column("document", "Document", Type.TEXT, true),
                new Column("enteredByHr", "Entered by HR", Type.YES_NO, true),
                new Column("askedAt", "Asked or entered at", Type.DATETIME, false));
    }

    @Override
    public List<Filter> filters() {
        // Outside a transaction no company is set for the database, and it shows no rows.
        var kinds = transaction.execute(tx -> types.findAllByOrderBySortOrderAscNameAscIdAsc().stream()
                .map((LeaveType t) -> new Option(t.getId().toString(), t.getName())).toList());
        var branches = organization.places().stream().map(b -> new Option(b.id().toString(), b.name())).toList();
        var departments = organization.departmentsByName().values().stream()
                .sorted(Comparator.comparing(e -> e.name().toLowerCase()))
                .map(e -> new Option(e.id().toString(), e.name())).toList();
        return List.of(
                new Filter("from", "Leave on or after", FilterType.DATE, List.of()),
                new Filter("to", "Leave on or before", FilterType.DATE, List.of()),
                new Filter("type", "Kind of leave", FilterType.SELECT, kinds),
                new Filter("status", "Status", FilterType.SELECT, List.of(new Option("OPEN", "Waiting"), new Option("APPROVED", "Approved"),
                        new Option("REJECTED", "Rejected"), new Option("WITHDRAWN", "Withdrawn"), new Option("CANCELLED", "Cancelled"))),
                new Filter("document", "Document", FilterType.SELECT, List.of(new Option("missing", "Missing"))),
                new Filter("branch", "Branch", FilterType.SELECT, branches),
                new Filter("department", "Department", FilterType.SELECT, departments),
                new Filter("employee", "Person", FilterType.PERSON, List.of()));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var status = filters.get("status");
        var found = leave.forExport(new TeamLeaveService.Filter(id(filters, "type"),
                status == null ? null : LeaveRequest.Status.valueOf(status), day(filters, "from"), day(filters, "to"),
                id(filters, "branch"), id(filters, "department"), id(filters, "employee"),
                "missing".equals(filters.get("document"))), Reports.MAX_ROWS + 1);
        var out = new ArrayList<Map<String, Object>>();
        for (var one : found) {
            var r = one.request();
            var row = new LinkedHashMap<String, Object>();
            row.put("employeeNumber", one.employeeNumber());
            row.put("name", one.employeeName());
            row.put("leave", r.leaveType());
            row.put("from", r.from());
            row.put("to", r.to());
            row.put("parts", parts(r));
            row.put("days", r.days());
            row.put("status", switch (r.status()) {
                case WAITING -> "Waiting";
                case SENT_BACK -> "Sent back";
                case APPROVED -> "Approved";
                case REJECTED -> "Rejected";
                case WITHDRAWN -> "Withdrawn";
                case CANCELLED -> "Cancelled";
            });
            row.put("document", r.documentGiven() ? "Given" : r.documentNeeded() ? "Missing" : "");
            row.put("enteredByHr", r.enteredByHr());
            row.put("askedAt", r.askedAt());
            out.add(row);
        }
        return out;
    }

    private static String parts(MyLeaveService.View r) {
        if (r.from().equals(r.to())) {
            return half(r.fromPart());
        }
        return r.fromPart() == LeavePart.FULL && r.toPart() == LeavePart.FULL ? ""
                : "From: " + (r.fromPart() == LeavePart.FULL ? "whole day" : half(r.fromPart()))
                        + ", to: " + (r.toPart() == LeavePart.FULL ? "whole day" : half(r.toPart()));
    }

    private static String half(LeavePart part) {
        return switch (part) {
            case FULL -> "";
            case FIRST -> "first half";
            case SECOND -> "second half";
        };
    }

    static LocalDate day(Map<String, String> filters, String name) {
        return filters.containsKey(name) ? LocalDate.parse(filters.get(name)) : null;
    }

    static UUID id(Map<String, String> filters, String name) {
        return filters.containsKey(name) ? UUID.fromString(filters.get(name)) : null;
    }
}

package ai.coyot.hr.leave.application;

import ai.coyot.hr.dataio.ImportException;
import ai.coyot.hr.dataio.ImportKind;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.leave.domain.LeaveType;
import ai.coyot.hr.leave.infrastructure.LeaveTypeRepository;
import ai.coyot.hr.tenancy.application.Permission;
import ai.coyot.hr.tenancy.application.TenantContext;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Opening balances of many people from Excel: one row for each person and kind of leave. */
@Component
class LeaveOpeningImport implements ImportKind {

    private static final String NUMBER = "Employee number";
    private static final String TYPE = "Leave type";
    private static final String DATE = "As at date";
    private static final String DAYS = "Days left";

    private final TeamLeaveService leave;
    private final LeaveBalances balances;
    private final LeavePeople leavePeople;
    private final PolicyBook book;
    private final LeaveTypeRepository types;
    private final PeopleLookup people;
    private final TransactionTemplate transaction;

    LeaveOpeningImport(TeamLeaveService leave, LeaveBalances balances, LeavePeople leavePeople, PolicyBook book,
            LeaveTypeRepository types, PeopleLookup people, TransactionTemplate transaction) {
        this.leave = leave;
        this.balances = balances;
        this.leavePeople = leavePeople;
        this.book = book;
        this.types = types;
        this.people = people;
        this.transaction = transaction;
    }

    @Override
    public String code() {
        return "leave-openings";
    }

    @Override
    public String label() {
        return "Opening leave balances";
    }

    @Override
    public String module() {
        return "leave";
    }

    @Override
    public Permission permission() {
        return Permission.LEAVE_MANAGE;
    }

    @Override
    public List<Column> columns() {
        return List.of(
                new Column(NUMBER, true, 50, "The person's employee number."),
                new Column(TYPE, true, 100, "The name of the kind of leave, as in Leave setup."),
                new Column(DATE, true, 10, "The day after which the balance is as you write it, like 2026-12-31."),
                new Column(DAYS, true, 10, "Days left at the end of that day, for example 7.5. Leave already taken is not in it."));
    }

    @Override
    public Map<String, String> example() {
        return Map.of(NUMBER, "EMP-0001", TYPE, "Casual leave", DATE, "2026-12-31", DAYS, "7.5");
    }

    @Override
    public void check(List<Row> rows, Issues issues) {
        plan(rows).forEach(p -> {
            if (p.skip() != null) {
                issues.note(p.row().number(), p.column(), p.skip());
            } else if (p.problem() != null) {
                issues.error(p.row().number(), p.column(), p.problem());
            }
        });
    }

    @Override
    public Result apply(List<Row> rows, List<Issue> notes) {
        var added = 0;
        var skipped = 0;
        for (var p : plan(rows)) {
            if (p.skip() != null) {
                skipped++;
            } else if (p.problem() != null) {
                throw new ImportException("import.changed"); // since the file was checked
            } else {
                try {
                    leave.open(p.employeeId(), p.typeId(), p.date(), p.days());
                } catch (LeaveException e) {
                    throw new ImportException("import.changed", e.code());
                }
                added++;
            }
        }
        return new Result(added, skipped);
    }

    /** One row: ready, skipped (already there, or the reader's own), or with a problem. */
    private record Planned(Row row, UUID employeeId, UUID typeId, LocalDate date, BigDecimal days, String column,
            String problem, String skip) {

        static Planned wrong(Row row, String column, String problem) {
            return new Planned(row, null, null, null, null, column, problem, null);
        }

        static Planned skipped(Row row, String column, String why) {
            return new Planned(row, null, null, null, null, column, null, why);
        }
    }

    private record Key(UUID employeeId, UUID typeId) {
    }

    private List<Planned> plan(List<Row> rows) {
        return transaction.execute(tx -> {
            var byName = new HashMap<String, LeaveType>();
            types.findAll().stream().filter(LeaveType::isActive).forEach(t -> byName.put(key(t.getName()), t));
            var pages = book.open();
            var persons = new HashMap<UUID, Optional<LeavePeople.Person>>();
            var seen = new HashSet<Key>();
            var out = new ArrayList<Planned>();
            for (var row : rows) {
                out.add(plan(row, byName, pages, persons, seen));
            }
            return out;
        });
    }

    private Planned plan(Row row, Map<String, LeaveType> byName, PolicyBook.Pages pages,
            Map<UUID, Optional<LeavePeople.Person>> persons, HashSet<Key> seen) {
        var employee = people.byNumber(row.get(NUMBER).strip()).orElse(null);
        // Someone the role does not reach looks the same as someone who does not exist.
        if (employee == null || !people.reaches(Permission.LEAVE_MANAGE, employee)) {
            return Planned.wrong(row, NUMBER, "employee-not-found");
        }
        if (people.isMe(employee) && !TenantContext.current().companyAdmin()) {
            return Planned.skipped(row, NUMBER, "own-record");
        }
        var type = byName.get(key(row.get(TYPE)));
        if (type == null) {
            return Planned.wrong(row, TYPE, "not-found");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(row.get(DATE).strip());
        } catch (DateTimeException e) {
            return Planned.wrong(row, DATE, "date");
        }
        BigDecimal days;
        try {
            days = new BigDecimal(row.get(DAYS).strip());
        } catch (NumberFormatException e) {
            return Planned.wrong(row, DAYS, "leave-days");
        }
        if (!seen.add(new Key(employee, type.getId()))) {
            return Planned.wrong(row, NUMBER, "duplicate-in-file");
        }
        if (balances.opening(employee, type.getId()).isPresent()) {
            return Planned.skipped(row, NUMBER, "leave-opening-exists");
        }
        var person = persons.computeIfAbsent(employee, id -> leavePeople.open(id, pages)).orElse(null);
        if (person == null) {
            return Planned.wrong(row, NUMBER, "leave-no-job");
        }
        var problem = leave.openingProblem(person, type, date, days);
        if (problem != null) {
            return switch (problem.code()) {
                case "leave.opening-date" -> Planned.wrong(row, DATE, "leave-opening-date");
                case "leave.opening-used" -> Planned.wrong(row, DATE, "leave-opening-used");
                case "leave.balance-days" -> Planned.wrong(row, DAYS, "leave-days");
                case "leave.no-opening" -> Planned.wrong(row, TYPE, "leave-no-opening");
                default -> Planned.wrong(row, NUMBER, "leave-no-job");
            };
        }
        return new Planned(row, employee, type.getId(), date, days, null, null, null);
    }

    private static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }
}

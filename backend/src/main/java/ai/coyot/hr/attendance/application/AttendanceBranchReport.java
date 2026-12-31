package ai.coyot.hr.attendance.application;

import ai.coyot.hr.attendance.domain.AttendanceDay;
import ai.coyot.hr.attendance.domain.ExtraShift;
import ai.coyot.hr.employee.application.PeopleLookup;
import ai.coyot.hr.organization.application.OrganizationLookup;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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

/** The month totals added up for each branch. A day counts for the branch where the person worked on that day. */
@Component
class AttendanceBranchReport extends AttendanceReport {

    /** Not columns: what the total line is made of, so that nothing is rounded twice and nobody counts twice. */
    private static final String TOTALS = "#totals";
    private static final String PEOPLE = "#people";
    private static final Set<String> SHOWN_HERE = Set.of("paidLeave", "unpaidLeave");

    private final PeopleLookup people;

    AttendanceBranchReport(AttendanceDays days, OrganizationLookup organization, Clock clock, PeopleLookup people) {
        super(days, organization, clock, "attendance-branches", "Attendance by branch");
        this.people = people;
    }

    @Override
    public List<Column> columns() {
        var all = new ArrayList<>(List.of(new Column("name", "Branch", Type.TEXT, true), new Column("people", "People", Type.NUMBER, true)));
        AttendanceTotalsReport.NUMBERS.forEach(c -> all.add(SHOWN_HERE.contains(c.key()) ? new Column(c.key(), c.label(), c.type(), true) : c));
        return all;
    }

    @Override
    public List<Filter> filters() {
        var companies = organization.legalEntitiesByName().values().stream()
                .sorted(java.util.Comparator.comparing(e -> e.name().toLowerCase())).map(e -> new Option(e.id().toString(), e.name())).toList();
        return List.of(new Filter("from", FROM, FilterType.DATE, List.of()), new Filter("to", TO, FilterType.DATE, List.of()),
                new Filter("branch", "Branch", FilterType.SELECT,
                        organization.places().stream().map(b -> new Option(b.id().toString(), b.name())).toList()),
                new Filter("legalEntity", "Legal company", FilterType.SELECT, companies));
    }

    @Override
    public List<Map<String, Object>> rows(Map<String, String> filters) {
        var range = AttendanceFilters.month(filters, today());
        var branch = AttendanceFilters.id(filters, "branch");
        var legalEntity = AttendanceFilters.id(filters, "legalEntity");
        var totals = new HashMap<UUID, List<AttendanceDays.Totals>>();
        for (var person : people(range.from(), range.to(), null, null, null)) {
            var rows = person.rows().stream().filter(d -> d.getLocationId() != null).collect(Collectors.groupingBy(AttendanceDay::getLocationId));
            var placeOf = new HashMap<LocalDate, UUID>();
            person.rows().forEach(d -> placeOf.put(d.getWorkDate(), d.getLocationId()));
            var missing = person.extras().stream().map(ExtraShift::getWorkDate).filter(d -> placeOf.get(d) == null)
                    .collect(Collectors.toCollection(TreeSet::new));
            if (!missing.isEmpty()) {
                people.placementsOn(person.id(), missing).forEach((day, p) -> placeOf.put(day, p.branchId()));
            }
            var extras = person.extras().stream().filter(e -> placeOf.get(e.getWorkDate()) != null)
                    .collect(Collectors.groupingBy(e -> placeOf.get(e.getWorkDate())));
            var places = new HashSet<>(rows.keySet());
            places.addAll(extras.keySet());
            places.forEach(p -> totals.computeIfAbsent(p, k -> new ArrayList<>()).add(AttendanceDays.total(person.id(), person.label(),
                    rows.getOrDefault(p, List.of()), extras.getOrDefault(p, List.of()))));
        }
        var out = new ArrayList<Map<String, Object>>();
        for (var place : organization.places()) { // by name
            var here = totals.get(place.id());
            if (here == null || branch != null && !branch.equals(place.id()) || legalEntity != null
                    && organization.branch(place.id()).filter(b -> b.legalEntityId().equals(legalEntity)).isEmpty()) {
                continue;
            }
            out.add(line(place.name(), AttendanceDays.sum(here), here.stream().map(AttendanceDays.Totals::employeeId).collect(Collectors.toSet())));
        }
        return out;
    }

    /** Someone who worked at two branches counts once here. */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> totalRow(List<Map<String, Object>> rows) {
        var everyone = new HashSet<UUID>();
        rows.forEach(r -> everyone.addAll((Set<UUID>) r.get(PEOPLE)));
        return line("Total", AttendanceDays.sum(rows.stream().map(r -> (AttendanceDays.Totals) r.get(TOTALS)).toList()), everyone);
    }

    private static Map<String, Object> line(String name, AttendanceDays.Totals totals, Set<UUID> people) {
        var row = new LinkedHashMap<String, Object>();
        row.put("name", name);
        row.put("people", people.size());
        row.putAll(AttendanceTotalsReport.numbers(totals));
        row.put(TOTALS, totals);
        row.put(PEOPLE, people);
        return row;
    }
}

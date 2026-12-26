package ai.coyot.hr.organization.application;

import ai.coyot.hr.dataio.ImportKind;
import ai.coyot.hr.organization.domain.Department;
import ai.coyot.hr.organization.infrastructure.DepartmentRepository;
import ai.coyot.hr.organization.infrastructure.DesignationRepository;
import ai.coyot.hr.organization.infrastructure.GradeRepository;
import ai.coyot.hr.tenancy.application.Permission;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** What can be imported from Excel for the company's structure: departments, job titles and grades. */
@Configuration
class OrganizationImports {

    private static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    // ===== departments =====

    @Bean
    ImportKind departmentImport(DepartmentRepository departments, DepartmentService service) {
        return new DepartmentImport(departments, service);
    }

    /** A row's place in the plan: skipped (already there), or new under an existing department or an earlier row. */
    private record Planned(ImportKind.Row row, String name, UUID parentId, Integer parentRow, boolean skip,
            String problem, String problemColumn) {
    }

    private static final class DepartmentImport implements ImportKind {

        private static final String NAME = "Department";
        private static final String PARENT = "Parent department";

        private final DepartmentRepository departments;
        private final DepartmentService service;

        DepartmentImport(DepartmentRepository departments, DepartmentService service) {
            this.departments = departments;
            this.service = service;
        }

        @Override
        public String code() {
            return "departments";
        }

        @Override
        public String label() {
            return "Departments";
        }

        @Override
        public Permission permission() {
            return Permission.ORGANIZATION_EDIT;
        }

        @Override
        public List<Column> columns() {
            return List.of(
                    new Column(NAME, true, 100, "The department's name, up to 100 letters."),
                    new Column(PARENT, false, 100, "Leave empty for a top-level department. Otherwise the name of "
                            + "a department that already exists or is listed higher up in this sheet."));
        }

        @Override
        public Map<String, String> example() {
            return Map.of(NAME, "Nursing", PARENT, "Clinical");
        }

        @Override
        public void check(List<Row> rows, Issues issues) {
            plan(rows).stream().filter(p -> p.problem() != null)
                    .forEach(p -> issues.error(p.row().number(), p.problemColumn(), p.problem()));
            plan(rows).stream().filter(p -> p.skip()).forEach(p -> issues.note(p.row().number(), NAME, "exists"));
        }

        @Override
        public Result apply(List<Row> rows, List<Issue> notes) {
            var created = new HashMap<Integer, UUID>();
            var added = 0;
            var skipped = 0;
            for (var planned : plan(rows)) {
                if (planned.skip()) {
                    skipped++;
                    continue;
                }
                var parent = planned.parentRow() != null ? created.get(planned.parentRow()) : planned.parentId();
                created.put(planned.row().number(), service.save(null, null, planned.name(), parent, null));
                added++;
            }
            return new Result(added, skipped);
        }

        /** Works out where each row goes. Used by both the check and the apply, so they always agree. */
        private List<Planned> plan(List<Row> rows) {
            var existing = departments.findAll();
            var byName = new HashMap<String, List<Department>>();
            existing.forEach(d -> byName.computeIfAbsent(key(d.getName()), k -> new ArrayList<>()).add(d));
            var inFile = new HashMap<String, List<Row>>(); // earlier rows by department name
            var seen = new HashSet<String>(); // parentRef + "/" + name, for repeats inside the file
            var out = new ArrayList<Planned>();
            for (var row : rows) {
                var name = row.get(NAME).strip();
                var parentName = row.get(PARENT).strip();
                UUID parentId = null;
                Integer parentRow = null;
                String problem = null;
                if (!parentName.isEmpty()) {
                    var candidates = new ArrayList<Object>();
                    byName.getOrDefault(key(parentName), List.of()).forEach(candidates::add);
                    // An earlier row that would only be skipped as "already exists" is the existing one, not new.
                    inFile.getOrDefault(key(parentName), List.of()).stream()
                            .filter(r -> out.stream().anyMatch(p -> p.row() == r && !p.skip())).forEach(candidates::add);
                    if (candidates.isEmpty()) {
                        problem = "parent-missing";
                    } else if (candidates.size() > 1) {
                        problem = "parent-ambiguous";
                    } else if (candidates.get(0) instanceof Department d) {
                        parentId = d.getId();
                    } else {
                        parentRow = ((Row) candidates.get(0)).number();
                    }
                }
                if (problem != null) {
                    out.add(new Planned(row, name, null, null, false, problem, PARENT));
                    inFile.computeIfAbsent(key(name), k -> new ArrayList<>()).add(row);
                    continue;
                }
                var parentRef = parentRow != null ? "row" + parentRow : String.valueOf(parentId);
                var repeated = !seen.add(parentRef + "/" + key(name));
                final var parentOfNew = parentId;
                var exists = parentRow == null && existing.stream().anyMatch(d ->
                        key(d.getName()).equals(key(name)) && java.util.Objects.equals(d.getParentId(), parentOfNew));
                out.add(new Planned(row, name, parentId, parentRow, exists && !repeated,
                        repeated ? "duplicate-in-file" : null, NAME));
                inFile.computeIfAbsent(key(name), k -> new ArrayList<>()).add(row);
            }
            return out;
        }
    }

    // ===== job titles and grades =====

    @Bean
    ImportKind jobTitleImport(DesignationRepository titles, ListService lists) {
        return new SimpleListImport("job-titles", "Job titles", "Job title", false) {
            @Override
            List<String> existingNames() {
                return titles.findAll().stream().map(t -> t.getName()).toList();
            }

            @Override
            int nextOrder() {
                return 0;
            }

            @Override
            void save(String name, int order) {
                lists.save(ListKind.designations, null, null, name, order);
            }
        };
    }

    @Bean
    ImportKind gradeImport(GradeRepository grades, ListService lists) {
        return new SimpleListImport("grades", "Grades", "Grade", true) {
            @Override
            List<String> existingNames() {
                return grades.findAll().stream().map(g -> g.getName()).toList();
            }

            @Override
            int nextOrder() {
                return grades.findAll().stream().mapToInt(g -> g.getSortOrder()).max().orElse(0) + 1;
            }

            @Override
            void save(String name, int order) {
                lists.save(ListKind.grades, null, null, name, order);
            }
        };
    }

    /** A list of names, optionally with an order (grades form a ladder). */
    private abstract static class SimpleListImport implements ImportKind {

        private static final String ORDER = "Order";

        private final String code;
        private final String label;
        private final String nameColumn;
        private final boolean ordered;

        SimpleListImport(String code, String label, String nameColumn, boolean ordered) {
            this.code = code;
            this.label = label;
            this.nameColumn = nameColumn;
            this.ordered = ordered;
        }

        abstract List<String> existingNames();

        abstract int nextOrder();

        abstract void save(String name, int order);

        @Override
        public String code() {
            return code;
        }

        @Override
        public String label() {
            return label;
        }

        @Override
        public Permission permission() {
            return Permission.ORGANIZATION_EDIT;
        }

        @Override
        public List<Column> columns() {
            var columns = new ArrayList<Column>();
            columns.add(new Column(nameColumn, true, 100, "The name, up to 100 letters."));
            if (ordered) {
                columns.add(new Column(ORDER, false, 6, "A whole number from 0 to 100000: lower comes first. "
                        + "Leave empty to put it at the end."));
            }
            return columns;
        }

        @Override
        public Map<String, String> example() {
            return ordered ? Map.of(nameColumn, "Grade 3", ORDER, "3") : Map.of(nameColumn, "Staff nurse");
        }

        @Override
        public void check(List<Row> rows, Issues issues) {
            var existing = new HashSet<String>();
            existingNames().forEach(n -> existing.add(key(n)));
            var seen = new HashSet<String>();
            for (var row : rows) {
                var name = key(row.get(nameColumn));
                if (ordered && !row.get(ORDER).isBlank() && !validOrder(row.get(ORDER))) {
                    issues.error(row.number(), ORDER, "number");
                }
                if (!seen.add(name)) {
                    issues.error(row.number(), nameColumn, "duplicate-in-file");
                } else if (existing.contains(name)) {
                    issues.note(row.number(), nameColumn, "exists");
                }
            }
        }

        @Override
        public Result apply(List<Row> rows, List<Issue> notes) {
            var skip = new HashSet<Integer>();
            notes.stream().filter(n -> "exists".equals(n.code())).forEach(n -> skip.add(n.row()));
            var order = nextOrder();
            var added = 0;
            for (var row : rows) {
                if (skip.contains(row.number())) {
                    continue;
                }
                var given = ordered && !row.get(ORDER).isBlank();
                save(row.get(nameColumn).strip(), given ? Integer.parseInt(row.get(ORDER).strip()) : order++);
                added++;
            }
            return new Result(added, rows.size() - added);
        }

        private static boolean validOrder(String text) {
            try {
                var value = Integer.parseInt(text.strip());
                return value >= 0 && value <= 100_000;
            } catch (NumberFormatException e) {
                return false;
            }
        }
    }
}
